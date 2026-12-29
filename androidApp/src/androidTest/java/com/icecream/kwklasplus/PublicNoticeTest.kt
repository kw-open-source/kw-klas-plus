package com.icecream.kwklasplus

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.notification.PublicNoticeActivity
import com.icecream.kwklasplus.platform.navigation.openWebRoute
import org.junit.Assert.*
import org.junit.Test

class PublicNoticeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as MainApplication
    private val url = "https://www.kw.ac.kr/ko/life/notice.jsp"

    private fun push() = Intent(app, com.icecream.kwklasplus.notification.NoticeOpenActivity::class.java).apply {
        putExtra("google.message_id", "fixture")
        putExtra("v", "1")
        putExtra("title", "공지")
        putExtra("noticeId", "123")
        putExtra("boardId", "kw")
        putExtra("category", "academic")
        putExtra("external", "false")
        putExtra("event", "new")
        putExtra("url", url)
    }

    @Test fun readerUsesSavedThemeBeforeHomeAndDetachesWebViewOnClose() {
        val prefs = app.appPreferences
        val previous = prefs.getString(AppPrefs.APP_THEME, null)
        val night = Configuration.UI_MODE_NIGHT_MASK
        val dark = app.resources.configuration.uiMode and night != Configuration.UI_MODE_NIGHT_YES
        fun findReader(view: View): WebView? = when (view) {
            is WebView -> view
            is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findReader(view.getChildAt(it)) }
            else -> null
        }
        try {
            prefs.edit().putString(AppPrefs.APP_THEME, if (dark) "dark" else "light").apply()
            val intent = Intent(app, PublicNoticeActivity::class.java).setData(Uri.parse(url))
            lateinit var reader: WebView
            ActivityScenario.launch<PublicNoticeActivity>(intent).use { scenario ->
                scenario.onActivity {
                    val expected = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
                    assertEquals(expected, it.resources.configuration.uiMode and night)
                    reader = requireNotNull(findReader(it.window.decorView))
                    assertNotNull(reader.parent)
                }
            }
            instrumentation.runOnMainSync { assertNull(reader.parent) }
        } finally {
            prefs.edit().putString(AppPrefs.APP_THEME, previous).apply()
        }
    }

    @Test fun noticeOpensImmediatelyWhenPipIsRejected() {
        ActivityScenario.launch(VideoPlayerActivity::class.java).use { scenario ->
            var opened = 0
            scenario.onActivity { player ->
                player.KLASWebView.webViewClient = android.webkit.WebViewClient()
                player.KLASWebView.stopLoading()
                player.listWebView.stopLoading()
                player.withSinglePlayback {}
                player.isPlayerVisible = true
                player.isPlaying = true
                assertTrue(VideoPlayerActivity.deferNoticeUntilResume(player.taskId) { opened++ })
                VideoPlayerActivity.trackForeground(player)
                var attempts = 0
                player.resumePendingNotice {
                    attempts++
                    false
                }
                assertEquals(1, attempts)
                assertEquals(1, opened)
                player.resumePendingNotice { error("already consumed") }
                assertEquals(1, opened)
            }
        }
    }

    @Test fun stoppedLockClearsEveryPinMode() {
        for (mode in LockActivity.Mode.entries) {
            val intent = Intent(app, LockActivity::class.java).putExtra("MODE", mode.name)
            ActivityScenario.launch<LockActivity>(intent).use { scenario ->
                scenario.onActivity {
                    it.onKeyDown(android.view.KeyEvent.KEYCODE_1, null)
                    assertEquals(1, it.enteredDigits)
                }
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                scenario.onActivity { assertEquals(0, it.enteredDigits) }
            }
        }
    }

    @Test fun blockedCrossSiteRedirectStopsSpinner() {
        val intent = Intent(app, LinkViewActivity::class.java).putExtra("url", "https://example.invalid")
        ActivityScenario.launch<LinkViewActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                val web = activity.webView
                val request = object : android.webkit.WebResourceRequest {
                    override fun getUrl() = Uri.parse("https://other.invalid/path")
                    override fun isForMainFrame() = true
                    override fun isRedirect() = true
                    override fun hasGesture() = false
                    override fun getMethod() = "GET"
                    override fun getRequestHeaders() = mutableMapOf<String, String>()
                }
                web.webViewClient.onPageStarted(web, "https://example.invalid", null)
                assertTrue(activity.isLoading)
                assertTrue(web.webViewClient.shouldOverrideUrlLoading(web, request))
                assertFalse(activity.isLoading)
            }
        }
    }

    @Test fun onlyPrivateReceiverAndLauncherCanOpenNotifications() {
        assertFalse(app.packageManager.getActivityInfo(push().component!!, 0).exported)
        val external = push().setClass(app, MainActivity::class.java)
        assertFalse(external.isNoticeLauncherIntent())
        external.action = Intent.ACTION_MAIN
        assertFalse(external.isNoticeLauncherIntent())
        external.addCategory(Intent.CATEGORY_LAUNCHER)
        assertTrue(external.isNoticeLauncherIntent())
        external.data = Uri.parse("https://example.org")
        assertFalse(external.isNoticeLauncherIntent())
    }

    @Test fun logoutClosesListPlayerAfterHomeTakesFocus() {
        ActivityScenario.launch(VideoPlayerActivity::class.java).use { scenario ->
            scenario.onActivity {
                VideoPlayerActivity.trackForeground(it)
                VideoPlayerActivity.trackForeground(android.app.Activity())
                VideoPlayerActivity.closeForLogout()
                assertTrue(it.isFinishing)
            }
        }
    }

    @Test fun noticeListOpensSamePrivateReaderWithoutSession() {
        val article = "https://ce.kw.ac.kr/board/123"
        ActivityScenario.launch(com.icecream.kwklasplus.notification.NoticeSettingsActivity::class.java).use { scenario ->
            val monitor = instrumentation.addMonitor(PublicNoticeActivity::class.java.name, null, false)
            try {
                scenario.onActivity { it.openWebRoute(article, "fixture", fromNoticeList = true) }
                val reader = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 10000))
                instrumentation.runOnMainSync {
                    assertEquals(article, reader.intent.dataString)
                    assertFalse(reader.intent.hasExtra(IntentExtras.SESSION_ID))
                    reader.finish()
                }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
    }

    @Test fun notificationOpensPrivateReaderWithoutHome() {
        val reader = instrumentation.addMonitor(PublicNoticeActivity::class.java.name, null, false)
        val home = instrumentation.addMonitor(HomeActivity::class.java.name, null, false)
        try {
            app.startActivity(push().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val activity = instrumentation.waitForMonitorWithTimeout(reader, 10000)
            assertNotNull(activity)
            instrumentation.runOnMainSync {
                assertEquals(url, activity.intent.dataString)
                assertFalse(activity.intent.hasExtra(IntentExtras.SESSION_ID))
                assertFalse(activity.packageManager.getActivityInfo(activity.componentName, 0).exported)
                activity.finish()
            }
            instrumentation.waitForIdleSync()
            assertEquals(0, home.hits)
        } finally {
            instrumentation.removeMonitor(reader)
            instrumentation.removeMonitor(home)
        }
    }

    @Test fun playingLectureEntersPipWhenOpeningNotice() {
        org.junit.Assume.assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
        ActivityScenario.launch(VideoPlayerActivity::class.java).use { scenario ->
            lateinit var player: VideoPlayerActivity
            scenario.onActivity { player = it }
            verifyNoticeDuringPlayback(player)
        }
    }

    @Test fun noticeReturnsToExistingTaskAfterPip() {
        org.junit.Assume.assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
        ActivityScenario.launch(com.icecream.kwklasplus.notification.NoticeSettingsActivity::class.java).use { scenario ->
            val monitor = instrumentation.addMonitor(VideoPlayerActivity::class.java.name, null, false)
            try {
                var originalTask = -1
                scenario.onActivity {
                    originalTask = it.taskId
                    it.startActivity(Intent(it, VideoPlayerActivity::class.java))
                }
                val player = instrumentation.waitForMonitorWithTimeout(monitor, 10000) as VideoPlayerActivity
                try {
                    verifyNoticeDuringPlayback(player, originalTask)
                } finally {
                    instrumentation.runOnMainSync { player.finish() }
                }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
    }

    private fun verifyNoticeDuringPlayback(player: VideoPlayerActivity, originalTask: Int? = null) {
        val reader = instrumentation.addMonitor(PublicNoticeActivity::class.java.name, null, false)
        try {
            instrumentation.runOnMainSync {
                player.KLASWebView.webViewClient = android.webkit.WebViewClient()
                player.KLASWebView.stopLoading()
                player.listWebView.stopLoading()
                player.videoPlayerLayout.visibility = android.view.View.VISIBLE
                player.listLayout.visibility = android.view.View.GONE
                player.withSinglePlayback {}
                assertTrue(player.ownsPlayback())
                player.isPlayerVisible = true
                player.isPlaying = true
                player.updatePipActions()
                player.startActivity(push())
            }
            val activity = instrumentation.waitForMonitorWithTimeout(reader, 10000)
            assertNotNull(activity)
            try {
                val end = android.os.SystemClock.uptimeMillis() + 5000
                while (!player.isInPictureInPictureMode && android.os.SystemClock.uptimeMillis() < end) {
                    android.os.SystemClock.sleep(100)
                }
                assertTrue("visible=${player.isPlayerVisible}, playing=${player.isPlaying}, owns=${player.ownsPlayback()}", player.isInPictureInPictureMode)
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    assertTrue(player.isInPictureInPictureMode)
                    assertFalse(player.isFinishing)
                    assertNotEquals(player.taskId, activity.taskId)
                    if (originalTask != null) assertEquals(originalTask, activity.taskId)
                }
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
            }
        } finally {
            instrumentation.removeMonitor(reader)
        }
    }

    @Test fun historyAndInvalidRequestsDoNotOpenNotices() {
        val intent = Intent(app, PublicNoticeActivity::class.java).setData(Uri.parse(url))
        ActivityScenario.launch<PublicNoticeActivity>(intent).use { scenario ->
            scenario.onActivity {
                assertFalse(app.notices.openNotification(it, push().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)))
                assertFalse(app.notices.openNotification(it, push().putExtra("url", "https://kw.ac.kr.example.org/test")))
                assertFalse(app.notices.openNotification(it, push().apply { removeExtra("google.message_id") }))
            }
        }
    }
}
