package com.icecream.kwklasplus

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.manager.AppLockManager
import com.icecream.kwklasplus.notification.NoticeSettingsActivity
import com.icecream.kwklasplus.widget.AcademicWidgetKind
import com.icecream.kwklasplus.widget.AcademicWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockRestorationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext

    private fun withLockEnabled(test: () -> Unit) {
        val prefs = app.appDependencies.appLockPreferences
        val previous = listOf("a_l_e", "b_m_e").associateWith { key ->
            if (prefs.contains(key)) prefs.getBoolean(key, false) else null
        }
        val unlocked = AppLockManager.isUnlocked
        try {
            prefs.edit().putBoolean("a_l_e", true).putBoolean("b_m_e", false).commit()
            test()
        } finally {
            val editor = prefs.edit()
            for ((key, value) in previous) {
                if (value == null) editor.remove(key) else editor.putBoolean(key, value)
            }
            editor.commit()
            AppLockManager.isUnlocked = unlocked
        }
    }

    @Test fun rejectedSetupIntentCannotReplaceUnlockOnRecreation() = withLockEnabled {
        fun intent(mode: String) = Intent(app, LockActivity::class.java).putExtra("MODE", mode)
        AppLockManager.isUnlocked = false
        ActivityScenario.launch<LockActivity>(intent("UNLOCK")).use { scenario ->
            scenario.onActivity {
                instrumentation.callActivityOnNewIntent(it, intent("SET"))
                assertEquals("UNLOCK", it.intent.getStringExtra("MODE"))
            }
            scenario.recreate()
            scenario.onActivity {
                assertFalse(it.isFinishing)
                assertFalse(AppLockManager.isUnlocked)
            }
        }
    }

    private fun preparePlayer(player: VideoPlayerActivity) {
        player.KLASWebView.webViewClient = android.webkit.WebViewClient()
        player.KLASWebView.stopLoading()
        player.listWebView.stopLoading()
        player.withSinglePlayback {}
        player.videoPlayerLayout.visibility = View.VISIBLE
        player.listLayout.visibility = View.GONE
        player.isPlayerVisible = true
        player.isPlaying = true
        player.updatePipActions()
    }

    @Test fun homeDuringPlaybackLocksWidgetWithoutStoppingPip() {
        org.junit.Assume.assumeTrue(app.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
        ActivityScenario.launch(VideoPlayerActivity::class.java).use { scenario ->
            withLockEnabled {
                AppLockManager.isUnlocked = true
                lateinit var player: VideoPlayerActivity
                scenario.onActivity {
                    player = it
                    preparePlayer(it)
                }
                val monitor = instrumentation.addMonitor(LockActivity::class.java.name, null, false)
                try {
                    instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    val deadline = SystemClock.uptimeMillis() + 5000
                    while ((!player.isInPictureInPictureMode || AppLockManager.isUnlocked) &&
                        SystemClock.uptimeMillis() < deadline) SystemClock.sleep(50)
                    assertTrue(player.isInPictureInPictureMode)
                    assertFalse(AppLockManager.isUnlocked)
                    AcademicWidgets.openApp(app, 99124, AcademicWidgetKind.TIMETABLE).send()
                    val lock = instrumentation.waitForMonitorWithTimeout(monitor, 10000) as LockActivity
                    instrumentation.runOnMainSync {
                        assertEquals("UNLOCK", lock.intent.getStringExtra("MODE"))
                        assertTrue(player.isInPictureInPictureMode && player.ownsPlayback())
                        assertFalse(AppLockManager.isUnlocked)
                        lock.finish()
                    }
                    instrumentation.waitForIdleSync()
                    AppLockManager.isUnlocked = true
                    val settings = Intent(app, NoticeSettingsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                    ActivityScenario.launch<NoticeSettingsActivity>(settings).use {
                        assertTrue(AppLockManager.isUnlocked)
                        instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                        val timeout = SystemClock.uptimeMillis() + 5000
                        while (AppLockManager.isUnlocked && SystemClock.uptimeMillis() < timeout) SystemClock.sleep(50)
                        assertFalse(AppLockManager.isUnlocked)
                        assertTrue(player.isInPictureInPictureMode)
                    }
                } finally {
                    instrumentation.removeMonitor(monitor)
                }
            }
        }
    }

    @Test fun expandedPlayerResumesWithoutUnlockButKlasRequiresIt() {
        ActivityScenario.launch(VideoPlayerActivity::class.java).use { scenario ->
            withLockEnabled {
                AppLockManager.isUnlocked = true
                val locks = instrumentation.addMonitor(LockActivity::class.java.name, null, false)
                try {
                    scenario.onActivity {
                        preparePlayer(it)
                        it.onPictureInPictureModeChanged(true, it.resources.configuration)
                    }
                    scenario.moveToState(Lifecycle.State.STARTED)
                    scenario.onActivity {
                        it.onPictureInPictureModeChanged(false, it.resources.configuration)
                    }
                    scenario.moveToState(Lifecycle.State.RESUMED)
                    scenario.onActivity {
                        assertEquals(0, locks.hits)
                        assertFalse(AppLockManager.isUnlocked)
                        assertTrue(it.isContinuingPipPlayback)
                        VideoBridgeDelegate(it).openInKLAS()
                    }
                    val lock = instrumentation.waitForMonitorWithTimeout(locks, 10000) as LockActivity
                    instrumentation.runOnMainSync {
                        assertEquals("UNLOCK", lock.intent.getStringExtra("MODE"))
                        AppLockManager.isUnlocked = true
                        lock.finish()
                    }
                } finally {
                    instrumentation.removeMonitor(locks)
                }
            }
        }
    }

    @Test fun pipExpansionExemptsOnlyCurrentPlayerAndBackRequiresUnlock() {
        ActivityScenario.launch(NoticeSettingsActivity::class.java).use { parent ->
            val video = instrumentation.addMonitor(VideoPlayerActivity::class.java.name, null, false)
            val locks = instrumentation.addMonitor(LockActivity::class.java.name, null, false)
            try {
                parent.onActivity { it.startActivity(Intent(it, VideoPlayerActivity::class.java)) }
                val player = instrumentation.waitForMonitorWithTimeout(video, 10000) as VideoPlayerActivity
                withLockEnabled {
                    AppLockManager.isUnlocked = true
                    instrumentation.runOnMainSync {
                        preparePlayer(player)
                        player.onPictureInPictureModeChanged(true, player.resources.configuration)
                        player.onPictureInPictureModeChanged(false, player.resources.configuration)
                        assertTrue(player.isContinuingPipPlayback)
                        assertFalse(AppLockManager.isUnlocked)
                        player.onBackPressedDispatcher.onBackPressed()
                    }
                    val lock = instrumentation.waitForMonitorWithTimeout(locks, 10000) as LockActivity
                    instrumentation.runOnMainSync {
                        assertTrue(player.isFinishing || player.isDestroyed)
                        assertEquals("UNLOCK", lock.intent.getStringExtra("MODE"))
                        assertFalse(AppLockManager.isUnlocked)
                        AppLockManager.isUnlocked = true
                        lock.finish()
                    }
                    instrumentation.waitForIdleSync()
                    assertEquals(1, locks.hits)
                }
            } finally {
                instrumentation.removeMonitor(locks)
                instrumentation.removeMonitor(video)
            }
        }
    }
}
