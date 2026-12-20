package com.icecream.kwklasplus.core.auth

import com.icecream.kwklasplus.core.legacy.KlasUrls
import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.diagnostics.*
import kotlin.time.TimeSource
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun interface LoginTokenEncryptor {
    fun encrypt(publicKey: String, payload: String): String?
}

internal class KlasHttpAuthDriver(
    private val client: HttpClient,
    private val cookieStorage: CookiesStorage,
    private val tokenEncryptor: LoginTokenEncryptor,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
) : WebAuthDriver {
    override suspend fun authenticate(credential: StoredCredential): WebAuthResult {
        val elapsed = TimeSource.Monotonic.markNow()
        var stage = DiagnosticStage.LOGIN_PAGE
        val responses = linkedMapOf(
            "LoginForm.do" to "not reached",
            "LoginSecurity.do" to "not reached",
            "LoginCaptcha.do" to "not reached",
            "LoginConfirm.do" to "not reached",
        )
        fun failed(failure: AuthFailure, statusCode: Int? = null): WebAuthResult.Failure {
            failure.diagnosticFailure()?.let {
                NativeDiagnostics.report(
                    stage, if (statusCode == null) it else DiagnosticFailure.HTTP,
                    statusCode = statusCode, elapsedMs = elapsed.elapsedNow().inWholeMilliseconds,
                )
            }
            val summary = when (failure) {
                AuthFailure.Network, AuthFailure.Timeout, AuthFailure.MalformedResponse, AuthFailure.UnrecognizedConfirmation ->
                    responses.entries.joinToString("\n") { (endpoint, response) -> "$endpoint: $response" }
                else -> null
            }
            return WebAuthResult.Failure(failure, summary)
        }
        return try {
            responses["LoginForm.do"] = "no response"
            val loginPage = client.get(KlasUrls.KLAS_LOGIN) {
                header(HttpHeaders.UserAgent, USER_AGENT)
            }
            responses["LoginForm.do"] = "HTTP ${loginPage.status.value}"
            if (!loginPage.status.isSuccess()) return failed(AuthFailure.Network, loginPage.status.value)

            stage = DiagnosticStage.LOGIN_SECURITY
            responses["LoginSecurity.do"] = "no response"
            val security = postJson(KlasUrls.KLAS_LOGIN_SECURITY, EmptyRequest())
            responses["LoginSecurity.do"] = "HTTP ${security.status.value}"
            if (!security.status.isSuccess()) return failed(AuthFailure.Network, security.status.value)
            val publicKey = json.decodeFromString<LoginSecurityResponse>(security.bodyAsText())
                .publicKey
                .takeIf(String::isNotBlank)
                ?: return failed(AuthFailure.MalformedResponse)
            responses["LoginSecurity.do"] += ", publicKey present"
            stage = DiagnosticStage.LOGIN_TOKEN
            val payload = json.encodeToString(
                LoginPayload(
                    loginId = credential.accountId,
                    loginPwd = credential.encryptedPassword.reveal(),
                ),
            )
            val loginToken = try {
                tokenEncryptor.encrypt(publicKey, payload)
            } catch (cause: CancellationException) {
                throw cause
            } catch (_: Exception) {
                return failed(AuthFailure.MalformedResponse)
            }
                ?.takeIf(String::isNotBlank)
                ?: return failed(AuthFailure.MalformedResponse)

            stage = DiagnosticStage.LOGIN_CAPTCHA
            responses["LoginCaptcha.do"] = "no response"
            val captcha = postJson(
                KlasUrls.KLAS_LOGIN_CAPTCHA,
                LoginCaptchaRequest(loginToken),
            )
            responses["LoginCaptcha.do"] = "HTTP ${captcha.status.value}"
            if (!captcha.status.isSuccess()) return failed(AuthFailure.Network, captcha.status.value)
            val failureCount = captcha.bodyAsText().trim().toIntOrNull()
                ?: return failed(AuthFailure.MalformedResponse)
            responses["LoginCaptcha.do"] += ", count=${failureCount.takeIf { it in 0..999 } ?: "out of range"}"
            if (failureCount >= CAPTCHA_THRESHOLD) {
                return failed(AuthFailure.CaptchaRequired)
            }

            stage = DiagnosticStage.LOGIN_CONFIRM
            responses["LoginConfirm.do"] = "no response"
            val confirm = postJson(
                KlasUrls.KLAS_LOGIN_CONFIRM,
                LoginConfirmRequest(loginToken),
            )
            responses["LoginConfirm.do"] = "HTTP ${confirm.status.value}"
            if (!confirm.status.isSuccess()) return failed(AuthFailure.Network, confirm.status.value)
            val confirmation = json.decodeFromString<LoginConfirmResponse>(confirm.bodyAsText())
            val details = confirmation.response
            if (details?.twoFactorAt == REQUIRED) return failed(AuthFailure.TwoFactorRequired)
            if (details?.certOpt == REQUIRED || details?.frstPwdAt == REQUIRED) {
                return failed(AuthFailure.TemporaryPasswordChangeRequired)
            }
            val errorCount = confirmation.errorCount ?: return failed(AuthFailure.MalformedResponse)
            val mismatch = confirmation.fieldErrors.firstOrNull { error ->
                error.message?.contains("개인번호 또는 비밀번호가 일치하지 않습니다") == true ||
                    error.message?.contains("학번 또는 비밀번호가 일치하지 않습니다") == true
            }
            if (mismatch != null) {
                val count = FAILURE_COUNT.find(mismatch.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
                return failed(count?.let { AuthFailure.CredentialMismatch(it) } ?: AuthFailure.InvalidCredentials)
            }
            if (errorCount != 0 || confirmation.fieldErrors.isNotEmpty() || details?.gradAt == REQUIRED) {
                val reportedErrorCount = errorCount.takeIf { it in 0..999 } ?: "out of range"
                responses["LoginConfirm.do"] += ", errorCount=$reportedErrorCount, " +
                    "fieldErrors=${confirmation.fieldErrors.size}, gradAt=${details?.gradAt == REQUIRED}"
                return failed(AuthFailure.UnrecognizedConfirmation)
            }
            if (details == null) return failed(AuthFailure.MalformedResponse)

            stage = DiagnosticStage.LOGIN_COOKIE
            val token = cookieStorage.get(Url(KlasUrls.KLAS_BASE))
                .firstOrNull { it.name == SESSION_COOKIE_NAME }
                ?.value
                ?.takeIf(String::isNotBlank)
                ?: return failed(AuthFailure.MalformedResponse)
            WebAuthResult.SessionObserved(SecretValue.of(token))
        } catch (_: HttpRequestTimeoutException) {
            failed(AuthFailure.Timeout)
        } catch (_: ConnectTimeoutException) {
            failed(AuthFailure.Timeout)
        } catch (_: SocketTimeoutException) {
            failed(AuthFailure.Timeout)
        } catch (_: SerializationException) {
            failed(AuthFailure.MalformedResponse)
        } catch (cause: CancellationException) {
            throw cause
        } catch (_: Throwable) {
            failed(AuthFailure.Network)
        }
    }

    private suspend inline fun <reified T> postJson(url: String, body: T) = client.post(url) {
        contentType(ContentType.Application.Json)
        header(HttpHeaders.Origin, KlasUrls.KLAS_BASE)
        header(HttpHeaders.Referrer, "${KlasUrls.KLAS_BASE}/")
        header(HttpHeaders.UserAgent, USER_AGENT)
        header(X_REQUESTED_WITH, XML_HTTP_REQUEST)
        setBody(json.encodeToString(body))
    }

    private companion object {
        const val CAPTCHA_THRESHOLD = 3
        val FAILURE_COUNT = Regex("""로그인 실패 건수\s*[:：]?\s*([0-9]{1,4})(?![0-9])""")
        const val REQUIRED = "Y"
        const val SESSION_COOKIE_NAME = "SESSION"
        const val X_REQUESTED_WITH = "X-Requested-With"
        const val XML_HTTP_REQUEST = "XMLHttpRequest"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 " +
                "Whale/3.25.232.19 Safari/537.36"
    }
}

@Serializable
private class EmptyRequest

@Serializable
private data class LoginSecurityResponse(val publicKey: String = "")

@Serializable
private data class LoginPayload(
    val loginId: String,
    val loginPwd: String,
    val loginTp: String = "MST",
)

@Serializable
private data class LoginCaptchaRequest(
    val loginToken: String,
    val captcha: String = "",
)

@Serializable
private data class LoginConfirmRequest(
    val loginToken: String,
    val captcha: String = "",
    val redirectUrl: String = "",
    val pushToken: String = "",
)

@Serializable
private data class LoginConfirmResponse(
    val errorCount: Int? = null,
    val fieldErrors: List<LoginFieldError> = emptyList(),
    val response: LoginConfirmDetails? = null,
)

@Serializable
private data class LoginConfirmDetails(
    val frstPwdAt: String? = null,
    val certOpt: String? = null,
    val gradAt: String? = null,
    val twoFactorAt: String? = null,
)

@Serializable
private data class LoginFieldError(val message: String? = null)
