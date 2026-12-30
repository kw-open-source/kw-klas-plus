package com.icecream.kwklasplus.core.auth

import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.session.Session
import com.icecream.kwklasplus.core.session.SessionMutationGuard
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class StoredCredential(
    val accountId: String,
    val encryptedPassword: SecretValue,
) {
    init {
        require(accountId.isNotBlank())
    }
}

interface CredentialStore {
    suspend fun load(): StoredCredential?
    suspend fun loadAccountId(): String?
    suspend fun save(credential: StoredCredential)
    suspend fun clearPassword()
    suspend fun clear()
}

// iOS의 앱과 백그라운드 호스트가 서로 다른 의존성 인스턴스를 사용할 수 있다.
internal class SerializedCredentialStore(
    private val store: CredentialStore,
    private val mutationGuard: SessionMutationGuard? = null,
) : CredentialStore {
    private companion object {
        val lock = Mutex()
    }

    private suspend fun <T> exclusive(block: suspend () -> T): T = lock.withLock {
        mutationGuard?.acquire()
        try {
            block()
        } finally {
            mutationGuard?.release()
        }
    }

    override suspend fun load() = exclusive { store.load() }
    override suspend fun loadAccountId() = exclusive { store.loadAccountId() }
    override suspend fun save(credential: StoredCredential) = exclusive { store.save(credential) }
    override suspend fun clearPassword() = exclusive { store.clearPassword() }
    override suspend fun clear() = exclusive { store.clear() }

    suspend fun clearPasswordIfMatches(rejected: StoredCredential) = exclusive {
        if (store.load() == rejected) store.clearPassword()
    }
}

sealed interface AuthFailure {
    data object Network : AuthFailure
    data object Timeout : AuthFailure
    data object InvalidCredentials : AuthFailure
    data class CredentialMismatch(val failureCount: Int) : AuthFailure
    data object TwoFactorRequired : AuthFailure
    data object UnrecognizedConfirmation : AuthFailure
    data object MalformedResponse : AuthFailure
    data object Storage : AuthFailure
    data object CaptchaRequired : AuthFailure
    data object TemporaryPasswordChangeRequired : AuthFailure
    data object UserCancelled : AuthFailure
}

sealed interface AuthState {
    data object Initializing : AuthState
    data object SignedOut : AuthState
    data class AwaitingWebLogin(val credential: StoredCredential) : AuthState
    data class SignedIn(val session: Session) : AuthState
    data class RecoverableFailure(val failure: AuthFailure) : AuthState
    data class UserActionRequired(val failure: AuthFailure) : AuthState
}

sealed interface AuthEvent {
    data class Bootstrap(
        val credential: StoredCredential?,
        val session: Session?,
        val nowEpochMillis: Long,
    ) : AuthEvent

    data class CredentialEncrypted(val credential: StoredCredential) : AuthEvent
    data class SessionObserved(val session: Session) : AuthEvent
    data class LoginFailed(val failure: AuthFailure) : AuthEvent
    data object Logout : AuthEvent
}
