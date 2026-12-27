package com.icecream.kwklasplus

import android.animation.ValueAnimator
import android.content.Context
import com.icecream.kwklasplus.widget.WidgetNavigation
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.icecream.kwklasplus.core.auth.AuthFailure
import com.icecream.kwklasplus.core.auth.LoginFailureNotices
import com.icecream.kwklasplus.feature.auth.createLoginFailureDialog
import com.icecream.kwklasplus.core.auth.LoginResult
import com.icecream.kwklasplus.core.auth.StoredCredential
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import com.icecream.kwklasplus.core.session.SessionLeaseResult
import com.icecream.kwklasplus.feature.startup.AuthenticationLoadingScreen
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal fun Intent.isNoticeLauncherIntent(): Boolean =
    action == Intent.ACTION_MAIN && hasCategory(Intent.CATEGORY_LAUNCHER) && data == null

class MainActivity : AppCompatActivity() {

    private val entranceFinished = CompletableDeferred<Unit>()
    private var loadingMessage by mutableStateOf("로그인 중")
    private val handler = Handler(Looper.getMainLooper())
    private var loadingHintRunnable: Runnable? = null
    private var isLoginActivityStarted = false
    private var isHomeStarted = false
    private var errorDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.isNoticeLauncherIntent() &&
            (application as MainApplication).notices.openNotification(this, intent)
        ) {
            finish()
            return
        }
        if (savedInstanceState != null) {
            entranceFinished.complete(Unit)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashView ->
                val duration = splashView.iconAnimationDuration?.toMillis() ?: 0L
                val start = splashView.iconAnimationStart?.toEpochMilli()
                val remaining = if (start != null && ValueAnimator.areAnimatorsEnabled()) {
                    (start + duration - System.currentTimeMillis()).coerceIn(0L, duration)
                } else {
                    0L
                }
                splashView.postDelayed({
                    splashView.remove()
                    entranceFinished.complete(Unit)
                }, remaining)
            }
        }
        enableEdgeToEdge()
        setContent {
            KlasPlusTheme {
                AuthenticationLoadingScreen(
                    message = loadingMessage,
                    playEntrance = savedInstanceState == null && Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
                    onEntranceFinished = {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) entranceFinished.complete(Unit)
                    },
                )

            }
        }

        AppCompatDelegate.setDefaultNightMode(appNightMode)
        lockPortraitOnPhone()
        lifecycleScope.launch {
            access.state.collect { (notice) ->
                if (notice == null) {
                    if (!isFinishing) runStartup { routeFromSplash() }
                } else {
                    startupJob?.cancel()
                    cancelLoginTimers()
                    errorDialog?.dismiss()
                    errorDialog = null
                    isLoginActivityStarted = false
                    isHomeStarted = false
                }
            }
        }
    }

    private val access get() = (application as MainApplication).access
    private var startupJob: Job? = null

    private fun runStartup(action: suspend () -> Unit) {
        if (access.state.value.notice != null) return
        startupJob?.cancel()
        startupJob = lifecycleScope.launch { action() }
    }

    private suspend fun awaitSplashExit() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // 시스템 시작 화면이 생략되면 종료 콜백도 오지 않는다.
            withTimeoutOrNull(1000L) { entranceFinished.await() }
        } else {
            entranceFinished.await()
        }
    }

    private suspend fun routeFromSplash() {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) {
            awaitSplashExit()
            startActivity(WidgetNavigation.homeIntent(this, intent, reuseHome = true))
            finishSplashForHome()
            return
        }

        if (LoginFunnelStatus.blocksHome(appPreferences.getString(LoginFunnelStatus.KEY, null))) {
            openLoginFromSplash()
            return
        }

        if (!isNetworkConnected()) {
            awaitSplashExit()
            if (isFinishing || isDestroyed || errorDialog != null) return
            val dialog = MaterialAlertDialogBuilder(this)
                .setTitle("네트워크 연결 오류")
                .setMessage("네트워크 연결 상태를 확인해주세요.")
                .setPositiveButton("확인") { _, _ ->
                    finish()
                }
                .setCancelable(false)
                .create()
            dialog.setOnDismissListener { if (errorDialog === dialog) errorDialog = null }
            errorDialog = dialog
            dialog.show()
            return
        }

        initializeAuthentication()
    }

    private suspend fun openLoginFromSplash() {
        awaitSplashExit()
        val destination = WidgetNavigation.forward(intent, Intent(this, LoginActivity::class.java))
        val transition = android.app.ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, 0)
        startActivity(destination, transition.toBundle())
        finish()
    }

    @Suppress("DEPRECATION")
    private fun finishSplashForHome() {
        overridePendingTransition(0, 0)
        finish()
    }

    private suspend fun initializeAuthentication() {
        if (LoginFunnelStatus.blocksHome(appPreferences.getString(LoginFunnelStatus.KEY, null))) {
            openLoginFromSplash()
            return
        }
        val credential = runCatching { appDependencies.credentialStore.load() }.getOrNull()
        currentCoroutineContext().ensureActive()
        if (credential == null) {
            openLoginFromSplash()
            return
        }
        val leaseResult = appDependencies.sessionLeaseManager.maintain()
        currentCoroutineContext().ensureActive()
        when (leaseResult) {
            is SessionLeaseResult.Active -> {
                appDependencies.sessionKeepAlive.onSessionAvailable(leaseResult.nextCheckAfterMillis)
                isHomeStarted = true
                awaitSplashExit()
                startActivity(WidgetNavigation.homeIntent(this, intent, reuseHome = true))
                finishSplashForHome()
                return
            }
            SessionLeaseResult.Expired, SessionLeaseResult.Missing -> Unit
            is SessionLeaseResult.Retry -> {
                awaitSplashExit()
                showAuthenticationFailure(AuthFailure.Network) {
                    runStartup { initializeAuthentication() }
                }
                return
            }
        }

        currentCoroutineContext().ensureActive()
        authenticate(credential)
    }

    private suspend fun authenticate(credential: StoredCredential) {
        startLoginTimer()
        val driver = appDependencies.httpAuthDriver()
        val result = appDependencies.loginUseCase(driver).resume(credential)
        currentCoroutineContext().ensureActive()
        cancelLoginTimers()
        awaitSplashExit()
        when (result) {
            is LoginResult.Authenticated -> {
                if (isHomeStarted) return
                isLoginActivityStarted = true
                isHomeStarted = true
                appDependencies.sessionKeepAlive.onSessionAvailable()
                startActivityWithLock(WidgetNavigation.homeIntent(this, intent, reuseHome = false))
                finishSplashForHome()
            }
            is LoginResult.UserActionRequired -> showAuthenticationFailure(result.failure) { runStartup { authenticate(credential) } }
            is LoginResult.Failed -> showAuthenticationFailure(result.failure, result.diagnosticSummary) { runStartup { authenticate(credential) } }
        }
    }

    private fun startLoginTimer() {
        cancelLoginTimers()
        loadingMessage = "로그인 중"
        val hintRunnable = Runnable {
            if (!isLoginActivityStarted && !isHomeStarted && !isFinishing && !isDestroyed) {
                loadingMessage = "조금만 더 기다려주세요"
            }
        }
        loadingHintRunnable = hintRunnable
        handler.postDelayed(hintRunnable, 7000)
    }

    private fun cancelLoginTimers() {
        loadingHintRunnable?.let { handler.removeCallbacks(it) }
        loadingHintRunnable = null
    }

    private fun showAuthenticationFailure(failure: AuthFailure, responseSummary: String? = null, retry: () -> Unit) {
        if (isFinishing || isDestroyed || errorDialog != null) return
        val notice = LoginFailureNotices.notice(failure, returning = true, responseSummary)
        val dialog = createLoginFailureDialog(
            notice,
            close = { runStartup { openLoginFromSplash() } },
            retry = retry.takeIf { notice.diagnosticSummary != null },
        )
        errorDialog = dialog
        dialog.setOnDismissListener { if (errorDialog === dialog) errorDialog = null }
        dialog.show()
    }

    private fun isNetworkConnected(): Boolean {
        val connectivityManager =
            getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivityManager.activeNetwork ?: return false
        val activeNetwork = connectivityManager.getNetworkCapabilities(network) ?: return false
        return activeNetwork.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            activeNetwork.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    override fun onDestroy() {
        cancelLoginTimers()
        errorDialog?.dismiss()
        errorDialog = null
        super.onDestroy()
    }
}
