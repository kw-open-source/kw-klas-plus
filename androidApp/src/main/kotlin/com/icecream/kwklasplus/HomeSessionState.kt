package com.icecream.kwklasplus

import com.icecream.kwklasplus.core.session.SessionResult

internal class HomeSessionState(private val load: suspend () -> SessionResult) {
    var token = ""
        private set
    var closed = false
        private set

    suspend fun restore(): SessionResult {
        if (closed) return SessionResult.Missing
        return accept(load())
    }

    fun accept(result: SessionResult): SessionResult {
        if (closed) return SessionResult.Missing
        when (result) {
            is SessionResult.Active -> token = result.session.token.reveal()
            SessionResult.Missing, SessionResult.Expired -> token = ""
            is SessionResult.Failed -> Unit
        }
        return result
    }

    fun close() {
        closed = true
        token = ""
    }
}
