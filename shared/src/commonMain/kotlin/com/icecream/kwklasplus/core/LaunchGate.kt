package com.icecream.kwklasplus.core

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

@Serializable
data class LaunchNotice(
    @SerialName("is_blocked") val isBlocked: Boolean,
    val title: String,
    val message: String,
    val id: String? = null,
    @SerialName("allow_bypass") val allowBypass: Boolean = false,
    @SerialName("bypass_text") val bypassText: String? = null,
    @SerialName("end_at") val endAt: String? = null,
) {
    val endLabel: String?
        get() = endAt?.takeIf { it.isNotBlank() }?.let {
            if (it.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:00\+09:00"""))) {
                it.take(10).replace("-", ".") + " " + it.substring(11, 16) + " (KST)"
            } else it
        }

    val buttonText: String?
        get() = if (allowBypass) bypassText?.takeIf { it.isNotBlank() } ?: "계속 이용하기" else null
}

private val gateJson = Json { ignoreUnknownKeys = true }

internal suspend fun fetchLaunchNotice(client: HttpClient): LaunchNotice? {
    val response = client.get("https://klasplus-gate.yuntae.in/") {
        header("Cache-Control", "no-cache")
    }
    if (!response.status.isSuccess()) return null
    return gateJson.decodeFromString<LaunchNotice>(response.bodyAsText()).takeIf {
        it.isBlocked && it.title.isNotBlank() && it.message.isNotBlank()
    }
}

internal suspend fun checkLaunchGate(timeout: Long = 1800, fetch: suspend () -> LaunchNotice?): LaunchNotice? =
    try {
        withTimeoutOrNull(timeout) { fetch() }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }

data class GateState(
    val notice: LaunchNotice?,
    val retrying: Boolean = false,
    val rateLimited: Boolean = false,
) {
    val canRetry: Boolean get() = notice != null && !retrying && !rateLimited
    val retryLabel: String get() = if (retrying) "확인 중…" else "다시 접속"
}

class LaunchGate internal constructor(
    private val scope: CoroutineScope,
    private val waitForRetry: suspend () -> Unit = { delay(10.seconds) },
    private val fetch: suspend () -> LaunchNotice?,
) {
    constructor() : this(CoroutineScope(Dispatchers.Main), fetch = {
        withContext(Dispatchers.Default) {
            HttpClient { followRedirects = false }.use { fetchLaunchNotice(it) }
        }
    })

    private var listener: ((GateState) -> Unit)? = null
    private var state = GateState(null)

    fun start(onChange: (GateState) -> Unit) {
        if (listener != null) return
        listener = onChange
        request()
    }

    fun retry() {
        if (!state.canRetry) return
        publish(state.copy(retrying = true))
        request(manual = true)
    }

    fun bypass() {
        if (!state.retrying && state.notice?.allowBypass == true) publish(GateState(null))
    }

    private fun request(manual: Boolean = false) {
        scope.launch {
            val notice = checkLaunchGate(fetch = fetch)
            if (!manual || notice == null) {
                publish(GateState(notice))
                return@launch
            }
            publish(GateState(notice, rateLimited = true))
            waitForRetry()
            if (!state.rateLimited) return@launch
            publish(GateState(notice))
        }
    }

    private fun publish(next: GateState) {
        state = next
        listener?.invoke(next)
    }
}
