package com.icecream.kwklasplus.core.notification

import com.icecream.kwklasplus.core.IosSharedDependencies
import com.icecream.kwklasplus.core.bridge.*
import com.icecream.kwklasplus.core.demo.DemoSession
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSUserDefaults
import kotlin.test.*

class IosReminderRuntimeTest {
    @Test
    fun sameBridgeFollowsDemoTransitionsWithoutSharingConsent() = runBlocking {
        val suite = "test.reminder.${hashCode()}"
        val defaults = requireNotNull(NSUserDefaults(suiteName = suite))
        val host = Host()
        try {
            defaults.setObject("fixture", "kwID")
            defaults.setObject("2026,1", "yearHakgi")
            defaults.setObject("complete", "login_funnel_status")
            IosReminderRuntime.install(host, IosSharedDependencies(defaults)) { _, _ -> null }
            val bridge = IosReminderRuntime.wrap { error("unexpected method") }
            suspend fun open() {
                val method = "openDeadlineNotificationSettings"
                val surface = BridgeSurface.SETTINGS
                bridge.handle(ValidatedBridgeCommand("fixture", surface,
                    requireNotNull(BridgeMethodId.from(surface, method)),
                    requireNotNull(LegacyBridgeCatalog.find(surface, method)), emptyList()))
            }
            repeat(2) {
                DemoSession.restore()
                open()
                assertEquals(it + 1, host.attempts.size)
                assertTrue(host.attempts.last() < 0)
                assertNull(host.ledger)
                DemoSession.end()
            }
            assertNotEquals(host.attempts.first(), host.attempts.last())
            open()
            assertTrue(host.attempts.last() > 0)
        } finally {
            DemoSession.end()
            defaults.removePersistentDomainForName(suite)
        }
    }

    private class Host : IosReminderHost {
        var ledger: String? = null
        val attempts = mutableListOf<Long>()
        override fun isBackground() = false
        override fun readLedger() = IosReminderLedgerRead(ledger, true)
        override fun writeLedger(value: String): Boolean { ledger = value; return true }
        override fun hash(value: String) = value.hashCode().toString()
        override fun permission(kind: String, done: (String) -> Unit) = done("authorized")
        override fun postDetailed(id: String, kind: String, generation: Long, additional: Boolean,
            title: String, body: String, done: (String) -> Unit) = error("unexpected post")
        override fun openDeadlineSettings(attempt: Long) = attempts.add(attempt)
        override fun cancelRefresh() = Unit
        override fun preferencesChanged() = Unit
        override fun cancel(id: String) = Unit
        override fun cancelDemo() = Unit
        override fun postDemo(done: (String) -> Unit) = error("unexpected demo post")
        override fun cancelAll(done: (String) -> Unit) = done("ok")
    }
}
