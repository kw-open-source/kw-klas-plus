package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.auth.*
import com.icecream.kwklasplus.core.network.KlasUserAgent
import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.session.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

sealed interface CalendarSyncResult {
    data class Success(val events: List<CalendarEvent>) : CalendarSyncResult
    data object NeedsLogin : CalendarSyncResult
    data object Retry : CalendarSyncResult
}

class CalendarSyncUseCase(
    private val leases: SessionLeaseGateway,
    private val auth: WebAuthDriver,
    private val repository: CalendarRepository,
    private val sessionCoordinator: SessionCoordinator,
    private val onInvalidCredentials: suspend (StoredCredential) -> Unit = {},
) {
    suspend fun checkpoint(): Long = sessionCoordinator.checkpoint()

    suspend fun sync(credential: StoredCredential?, token: SecretValue?, ua: KlasUserAgent,
                     start: String, end: String, checkpoint: Long? = null): CalendarSyncResult =
        syncPrimary(credential, token, ua, start, end, checkpoint).first

    /**
     * KLAS MySchdulMonthTableList.do는 요청 1회당 단일 월만 반환하므로
     * 첫 월(당월) 인증·조회 성공 후 나머지 월 범위를 병렬 조회해 병합한다.
     */
    suspend fun syncMonths(
        credential: StoredCredential?,
        token: SecretValue?,
        ua: KlasUserAgent,
        monthRanges: List<Pair<String, String>>,
        checkpoint: Long? = null,
    ): CalendarSyncResult {
        if (monthRanges.isEmpty()) return CalendarSyncResult.Success(emptyList())
        val (primaryStart, primaryEnd) = monthRanges.first()
        val (primaryResult, activeToken) = syncPrimary(credential, token, ua, primaryStart, primaryEnd, checkpoint)
        if (primaryResult !is CalendarSyncResult.Success || monthRanges.size == 1 || activeToken == null) {
            return primaryResult
        }
        val extraEvents = coroutineScope {
            monthRanges.drop(1).map { (start, end) ->
                async {
                    when (val res = repository.fetch(activeToken, ua, start, end)) {
                        is CalendarResult.Success -> if (start < primaryStart) {
                            res.events.filter { it.start.take(10) <= primaryEnd && it.end.take(10) >= primaryStart }
                        } else res.events
                        else -> emptyList()
                    }
                }
            }.awaitAll().flatten()
        }
        val merged = (primaryResult.events + extraEvents)
            .distinctBy { listOf(it.kind, it.id, it.start, it.end) }
            .sortedWith(compareBy({ it.start }, { it.end }, { it.id }))
        return CalendarSyncResult.Success(merged)
    }

    private suspend fun syncPrimary(
        credential: StoredCredential?,
        token: SecretValue?,
        ua: KlasUserAgent,
        start: String,
        end: String,
        checkpoint: Long? = null,
    ): Pair<CalendarSyncResult, SecretValue?> {
        val sessionCheckpoint = checkpoint ?: sessionCoordinator.checkpoint()
        if (token != null) {
            when (val result = repository.fetch(token, ua, start, end)) {
                is CalendarResult.Success -> return CalendarSyncResult.Success(result.events) to token
                CalendarResult.SessionExpired -> Unit
                else -> return CalendarSyncResult.Retry to null
            }
        }
        if (credential == null) return CalendarSyncResult.NeedsLogin to null
        return when (val login = auth.authenticate(credential)) {
            is WebAuthResult.Failure -> when (login.failure) {
                AuthFailure.InvalidCredentials, is AuthFailure.CredentialMismatch -> {
                    if (sessionCoordinator.checkpoint() == sessionCheckpoint) {
                        try {
                            onInvalidCredentials(credential)
                        } catch (cause: kotlinx.coroutines.CancellationException) {
                            throw cause
                        } catch (_: Throwable) {
                        }
                    }
                    CalendarSyncResult.NeedsLogin to null
                }
                AuthFailure.CaptchaRequired, AuthFailure.TwoFactorRequired, AuthFailure.TemporaryPasswordChangeRequired,
                AuthFailure.UnrecognizedConfirmation, AuthFailure.UserCancelled -> CalendarSyncResult.NeedsLogin to null
                else -> CalendarSyncResult.Retry to null
            }
            is WebAuthResult.SessionObserved -> when (val info = leases.fetchInfo(login.token, ua)) {
                is SessionInfoResult.Success -> if (info.info.remainingSeconds > 0) {
                    when (val session = sessionCoordinator.observeIfCurrent(login.token, sessionCheckpoint)) {
                        is SessionResult.Active -> when (val result = repository.fetch(session.session.token, ua, start, end)) {
                            is CalendarResult.Success -> CalendarSyncResult.Success(result.events) to session.session.token
                            CalendarResult.SessionExpired -> CalendarSyncResult.NeedsLogin to null
                            else -> CalendarSyncResult.Retry to null
                        }
                        SessionResult.Expired -> CalendarSyncResult.NeedsLogin to null
                        else -> CalendarSyncResult.Retry to null
                    }
                } else CalendarSyncResult.NeedsLogin to null
                SessionInfoResult.SessionExpired -> CalendarSyncResult.NeedsLogin to null
                else -> CalendarSyncResult.Retry to null
            }
        }
    }
}
