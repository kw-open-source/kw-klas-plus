package com.icecream.kwklasplus.manager

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.icecream.kwklasplus.IntentExtras
import com.icecream.kwklasplus.LaunchGateActivity
import com.icecream.kwklasplus.VideoPlayerActivity
import com.icecream.kwklasplus.LibraryQRWidgetActivity
import com.icecream.kwklasplus.LinkViewActivity
import com.icecream.kwklasplus.LoginActivity
import com.icecream.kwklasplus.LockActivity
import com.icecream.kwklasplus.MainActivity
import com.icecream.kwklasplus.core.lock.AppLockPolicy
import com.icecream.kwklasplus.core.lock.AppLockState
import com.icecream.kwklasplus.widget.WidgetEntryActivity

class AppLifecycleObserver(
    private val context: Context,
    private val sessionKeepAlive: AndroidSessionKeepAlive,
) : DefaultLifecycleObserver, Application.ActivityLifecycleCallbacks {

    private val policy = AppLockPolicy()

    init {
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)
        sessionKeepAlive.onForeground()
    }

    private fun requestUnlockIfNeeded(activity: Activity) {
        val state = AppLockState(AppLockManager.isAppLockEnabled(context), AppLockManager.isUnlocked)
        val isUnauthenticatedLink = activity is LinkViewActivity &&
            activity.intent.getStringExtra(IntentExtras.SESSION_ID).isNullOrBlank()
        val isExemptHost = activity is LockActivity ||
            activity is LaunchGateActivity ||
            activity is LibraryQRWidgetActivity ||
            activity is MainActivity ||
            activity is com.icecream.kwklasplus.notification.PublicNoticeActivity ||
            activity is LoginActivity ||
            activity is WidgetEntryActivity ||
            (activity is VideoPlayerActivity && activity.isContinuingPipPlayback) ||
            isUnauthenticatedLink
        if (policy.shouldRequestUnlock(state, isExemptHost)) {
            AppLockManager.requestUnlock(activity)
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        // 잠금 해제 후 다시 홈으로 나가도 PiP 때문에 프로세스가 STARTED에 머물 수 있다.
        if (VideoPlayerActivity.pipTask() != null) AppLockManager.lockAfterBackground(context)
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        VideoPlayerActivity.cancelWaitingNotice()
        sessionKeepAlive.onBackground()
        AppLockManager.lockAfterBackground(context)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityResumed(activity: Activity) {
        VideoPlayerActivity.trackForeground(activity)
        requestUnlockIfNeeded(activity)
    }
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
