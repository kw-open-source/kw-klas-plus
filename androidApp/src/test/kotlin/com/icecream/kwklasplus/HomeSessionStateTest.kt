package com.icecream.kwklasplus

import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.session.Session
import com.icecream.kwklasplus.core.session.SessionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSessionStateTest {
    @Test fun restoredTokenReplacesRouteTokenAndLogoutRejectsLateRestore() = runBlocking {
        var token = "initial"
        var beforeReturn = {}
        val state = HomeSessionState {
            beforeReturn()
            SessionResult.Active(Session(SecretValue.of(token), 1))
        }
        state.restore()
        assertEquals(token, state.token)
        token = "refreshed"
        state.restore()
        assertEquals(token, state.token)
        beforeReturn = { state.close() }
        assertEquals(SessionResult.Missing, state.restore())
        assertEquals("", state.token)
    }
}
