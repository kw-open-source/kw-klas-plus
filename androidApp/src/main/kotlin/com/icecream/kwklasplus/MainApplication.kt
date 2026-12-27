package com.icecream.kwklasplus

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.icecream.kwklasplus.manager.AppLifecycleObserver
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus

class MainApplication : Application() {
    internal val access = LaunchAccess()
    val notices by lazy { com.icecream.kwklasplus.notification.NoticeMessaging(this) }
    val dependencies by lazy { AndroidAppDependencies(this) }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(access)
        notices.install()
        val demo = getSharedPreferences("klasplus_demo", MODE_PRIVATE)
        if (demo.getBoolean("demo_session_active", false)) {
            com.icecream.kwklasplus.core.demo.DemoSession.restore()
        }
        com.icecream.kwklasplus.telemetry.SentryTelemetry.start(this)
        LoginFunnelStatus.migrateLegacyInstall(accountPreferences)
        dependencies.academicWidgets.start()
        
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            AppLifecycleObserver(this, dependencies.sessionKeepAlive),
        )
    }
}
