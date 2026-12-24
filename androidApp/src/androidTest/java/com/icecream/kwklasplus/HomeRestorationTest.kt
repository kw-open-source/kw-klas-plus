package com.icecream.kwklasplus

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.widget.WidgetNavigation
import org.junit.Assert.*
import org.junit.Test

class HomeRestorationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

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
