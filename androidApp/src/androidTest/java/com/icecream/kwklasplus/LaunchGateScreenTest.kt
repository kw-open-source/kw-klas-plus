package com.icecream.kwklasplus

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.icecream.kwklasplus.core.GateState
import com.icecream.kwklasplus.core.LaunchNotice
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LaunchGateScreenTest {
    @get:Rule val compose = createComposeRule()
    private val notice = LaunchNotice(true, "제목", "본문", bypassText = "계속")

    @Test
    fun restrictedNoticeOnlyOffersRetry() {
        var retried = false
        compose.setContent {
            KlasPlusTheme { LaunchGateScreen(notice, GateState(notice), { retried = true }, {}) }
        }
        compose.onNodeWithText("계속").assertDoesNotExist()
        compose.onNodeWithText("다시 접속").performClick()
        compose.runOnIdle { assertTrue(retried) }
    }

    @Test
    fun cooldownOnlyDisablesRetry() {
        val allowed = notice.copy(allowBypass = true)
        compose.setContent {
            KlasPlusTheme { LaunchGateScreen(allowed, GateState(allowed, rateLimited = true), {}, {}) }
        }
        compose.onNodeWithText("다시 접속").assertIsNotEnabled()
        compose.onNodeWithText("계속").assertIsEnabled()
    }

    @Test
    fun retryDisablesBothButtons() {
        val allowed = notice.copy(allowBypass = true)
        compose.setContent {
            KlasPlusTheme { LaunchGateScreen(allowed, GateState(allowed, retrying = true), {}, {}) }
        }
        compose.onNodeWithText("계속").assertIsNotEnabled()
        compose.onNodeWithText("확인 중…").assertIsNotEnabled()
    }
}
