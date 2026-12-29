package com.icecream.kwklasplus.core

import com.icecream.kwklasplus.core.auth.CredentialPreparationResult
import com.icecream.kwklasplus.core.auth.LoginResult
import com.icecream.kwklasplus.core.auth.LoginTokenEncryptor
import com.icecream.kwklasplus.core.auth.PlainPassword
import com.icecream.kwklasplus.core.auth.StoredCredential
import com.icecream.kwklasplus.core.auth.WebAuthDriver
import com.icecream.kwklasplus.core.academic.IosNoOpWebCookieStore
import com.icecream.kwklasplus.core.platform.SecureStore
import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.session.SessionResult
import com.icecream.kwklasplus.core.session.SessionLeaseManager
import com.icecream.kwklasplus.core.session.SessionLeaseResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import platform.Foundation.NSUserDefaults

// Swift에서 suspend 유스케이스를 completion으로 호출하기 위한 브릿지
class IosAuthRuntime(
    dependencies: IosSharedDependencies,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) {
    var dependencies: IosSharedDependencies = dependencies
        private set
    private val realDependencies = dependencies
    private val demoSuite = "com.icecream.kwklasplus.demo"

    fun beginDemo(accountId: String, password: String): Boolean {
        if (!com.icecream.kwklasplus.core.demo.DemoSession.begin(accountId, password)) return false
        stopSessionKeepAlive()
        val defaults = NSUserDefaults(suiteName = demoSuite)
        defaults.removePersistentDomainForName(demoSuite)
        defaults.setObject(accountId, "kwID")
        defaults.setObject("complete", "login_funnel_status")
        defaults.setBool(true, "demo_session_active")
        return attachDemo(defaults)
    }

    fun restoreDemo(): Boolean {
        val defaults = NSUserDefaults(suiteName = demoSuite)
        if (!defaults.boolForKey("demo_session_active")) return false
        com.icecream.kwklasplus.core.demo.DemoSession.restore()
        return attachDemo(defaults)
    }

    private fun attachDemo(defaults: NSUserDefaults): Boolean {
        cancelStartup()
        dependencies = IosSharedDependencies(
            defaults = defaults,
            secureStoreOverride = com.icecream.kwklasplus.core.demo.DemoSecureStore(),
            cookieStoreOverride = IosNoOpWebCookieStore(),
            sharedDefaults = defaults,
        )
        sessionLeaseManager = null
        return true
    }

    fun endDemo() {
        cancelStartup()
        stopSessionKeepAlive()
        NSUserDefaults.standardUserDefaults.removePersistentDomainForName(demoSuite)
        dependencies = realDependencies
        sessionLeaseManager = null
        com.icecream.kwklasplus.core.demo.DemoSession.end()
    }
    private var sessionLeaseManager: SessionLeaseManager? = null
    private var sessionKeepAliveJob: Job? = null

    private var startupJob: Job? = null

    fun cancelStartup() {
        startupJob?.cancel()
        startupJob = null
    }

    fun loadCredential(onResult: (StoredCredential?) -> Unit) {
        cancelStartup()
        startupJob = scope.launch {
            val credential = try {
                dependencies.credentialStore.load()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (isActive) onResult(credential)
        }
    }

    fun loadAccountId(onResult: (String?) -> Unit) {
        scope.launch {
            onResult(runCatching { dependencies.credentialStore.loadAccountId() }.getOrNull())
        }
    }

    fun restoreSession(onResult: (SessionResult) -> Unit) {
        cancelStartup()
        startupJob = scope.launch {
            val result = dependencies.sessionCoordinator.restore()
            if (isActive) onResult(result)
        }
    }

    fun maintainSession(userAgent: String, onResult: (SessionLeaseResult) -> Unit) {
        cancelStartup()
        startupJob = scope.launch {
            val manager = runCatching { leaseManager(userAgent) }.getOrNull()
            val result = manager?.maintain()
                ?: SessionLeaseResult.Retry(
                    failure = com.icecream.kwklasplus.core.session.SessionLeaseFailure.Storage,
                    retryAfterMillis = 60_000L,
                )
            if (isActive) onResult(result)
        }
    }

    fun prepareCredential(
        accountId: String,
        plainPassword: String,
        onResult: (CredentialPreparationResult) -> Unit,
    ) {
        cancelStartup()
        startupJob = scope.launch {
            val password = runCatching { PlainPassword.of(plainPassword) }.getOrNull()
            val result = if (password == null) {
                CredentialPreparationResult.Failure(com.icecream.kwklasplus.core.auth.AuthFailure.InvalidCredentials)
            } else {
                dependencies.prepareCredentialUseCase.prepare(accountId, password)
            }
            if (isActive) onResult(result)
        }
    }

    fun resumeLogin(
        driver: WebAuthDriver,
        credential: StoredCredential,
        onResult: (LoginResult) -> Unit,
    ) {
        cancelStartup()
        startupJob = scope.launch {
            val result = dependencies.loginUseCase(driver).resume(credential)
            if (isActive) onResult(result)
        }
    }

    fun resumeHttpLogin(
        tokenEncryptor: LoginTokenEncryptor,
        credential: StoredCredential,
        onResult: (LoginResult) -> Unit,
    ) {
        cancelStartup()
        startupJob = scope.launch {
            val result = dependencies.loginUseCase(dependencies.httpAuthDriver(tokenEncryptor))
                .resume(credential)
            if (isActive) onResult(result)
        }
    }

    fun startSessionKeepAlive(
        userAgent: String,
        initialDelayMillis: Long,
        onExpired: () -> Unit,
    ) {
        sessionKeepAliveJob?.cancel()
        sessionKeepAliveJob = scope.launch {
            if (initialDelayMillis > 0L) delay(initialDelayMillis)
            val manager = runCatching { leaseManager(userAgent) }.getOrNull() ?: return@launch
            while (isActive) {
                when (val result = manager.maintain()) {
                    is SessionLeaseResult.Active -> delay(result.nextCheckAfterMillis)
                    SessionLeaseResult.Missing -> return@launch
                    SessionLeaseResult.Expired -> {
                        onExpired()
                        return@launch
                    }
                    is SessionLeaseResult.Retry -> delay(result.retryAfterMillis)
                }
            }
        }
    }

    fun stopSessionKeepAlive() {
        sessionKeepAliveJob?.cancel()
        sessionKeepAliveJob = null
    }

    fun wipeForFailedLogin(onDone: () -> Unit) {
        cancelStartup()
        stopSessionKeepAlive()
        scope.launch {
            runCatching { dependencies.sessionCoordinator.expire() }
            runCatching { dependencies.credentialStore.clear() }
            runCatching { dependencies.libraryService.clearAll() }
            dependencies.clearNonSecretPreferences()
            onDone()
        }
    }

    private fun leaseManager(userAgent: String): SessionLeaseManager {
        val existing = sessionLeaseManager
        if (existing != null) return existing
        return dependencies.sessionLeaseManager(userAgent).also { sessionLeaseManager = it }
    }

    fun observeSessionToken(token: String, onResult: (SessionResult) -> Unit) {
        cancelStartup()
        startupJob = scope.launch {
            val secret = runCatching { SecretValue.of(token) }.getOrNull()
            val result = if (secret == null) {
                SessionResult.Expired
            } else {
                dependencies.sessionCoordinator.observe(secret)
            }
            if (isActive) onResult(result)
        }
    }

    companion object {
        fun createDefault(): IosAuthRuntime = IosAuthRuntime(IosSharedDependencies())

        fun create(defaults: NSUserDefaults): IosAuthRuntime =
            IosAuthRuntime(IosSharedDependencies.create(defaults = defaults))

        fun create(dependencies: IosSharedDependencies): IosAuthRuntime =
            IosAuthRuntime(dependencies)

        // NOTE: For tests that inject SecureStore. App code should use createDefault() or create(defaults:).
        fun createForTests(defaults: NSUserDefaults, secureStore: SecureStore): IosAuthRuntime =
            IosAuthRuntime(
                IosSharedDependencies(
                    defaults = defaults,
                    secureStoreOverride = secureStore,
                    cookieStoreOverride = IosNoOpWebCookieStore(),
                    sharedDefaults = defaults,
                ),
            )
    }
}
