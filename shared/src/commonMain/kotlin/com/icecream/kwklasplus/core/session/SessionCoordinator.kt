package com.icecream.kwklasplus.core.session

import com.icecream.kwklasplus.core.diagnostics.*
import com.icecream.kwklasplus.core.security.SecretValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SessionCoordinator(
    private val sessionStore: SessionStore,
    private val cookieStore: WebCookieStore,
    private val clock: Clock,
    private val policy: SessionPolicy = SessionPolicy(),
    private val mutationGuard: SessionMutationGuard? = null,
) {
    private val mutationMutex = Mutex()
    private var generation = 0L
    private var backgroundReauthenticationAllowed = true

    suspend fun checkpoint(): Long = if (com.icecream.kwklasplus.core.demo.DemoSession.active) com.icecream.kwklasplus.core.demo.DemoSession.generation else mutate { currentGeneration() }

    suspend fun restore(): SessionResult = if (com.icecream.kwklasplus.core.demo.DemoSession.active) {
        if (com.icecream.kwklasplus.core.demo.DemoSession.hasSession) SessionResult.Active(com.icecream.kwklasplus.core.demo.DemoSession.session(clock.nowEpochMillis())) else SessionResult.Missing
    } else {
        var phase = RestorePhase.LOCK
        mutateSession { restoreLocked { phase = it } }.also {
            if (it is SessionResult.Failed) NativeDiagnostics.report(DiagnosticStage.SESSION_RESTORE, DiagnosticFailure.STORAGE, restorePhase = phase)
        }
    }

    private suspend fun restoreLocked(setPhase: (RestorePhase) -> Unit): SessionResult {
        setPhase(RestorePhase.READ)
        val stored = try {
            sessionStore.load()
        } catch (cause: Throwable) {
            return failure(cause)
        } ?: return SessionResult.Missing

        if (!policy.isUsable(stored, clock.nowEpochMillis())) {
            setPhase(RestorePhase.EXPIRED_CLEANUP)
            return clearExpired()
        }

        setPhase(RestorePhase.COOKIE)
        return try {
            cookieStore.setSessionCookie(stored.token)
            SessionResult.Active(stored)
        } catch (cause: Throwable) {
            failure(cause)
        }
    }

    suspend fun observe(token: SecretValue): SessionResult = mutateSession {
        observeLocked(token)
    }

    suspend fun observeIfStored(token: SecretValue): SessionResult = mutateSession {
        if (!backgroundAuthenticationAllowed() || sessionStore.load()?.token != token) {
            SessionResult.Expired
        } else observeLocked(token)
    }

    internal suspend fun refreshIfStored(token: SecretValue): SessionResult = mutateSession {
        val stored = sessionStore.load() ?: return@mutateSession SessionResult.Missing
        if (!backgroundAuthenticationAllowed()) return@mutateSession SessionResult.Expired
        if (stored.token != token) return@mutateSession SessionResult.Active(stored)
        observeLocked(token)
    }

    suspend fun observeIfCurrent(token: SecretValue, checkpoint: Long): SessionResult =
        mutateSession {
            if (checkpoint != currentGeneration() || !backgroundAuthenticationAllowed()) {
                SessionResult.Expired
            } else observeLocked(token)
        }

    private suspend fun observeLocked(token: SecretValue): SessionResult {
        val previous = try {
            sessionStore.load()
        } catch (cause: Throwable) {
            return failure(cause)
        }
        val next = Session(token, clock.nowEpochMillis())

        return try {
            sessionStore.save(next)
            cookieStore.setSessionCookie(token)
            advanceGeneration()
            backgroundReauthenticationAllowed = true
            SessionResult.Active(next)
        } catch (cause: Throwable) {
            withContext(NonCancellable) { restorePrevious(previous) }
            failure(cause)
        }
    }

    suspend fun expire(): SessionResult = if (com.icecream.kwklasplus.core.demo.DemoSession.active) {
        com.icecream.kwklasplus.core.demo.DemoSession.expire()
        SessionResult.Expired
    } else mutateSession { expireLocked() }

    suspend fun resolveHomeExpiry(requestToken: SecretValue?, confirmed: Boolean): SessionResult {
        if (confirmed && requestToken != null && !com.icecream.kwklasplus.core.demo.DemoSession.active) {
            val result = expireIfStored(requestToken)
            return if (result is SessionResult.Active) restore() else result
        }
        val current = restore()
        if (current !is SessionResult.Active || current.session.token != requestToken) return current
        if (confirmed) com.icecream.kwklasplus.core.demo.DemoSession.expire()
        return SessionResult.Expired
    }

    suspend fun expireIfStored(token: SecretValue): SessionResult = mutateSession {
        val stored = sessionStore.load() ?: return@mutateSession SessionResult.Missing
        if (stored.token == token) expireLocked() else SessionResult.Active(stored)
    }

    private suspend fun clearSessionData() {
        withContext(NonCancellable) {
            try {
                sessionStore.clear()
            } finally {
                cookieStore.clearSessionCookie()
            }
        }
    }

    private suspend fun expireLocked(): SessionResult {
        var generationError: Throwable? = null
        try {
            advanceGeneration(false)
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: Throwable) {
            generationError = cause
        }
        backgroundReauthenticationAllowed = false
        return try {
            clearSessionData()
            generationError?.let(::failure) ?: SessionResult.Expired
        } catch (cause: Throwable) {
            failure(cause)
        }
    }

    private suspend fun clearExpired(): SessionResult {
        var generationError: Throwable? = null
        try {
            advanceGeneration()
        } catch (cause: CancellationException) {
            throw cause
        } catch (cause: Throwable) {
            generationError = cause
        }
        return try {
            clearSessionData()
            generationError?.let(::failure) ?: SessionResult.Expired
        } catch (cause: Throwable) {
            failure(cause)
        }
    }

    private fun currentGeneration(): Long = mutationGuard?.generation() ?: generation

    private fun backgroundAuthenticationAllowed(): Boolean =
        mutationGuard?.backgroundAuthenticationAllowed() ?: backgroundReauthenticationAllowed

    private fun advanceGeneration(allowed: Boolean = true) {
        if (mutationGuard == null) generation++ else mutationGuard.advanceGeneration(allowed)
    }

    private suspend fun <T> mutate(block: suspend () -> T): T = mutationMutex.withLock {
        mutationGuard?.acquire()
        try { block() } finally { mutationGuard?.release() }
    }

    private suspend fun mutateSession(block: suspend () -> SessionResult): SessionResult = try {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) SessionResult.Expired else mutate(block)
    } catch (cause: CancellationException) {
        throw cause
    } catch (cause: Throwable) {
        failure(cause)
    }

    private fun failure(cause: Throwable): SessionResult.Failed {
        if (cause is CancellationException) throw cause
        return SessionResult.Failed(cause)
    }

    private suspend fun restorePrevious(previous: Session?) {
        runCatching {
            if (previous == null) {
                clearSessionData()
            } else {
                sessionStore.save(previous)
                cookieStore.setSessionCookie(previous.token)
            }
        }
    }
}
