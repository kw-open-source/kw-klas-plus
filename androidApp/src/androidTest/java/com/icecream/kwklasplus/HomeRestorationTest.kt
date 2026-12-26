package com.icecream.kwklasplus

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import com.icecream.kwklasplus.widget.WidgetNavigation
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class HomeRestorationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun repeatedWidgetAndReminderEntriesResumeTheSameHome() {
        val prefs = instrumentation.targetContext.demoPreferences
        val previous = prefs.getString(LoginFunnelStatus.KEY, null)
        assertTrue(DemoSession.begin("0000000000", "KlasplusDemo!123"))
        try {
            prefs.edit().putString(LoginFunnelStatus.KEY, LoginFunnelStatus.COMPLETE).apply()
            val launch = Intent(instrumentation.targetContext, HomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val home = instrumentation.startActivitySync(launch) as HomeActivity
            val resumed = LinkedBlockingQueue<HomeActivity>()
            val callback = ActivityLifecycleCallback { activity, stage ->
                if (activity is HomeActivity && stage == Stage.RESUMED) resumed.add(activity)
            }
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            monitor.addLifecycleCallback(callback)
            try {
                for (uri in listOf("klasplus://widget/calendar", "kwklasplus-internal://notification/123")) {
                    instrumentation.runOnMainSync {
                        home.startActivity(Intent(home, MainActivity::class.java).setData(Uri.parse(uri)))
                    }
                    assertSame(home, resumed.poll(30, TimeUnit.SECONDS))
                    instrumentation.waitForIdleSync()
                }
            } finally {
                monitor.removeLifecycleCallback(callback)
                instrumentation.runOnMainSync { home.finish() }
                instrumentation.waitForIdleSync()
            }
        } finally {
            prefs.edit().putString(LoginFunnelStatus.KEY, previous).apply()
            DemoSession.end()
        }
    }

    @Test fun widgetAndReminderReuseHomeOnlyForAnExistingSession() {
        val context = instrumentation.targetContext
        val calendar = Uri.parse("klasplus://widget/calendar")
        val reminder = Uri.parse("kwklasplus-internal://notification/123")
        for (uri in listOf(calendar, reminder)) {
            val source = Intent().setData(uri)
            val home = WidgetNavigation.homeIntent(context, source, reuseHome = true)
            assertEquals(HomeActivity::class.java.name, home.component?.className)
            assertTrue(home.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            assertTrue(home.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP != 0)
            assertEquals(if (uri == calendar) calendar else null, home.data)
            val fresh = WidgetNavigation.homeIntent(context, source, reuseHome = false)
            assertTrue(fresh.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0)
            assertEquals(0, fresh.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP)
            assertEquals(home.data, fresh.data)
        }
    }

    @Test fun homeTimeoutWaitsForVisibleActivity() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val fired = java.util.concurrent.CountDownLatch(1)
        instrumentation.runOnMainSync {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            owner.lifecycle.startHomeTimeout(100) { fired.countDown() }
            owner.lifecycle.currentState = Lifecycle.State.CREATED
        }
        try {
            assertFalse(fired.await(250, java.util.concurrent.TimeUnit.MILLISECONDS))
            instrumentation.runOnMainSync { owner.lifecycle.currentState = Lifecycle.State.STARTED }
            assertTrue(fired.await(2, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            instrumentation.runOnMainSync { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
        }
    }

    @Test fun librarySettingsAreRestoredOnlyWhilePending() {
        val state = Bundle()
        val action = HomeActivity.ACTION_OPEN_LIBRARY_SETTINGS
        WidgetNavigation.savePending(Intent(action), state)
        val restored = Intent()
        WidgetNavigation.restorePending(restored, state)
        assertEquals(action, restored.action)
        restored.action = null
        WidgetNavigation.savePending(restored, state)
        val replay = Intent(action)
        WidgetNavigation.restorePending(replay, state)
        assertNull(replay.action)
    }

    @Test fun restorationKeepsOnlyUnconsumedWidgetRequest() {
        val uri = Uri.parse("klasplus://widget/calendar")
        val original = Intent().setData(uri)
        val restored = Intent().setData(uri)
        val state = Bundle()
        WidgetNavigation.savePending(original, state)
        original.data = null
        WidgetNavigation.restorePending(original, state)
        assertEquals(uri, original.data)
        original.data = null
        WidgetNavigation.savePending(original, state)
        WidgetNavigation.restorePending(restored, state)
        assertNull(restored.data)
        val next = Intent().setData(uri)
        WidgetNavigation.restorePending(next, null)
        assertEquals(uri, next.data)
    }
}
