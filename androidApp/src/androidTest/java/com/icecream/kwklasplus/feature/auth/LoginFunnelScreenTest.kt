package com.icecream.kwklasplus.feature.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Bitmap
import java.io.File
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Rule
import org.junit.Test

class LoginFunnelScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun completionShowsLoadingWithoutCta() {
        rule.setContent {
            KlasPlusTheme { funnel(funnelState(LoginFunnelStep.Complete), {}, onContinue = {}) }
        }
        rule.onNodeWithTag("login_submit").assertDoesNotExist()
        rule.onNodeWithText("모든 준비가 끝났어요").assertIsDisplayed()
    }

    @Test
    fun studentIdShowsSecurityAndTermsBelowSubmit() {
        rule.setContent {
            KlasPlusTheme { funnel(funnelState(LoginFunnelStep.StudentId), {}, onContinue = {}) }
        }
        val security = rule.onNodeWithTag("login_security_link").performScrollTo().assertIsDisplayed()
        val terms = rule.onNodeWithTag("login_terms_notice").getUnclippedBoundsInRoot()
        val submit = rule.onNodeWithTag("login_submit").getUnclippedBoundsInRoot()
        org.junit.Assert.assertTrue(terms.top >= submit.bottom)
        org.junit.Assert.assertTrue(security.getUnclippedBoundsInRoot().top >= terms.bottom)
        rule.onNodeWithText("로그인하면 이용약관 및 개인정보 처리방침에 동의하게 됩니다.").assertIsDisplayed()
    }

    @Test
    fun passwordFailureKeepsInputAndErrorVisibleInShortViewport() {
        var state by mutableStateOf(funnelState(LoginFunnelStep.Password))
        val message = "KLAS 인증에 실패했어요. 학번과 비밀번호를 확인해 주세요."
        var keyboardBottom = 0
        var hideKeyboard: () -> Unit = {}
        rule.setContent {
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
            keyboardBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current)
            hideKeyboard = { focus.clearFocus(); keyboard?.hide() }
            KlasPlusTheme {
                Box(Modifier.height(420.dp)) { funnel(state, { state = it }, onContinue = {}) }
            }
        }
        rule.runOnIdle { hideKeyboard() }
        rule.waitUntil("키보드가 닫혀 IME inset이 0이 됨", 15_000) {
            rule.runOnIdle { keyboardBottom == 0 }
        }
        rule.runOnIdle { state = state.copy(error = message) }
        rule.onNodeWithTag("login_password").assertIsDisplayed()
        rule.onNodeWithText(message).assertIsDisplayed()
        val field = rule.onNodeWithTag("login_password").fetchSemanticsNode().boundsInRoot
        val error = rule.onNodeWithText(message).fetchSemanticsNode().boundsInRoot
        val submit = rule.onNodeWithTag("login_submit").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue(error.top >= field.bottom)
        org.junit.Assert.assertTrue(error.bottom <= submit.top)
    }

    @Test
    fun termsAreShownOnLoginInputStepsOnly() {
        var state by mutableStateOf(funnelState(LoginFunnelStep.StudentId))
        rule.setContent {
            KlasPlusTheme { funnel(state, {}, onContinue = {}) }
        }
        rule.onNodeWithTag("login_terms_notice").assertExists()
        rule.runOnIdle { state = funnelState(LoginFunnelStep.Password) }
        rule.onNodeWithTag("login_security_link").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("login_terms_notice").assertIsDisplayed()
        rule.onNodeWithText("로그인하면 이용약관 및 개인정보 처리방침에 동의하게 됩니다.").assertIsDisplayed()
        rule.runOnIdle { state = funnelState(LoginFunnelStep.Agreements) }
        rule.onNodeWithTag("login_terms_notice").assertDoesNotExist()
        rule.onNodeWithText("이용약관", substring = true).assertDoesNotExist()
        rule.onNodeWithText("시작하기").assertIsDisplayed()
    }

    @Test
    fun appLockSwitchStaysVisibleAndBecomesReadOnlyAfterSetup() {
        var state by mutableStateOf(funnelState(LoginFunnelStep.Agreements).copy(
            settingsReady = true,
            canConfigureAppLock = true,
        ))
        rule.setContent {
            KlasPlusTheme {
                funnel(state, {}, onContinue = {}, onConfigureAppLock = {
                    state = state.copy(appLockEnabled = true, canConfigureAppLock = false)
                })
            }
        }
        val toggle = rule.onNodeWithTag("onboarding_app_lock_toggle")
        toggle.assertIsEnabled().performClick()
        toggle.assertIsDisplayed().assertIsOn().assertIsNotEnabled()
    }

    @Test
    fun authenticatedSetupShowsAgreementsWithoutOptionalStages() {
        var completed = 0
        val initialStep = LoginFunnelStatus.initialStep(LoginFunnelStatus.SETUP)
        var state by mutableStateOf(funnelState(initialStep))
        rule.setContent {
            KlasPlusTheme {
                funnel(state, { state = it }, onContinue = { completed++ })
            }
        }
        rule.onNodeWithTag("funnel_skip_library").assertDoesNotExist()
        rule.onNodeWithTag("funnel_skip_app_lock").assertDoesNotExist()
        rule.onNodeWithTag("funnel_skip_notifications").assertDoesNotExist()
        rule.onNodeWithTag("login_submit").performClick()
        rule.runOnIdle { org.junit.Assert.assertEquals(1, completed) }
    }

    @Test
    fun notificationPermissionOnlyStartsOnCtaAndCanBeSkipped() {
        var configured = 0
        var skipped = 0
        var locks = 0
        var state by mutableStateOf(funnelState(LoginFunnelStep.AppLock))
        rule.setContent {
            KlasPlusTheme {
                funnel(state, {},
                    onContinue = { skipped++; state = state.copy(step = LoginFunnelStep.Notifications) }, onConfigureNotifications = { configured++ }, onConfigureAppLock = { locks++ })
            }
        }
        rule.runOnIdle { org.junit.Assert.assertEquals(0, configured) }
        rule.onNodeWithTag("login_submit").performClick()
        rule.runOnIdle { org.junit.Assert.assertEquals(1, locks) }
        rule.onNodeWithTag("funnel_skip_app_lock").performClick()
        rule.onNodeWithTag("login_submit").performClick()
        rule.runOnIdle { org.junit.Assert.assertEquals(1, configured) }
        rule.onNodeWithTag("funnel_skip_notifications").performClick()
        rule.runOnIdle { org.junit.Assert.assertEquals(2, skipped) }
    }

    @Test
    fun enabledNotificationStageContinuesWithoutReopeningPermissionSheet() {
        var continued = 0
        var configured = 0
        rule.setContent {
            KlasPlusTheme {
                funnel(funnelState(LoginFunnelStep.Notifications).copy(deadlineNotificationsEnabled = true), {},
                    onContinue = { continued++ }, onConfigureNotifications = { configured++ })
            }
        }
        val screenshot = rule.onRoot().captureToImage().asAndroidBitmap()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.cacheDir, "deadline-onboarding-preview.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        rule.onNodeWithTag("login_submit").performClick()
        rule.runOnIdle {
            org.junit.Assert.assertEquals(1, continued)
            org.junit.Assert.assertEquals(0, configured)
        }
    }

    private fun funnelState(step: LoginFunnelStep) = LoginFunnelUiState(
        step = step,
        studentId = "",
        password = "",
        libraryPassword = "",
        libraryPhone = "",
        error = null,
    )

    @androidx.compose.runtime.Composable
    private fun funnel(
        state: LoginFunnelUiState,
        update: (LoginFunnelUiState) -> Unit,
        onContinue: () -> Unit,
        onSkipLibrary: () -> Unit = {},
        onConfigureNotifications: () -> Unit = {},
        onConfigureAppLock: () -> Unit = {},
    ) {
        LoginFunnelScreen(
            state = state,
            onStudentIdChange = { update(state.copy(studentId = it)) },
            onPasswordChange = { update(state.copy(password = it)) },
            onLibraryPasswordChange = { update(state.copy(libraryPassword = it)) },
            onLibraryPhoneChange = { update(state.copy(libraryPhone = it)) },
            onContinue = onContinue,
            onConfigureNotifications = onConfigureNotifications,
            onConfigureAppLock = onConfigureAppLock,
            onBack = {},
            onSkipLibrary = onSkipLibrary,
            onSaveLibrary = {},
            onPrivacyDetails = {},
            onTermsDetails = {},
            onFindId = {},
            onFindPassword = {},
        )
    }
}
