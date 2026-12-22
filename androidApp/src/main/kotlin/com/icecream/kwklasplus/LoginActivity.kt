package com.icecream.kwklasplus

import com.icecream.kwklasplus.widget.WidgetNavigation
import com.icecream.kwklasplus.widget.AcademicWidgets
import com.icecream.kwklasplus.manager.AppLockManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import com.icecream.kwklasplus.notification.DeadlineNotificationSettingsActivity
import com.icecream.kwklasplus.notification.NoticeSettingsActivity
import com.icecream.kwklasplus.notification.noticePermissionGranted
import com.icecream.kwklasplus.core.notification.ReminderSettingsUi
import androidx.activity.compose.setContent
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.icecream.kwklasplus.core.auth.AuthFailure
import com.icecream.kwklasplus.core.auth.LoginFailureNotices
import com.icecream.kwklasplus.feature.auth.createLoginFailureDialog
import com.icecream.kwklasplus.core.auth.CredentialPreparationResult
import com.icecream.kwklasplus.core.auth.LoginResult
import com.icecream.kwklasplus.core.auth.PlainPassword
import com.icecream.kwklasplus.feature.auth.LoginFunnelScreen
import com.icecream.kwklasplus.feature.auth.LoginFunnelStep
import com.icecream.kwklasplus.feature.auth.LoginFunnelUiState
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import com.icecream.kwklasplus.platform.navigation.openWebRoute
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

class LoginActivity : AppCompatActivity() {
    private var onboardingVisible by mutableStateOf(true)
    private var studentId by mutableStateOf("")
    private var password by mutableStateOf("")
    private var funnelStep by mutableStateOf(LoginFunnelStep.StudentId)
    private var libraryPassword by mutableStateOf("")
    private var libraryPhone by mutableStateOf("")
    private var canReturnToOnboarding = false
    private var funnelError by mutableStateOf<String?>(null)
    private var appLockEnabled by mutableStateOf(false)
    private val notices get() = (application as MainApplication).notices
    private var noticeNotificationsEnabled by mutableStateOf(false)
    private var deadlineNotificationsEnabled by mutableStateOf(false)
    private var lockSetupBusy by mutableStateOf(false)
    private var notificationBusy by mutableStateOf(false)
    private var settingsReady by mutableStateOf(false)
    private var settingsRefreshFailed by mutableStateOf(false)
    private var settingsRefreshJob: Job? = null
    private var hasAppLockPin by mutableStateOf(true)

    private val notificationSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        lifecycleScope.launch {
            try {
                val attempt = result.data?.getLongExtra("consent_attempt", 0L) ?: 0L
                appDependencies.reminders.cancelConsentAndWait(attempt)
                val state = appDependencies.reminders.consent.state()
                deadlineNotificationsEnabled = state.enabled
                notificationBusy = false
                if (funnelStep == LoginFunnelStep.Notifications && state.status == "COMPLETED" && state.enabled) continueFunnel()
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                notificationBusy = false
                funnelError = "알림 설정을 확인하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    private val lockSetup = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        lockSetupBusy = false
        lifecycleScope.launch {
            try {
                if (result.resultCode == android.app.Activity.RESULT_OK && funnelStep in listOf(LoginFunnelStep.AppLock, LoginFunnelStep.Agreements) &&
                    AppLockManager.hasPassword(this@LoginActivity)) {
                    AppLockManager.setAppLockEnabled(this@LoginActivity, true)
                    appLockEnabled = AppLockManager.isAppLockEnabled(this@LoginActivity)
                    if (appLockEnabled && funnelStep == LoginFunnelStep.AppLock) continueFunnel()
                }
                refreshRecommendationSettings()
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                funnelError = "앱 잠금 설정을 확인하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    private fun refreshRecommendationSettings() {
        noticeNotificationsEnabled = notices.controller.prefs.enabled && noticePermissionGranted()
        settingsRefreshJob?.cancel()
        settingsReady = false
        settingsRefreshFailed = false
        settingsRefreshJob = lifecycleScope.launch {
            try {
                appLockEnabled = AppLockManager.isAppLockEnabled(this@LoginActivity)
                hasAppLockPin = AppLockManager.hasPassword(this@LoginActivity)
                deadlineNotificationsEnabled = appDependencies.reminders.consent.state().enabled
                settingsReady = true
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                settingsRefreshFailed = true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (funnelStep in listOf(LoginFunnelStep.AppLock, LoginFunnelStep.Notifications, LoginFunnelStep.Agreements)) refreshRecommendationSettings()
    }

    private fun configureAppLock() {
        if (funnelStep !in listOf(LoginFunnelStep.AppLock, LoginFunnelStep.Agreements) || lockSetupBusy ||
            appPreferences.getString(LoginFunnelStatus.KEY, null) != LoginFunnelStatus.SETUP) return
        lockSetupBusy = true
        lifecycleScope.launch {
            try {
                if (AppLockManager.hasPassword(this@LoginActivity)) {
                    lockSetupBusy = false
                    refreshRecommendationSettings()
                    return@launch
                }
                lockSetup.launch(Intent(this@LoginActivity, LockActivity::class.java).putExtra("MODE", "SET"))
            } catch (cause: Exception) {
                lockSetupBusy = false
                if (cause is CancellationException) throw cause
                funnelError = "앱 잠금 설정을 시작하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    private fun disableNotifications() {
        if (notificationBusy) return
        notificationBusy = true
        lifecycleScope.launch {
            try {
                deadlineNotificationsEnabled = appDependencies.reminders.consent.request(false, ReminderSettingsUi { false }).enabled
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                funnelError = "알림 설정을 변경하지 못했어요."
            } finally {
                notificationBusy = false
            }
        }
    }

    private fun configureNotifications() {
        if (funnelStep !in listOf(LoginFunnelStep.Notifications, LoginFunnelStep.Agreements) ||
            appPreferences.getString(LoginFunnelStatus.KEY, null) != LoginFunnelStatus.SETUP) return
        if (notificationBusy) return
        notificationBusy = true
        lifecycleScope.launch {
            try {
                var sheetLaunched = false
                val state = appDependencies.reminders.consent.request(true, ReminderSettingsUi { attempt ->
                    notificationSettings.launch(Intent(this@LoginActivity, DeadlineNotificationSettingsActivity::class.java).putExtra("consent_attempt", attempt))
                    sheetLaunched = true
                    true
                })
                if (!sheetLaunched || !state.pending) {
                    notificationBusy = false
                    if (!state.enabled) funnelError = "알림 설정을 시작하지 못했어요. 다시 시도해 주세요."
                }
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                notificationBusy = false
                funnelError = "알림 설정을 시작하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockPortraitOnPhone()
        lifecycleScope.launch {
            appDependencies.reminders.settingsRevision.collect {
                if (funnelStep == LoginFunnelStep.Notifications) refreshRecommendationSettings()
            }
        }
        onboardingVisible = savedInstanceState?.getBoolean(STATE_ONBOARDING_VISIBLE) ?: true
        studentId = savedInstanceState?.getString(STATE_STUDENT_ID).orEmpty()
        val persistedStatus = appPreferences.getString(LoginFunnelStatus.KEY, null)
        funnelStep = savedInstanceState?.getString(STATE_FUNNEL_STEP)
            ?.let { runCatching { LoginFunnelStep.valueOf(if (it == "Recommendations") "AppLock" else it) }.getOrNull() }
            ?: LoginFunnelStatus.initialStep(persistedStatus)
        if (funnelStep == LoginFunnelStep.Authenticating) funnelStep = LoginFunnelStep.Password
        if (persistedStatus != LoginFunnelStatus.SETUP && funnelStep in listOf(
                LoginFunnelStep.Library, LoginFunnelStep.Agreements, LoginFunnelStep.AppLock, LoginFunnelStep.Notifications,
                LoginFunnelStep.Complete,
            )) funnelStep = LoginFunnelStatus.initialStep(persistedStatus)
        if (persistedStatus == LoginFunnelStatus.SETUP) {
            funnelStep = LoginFunnelStep.Agreements
            onboardingVisible = false
        }
        canReturnToOnboarding = savedInstanceState?.getBoolean(STATE_CAN_RETURN_TO_ONBOARDING) ?: false
        libraryPhone = (savedInstanceState?.getString(STATE_LIBRARY_PHONE)
            ?: appPreferences.getString(AppPrefs.LIBRARY_PHONE, "").orEmpty())
            .filter { it in '0'..'9' }
        if (funnelStep == LoginFunnelStep.Library || funnelStep == LoginFunnelStep.Password) {
            onboardingVisible = false
        }

        setContent {
            KlasPlusTheme {
                if (!onboardingVisible && funnelStep == LoginFunnelStep.Agreements && !com.icecream.kwklasplus.core.demo.DemoSession.active) {
                    androidx.compose.runtime.LaunchedEffect(Unit) { notices.markPromptSeen() }
                }
                androidx.compose.animation.Crossfade(targetState = onboardingVisible, label = "온보딩 전환") { showIntro ->
                if (showIntro) {
                    com.icecream.kwklasplus.feature.auth.OnboardingContent(
                        onStartClick = { canReturnToOnboarding = true; onboardingVisible = false },
                        autoAdvance = true,
                    )
                } else LoginFunnelScreen(
                    state = LoginFunnelUiState(
                        step = funnelStep,
                        studentId = studentId,
                        password = password,
                        libraryPassword = libraryPassword,
                        libraryPhone = libraryPhone,
                        error = funnelError,
                        appLockEnabled = appLockEnabled,
                        canConfigureAppLock = settingsReady && !hasAppLockPin && !appLockEnabled,
                        settingsReady = settingsReady,
                        settingsRefreshFailed = settingsRefreshFailed,
                        settingsBusy = lockSetupBusy || notificationBusy,
                        deadlineNotificationsEnabled = deadlineNotificationsEnabled,
                        noticeNotificationsEnabled = noticeNotificationsEnabled,
                    ),
                    onStudentIdChange = ::updateStudentId,
                    onPasswordChange = { value ->
                        if (funnelStep == LoginFunnelStep.Password && value != password) {
                            password = value
                            funnelError = null
                        }
                    },
                    onLibraryPasswordChange = { libraryPassword = it },
                    onLibraryPhoneChange = { value -> libraryPhone = value.filter { it in '0'..'9' } },
                    onContinue = ::continueFunnel,
                    onConfigureNotifications = ::configureNotifications,
                    onDisableNotifications = ::disableNotifications,
                    onNoticeChange = { enabled ->
                        if (enabled) {
                            startActivity(Intent(this, NoticeSettingsActivity::class.java)
                                .putExtra(NoticeSettingsActivity.ENABLE_ON_ENTRY, true))
                        } else {
                            notices.controller.enable(false)
                            noticeNotificationsEnabled = false
                        }
                    },
                    onRetrySettings = ::refreshRecommendationSettings,
                    onConfigureAppLock = ::configureAppLock,
                    onBack = ::backFunnel,
                    onSkipLibrary = {
                        if (funnelStep == LoginFunnelStep.Library &&
                            appPreferences.getString(LoginFunnelStatus.KEY, null) == LoginFunnelStatus.SETUP
                        ) {
                            libraryPassword = ""
                            funnelError = null
                            advanceAfterLibrary()
                        } else {
                            funnelError = "설정 상태를 확인하지 못했어요. 다시 시도해 주세요."
                        }
                    },
                    onSaveLibrary = ::saveLibrary,
                    onPrivacyDetails = {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://klasplus.yuntae.in/privacy")))
                    },
                    onTermsDetails = {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://klasplus.yuntae.in/tos")))
                    },
                    onFindId = { openWebRoute("https://klas.kw.ac.kr/usr/cmn/login/modal/UserFindMemberNoPage.do", null) },
                    onFindPassword = { openWebRoute("https://klas.kw.ac.kr/usr/cmn/login/modal/UserFindPwdPage.do", null) },
                    canReturnToOnboarding = canReturnToOnboarding,
                )
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (onboardingVisible) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                } else if ((funnelStep == LoginFunnelStep.StudentId && canReturnToOnboarding) ||
                    funnelStep == LoginFunnelStep.Password || funnelStep == LoginFunnelStep.Agreements ||
                    funnelStep == LoginFunnelStep.AppLock || funnelStep == LoginFunnelStep.Notifications || funnelStep == LoginFunnelStep.Complete) {
                    backFunnel()
                } else if (funnelStep != LoginFunnelStep.Authenticating) {
                    moveTaskToBack(true)
                }
            }
        })

        if (savedInstanceState == null) {
            lifecycleScope.launch {
                val savedAccountId = runCatching {
                    appDependencies.credentialStore.loadAccountId()
                }.getOrNull()
                if (!savedAccountId.isNullOrBlank()) {
                    studentId = savedAccountId
                    onboardingVisible = false
                }
            }
        }
    }

    private fun openDemoHome() {
        appDependencies.sessionKeepAlive.onSessionCleared()
        if (!appPreferences.edit().clear().putBoolean("demo_session_active", true).putString(AppPrefs.KW_ID, com.icecream.kwklasplus.core.demo.DemoSession.ACCOUNT_ID)
                .putString(LoginFunnelStatus.KEY, LoginFunnelStatus.COMPLETE).commit()) {
            com.icecream.kwklasplus.core.demo.DemoSession.end()
            failAuthentication(AuthFailure.Storage)
            return
        }
        startActivity(Intent(this, HomeActivity::class.java))
        finish()
    }

    private fun submitLogin() {
        if (password.isEmpty()) return
        if (com.icecream.kwklasplus.core.demo.DemoSession.isDemoAccount(studentId)) {
            val accepted = com.icecream.kwklasplus.core.demo.DemoSession.begin(studentId, password)
            if (!accepted) {
                failLogin("학번 또는 비밀번호를 확인해 주세요.")
                return
            }
            password = ""
            openDemoHome()
            return
        }
        if (studentId.length != LoginFunnelStatus.STUDENT_ID_LENGTH) {
            funnelError = "학번을 확인해 주세요."
            return
        }
        if (!appPreferences.edit().putString(LoginFunnelStatus.KEY, LoginFunnelStatus.AUTHENTICATING).commit()) {
            failAuthentication(AuthFailure.Storage)
            return
        }
        AcademicWidgets.renderAll(this)
        funnelStep = LoginFunnelStep.Authenticating
        val plainPassword = PlainPassword.of(password)
        prepareCredential(studentId, plainPassword)
    }

    private fun updateStudentId(input: String) {
        if (input.length > LoginFunnelStatus.STUDENT_ID_LENGTH || !input.all(Char::isDigit)) return
        val advance = LoginFunnelStatus.shouldAdvanceToPassword(studentId, input, funnelStep)
        studentId = input
        funnelError = null
        if (advance) funnelStep = LoginFunnelStep.Password
    }

    private fun prepareCredential(id: String, plainPassword: PlainPassword) {
        lifecycleScope.launch {
            try {
                when (val result = appDependencies.prepareCredentialUseCase.prepare(id, plainPassword)) {
                is CredentialPreparationResult.Success -> {
                    when (val login = appDependencies.loginUseCase(appDependencies.httpAuthDriver()).resume(result.credential)) {
                        is LoginResult.Authenticated -> {
                            password = ""
                            if (!appPreferences.edit().putString(LoginFunnelStatus.KEY, LoginFunnelStatus.SETUP).commit()) {
                                failAuthentication(AuthFailure.Storage)
                                return@launch
                            }
                            AcademicWidgets.renderAll(this@LoginActivity)
                            funnelStep = LoginFunnelStep.Agreements
                            funnelError = null
                            refreshRecommendationSettings()
                        }
                        is LoginResult.UserActionRequired -> failAuthentication(login.failure)
                        is LoginResult.Failed -> failAuthentication(login.failure, login.diagnosticSummary)
                    }
                }
                is CredentialPreparationResult.Failure -> {
                    failAuthentication(result.failure)
                }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failAuthentication(AuthFailure.Network)
            }
        }
    }

    private fun failAuthentication(failure: AuthFailure, responseSummary: String? = null) {
        if (isFinishing || isDestroyed) return
        val notice = LoginFailureNotices.notice(failure, returning = false, responseSummary)
        if (notice.credentialMismatch) {
            failLogin(notice.message)
        } else {
            funnelStep = LoginFunnelStep.Password
            funnelError = null
            if (failure != AuthFailure.UserCancelled) {
                createLoginFailureDialog(notice, close = {}).show()
            }
        }
    }

    private fun failLogin(message: String) {
        funnelError = message
        funnelStep = LoginFunnelStep.Password
    }

    private fun continueFunnel() {
        when (funnelStep) {
            LoginFunnelStep.StudentId -> if (studentId.length == LoginFunnelStatus.STUDENT_ID_LENGTH) {
                funnelStep = LoginFunnelStep.Password
            }
            LoginFunnelStep.Password -> submitLogin()
            LoginFunnelStep.Agreements -> {
                if (lockSetupBusy || notificationBusy) return
                finishFunnel()
            }
            LoginFunnelStep.AppLock, LoginFunnelStep.Notifications -> {
                if (appPreferences.getString(LoginFunnelStatus.KEY, null) == LoginFunnelStatus.SETUP) {
                    funnelError = null
                    funnelStep = if (funnelStep == LoginFunnelStep.AppLock) LoginFunnelStep.Notifications else LoginFunnelStep.Agreements
                } else funnelError = "설정 상태를 확인하지 못했어요. 다시 시도해 주세요."
            }
            LoginFunnelStep.Complete -> Unit
            else -> Unit
        }
    }

    private fun backFunnel() {
        if (funnelStep == LoginFunnelStep.Notifications) {
            lifecycleScope.launch {
                try {
                    val hasPassword = AppLockManager.hasPassword(this@LoginActivity)
                    if (funnelStep == LoginFunnelStep.Notifications) {
                        funnelStep = LoginFunnelStatus.stepBeforeNotifications(hasPassword)
                    }
                } catch (cause: Exception) {
                    if (cause is CancellationException) throw cause
                    funnelError = "앱 잠금 설정을 확인하지 못했어요. 다시 시도해 주세요."
                }
            }
            return
        }
        funnelStep = when (funnelStep) {
            LoginFunnelStep.StudentId -> {
                if (canReturnToOnboarding) {
                    canReturnToOnboarding = false
                    onboardingVisible = true
                }
                funnelStep
            }
            LoginFunnelStep.Password -> {
                password = ""
                LoginFunnelStep.StudentId
            }
            LoginFunnelStep.Agreements -> LoginFunnelStep.Agreements
            LoginFunnelStep.AppLock -> LoginFunnelStep.Library
            LoginFunnelStep.Complete -> LoginFunnelStep.Agreements
            else -> funnelStep
        }
    }

    private fun advanceAfterLibrary() {
        lifecycleScope.launch {
            try {
                val hasPassword = AppLockManager.hasPassword(this@LoginActivity)
                if (funnelStep != LoginFunnelStep.Library ||
                    appPreferences.getString(LoginFunnelStatus.KEY, null) != LoginFunnelStatus.SETUP) return@launch
                funnelStep = LoginFunnelStatus.appLockRecommendationStep(hasPassword)
                refreshRecommendationSettings()
            } catch (cause: Exception) {
                if (cause is CancellationException) throw cause
                funnelError = "앱 잠금 설정을 확인하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    private fun saveLibrary() {
        if (funnelStep != LoginFunnelStep.Library ||
            appPreferences.getString(LoginFunnelStatus.KEY, null) != LoginFunnelStatus.SETUP
        ) {
            funnelError = "설정 상태를 확인하지 못했어요. 다시 시도해 주세요."
            return
        }
        if (studentId.isBlank() || libraryPassword.isBlank() || libraryPhone.isBlank()) return
        val secureSaved = encryptedPreferences.edit()
            .putString(AppPrefs.LIBRARY_PASSWORD, libraryPassword)
            .commit()
        if (!secureSaved) {
            funnelError = "출입증 정보를 안전하게 저장하지 못했어요."
            return
        }
        val settingsSaved = appPreferences.edit()
            .putString(AppPrefs.LIBRARY_STD_NUMBER, studentId)
            .putString(AppPrefs.LIBRARY_PHONE, libraryPhone)
            .remove(AppPrefs.LIBRARY_PASSWORD)
            .commit()
        if (!settingsSaved) {
            funnelError = "출입증 설정을 저장하지 못했어요."
            return
        }
        libraryPassword = ""
        funnelError = null
        advanceAfterLibrary()
    }

    private fun finishFunnel() {
        if (
            funnelStep != LoginFunnelStep.Agreements ||
            appPreferences.getString(LoginFunnelStatus.KEY, null) != LoginFunnelStatus.SETUP
        ) {
            funnelError = "설정 상태를 확인하지 못했어요. 다시 시도해 주세요."
            return
        }
        if (!appPreferences.edit().putString(LoginFunnelStatus.KEY, LoginFunnelStatus.COMPLETE).commit()) {
            funnelError = "설정 완료 상태를 저장하지 못했어요. 다시 시도해 주세요."
            return
        }
        appDependencies.reminders.foreground()
        appDependencies.academicWidgets.foreground()
        appDependencies.sessionKeepAlive.onSessionAvailable()
        openHomeAfterSetup()
    }

    private fun openHomeAfterSetup() {
        password = ""
        libraryPassword = ""
        startActivity(WidgetNavigation.forward(intent, Intent(this, HomeActivity::class.java)).putExtra("onboarding_complete", true))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        password = ""
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_ONBOARDING_VISIBLE, onboardingVisible)
        outState.putString(STATE_STUDENT_ID, studentId)
        outState.putBoolean(STATE_CAN_RETURN_TO_ONBOARDING, canReturnToOnboarding)
        outState.putString(STATE_FUNNEL_STEP, funnelStep.name)
        outState.putString(STATE_LIBRARY_PHONE, libraryPhone)
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val STATE_ONBOARDING_VISIBLE = "onboarding_visible"
        const val STATE_STUDENT_ID = "student_id"
        const val STATE_CAN_RETURN_TO_ONBOARDING = "can_return_to_onboarding"
        const val STATE_FUNNEL_STEP = "funnel_step"
        const val STATE_LIBRARY_PHONE = "library_phone_input"
    }
}
