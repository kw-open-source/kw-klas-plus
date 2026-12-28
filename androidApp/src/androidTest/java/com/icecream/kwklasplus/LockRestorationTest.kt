package com.icecream.kwklasplus

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.manager.AppLockManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LockRestorationTest {
    @Test fun rejectedSetupIntentCannotReplaceUnlockOnRecreation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext
        val prefs = app.appDependencies.appLockPreferences
        val previous = listOf("a_l_e", "b_m_e").associateWith { key ->
            if (prefs.contains(key)) prefs.getBoolean(key, false) else null
        }
        val unlocked = AppLockManager.isUnlocked
        fun intent(mode: String) = Intent(app, LockActivity::class.java).putExtra("MODE", mode)
        try {
            prefs.edit().putBoolean("a_l_e", true).putBoolean("b_m_e", false).commit()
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
        } finally {
            val editor = prefs.edit()
            for ((key, value) in previous) {
                if (value == null) editor.remove(key) else editor.putBoolean(key, value)
            }
            editor.commit()
            AppLockManager.isUnlocked = unlocked
        }
    }
}
