package com.icecream.kwklasplus

import org.junit.Assert.*
import org.junit.Test

class HomeEntryReadinessTest {
    @Test
    fun waitsForDocumentAndBridgeInEitherOrder() {
        for (bridgeFirst in listOf(false, true)) {
            val entry = HomeEntryReadiness()
            val generation = entry.beginNavigation()
            if (bridgeFirst) entry.bridgeReady() else entry.documentFinished()
            assertNull(entry.requestVisualState())
            if (bridgeFirst) entry.documentFinished() else entry.bridgeReady()
            assertEquals(generation, entry.requestVisualState())
            assertNull(entry.requestVisualState())
            assertTrue(entry.visualStateReady(generation))
            assertFalse(entry.visualStateReady(generation))
            assertFalse(entry.fail(generation))
        }
    }

    @Test
    fun timeoutAndNavigationRejectStaleVisualCallbacks() {
        val entry = HomeEntryReadiness()
        val first = entry.beginNavigation()
        entry.documentFinished()
        entry.bridgeReady()
        assertEquals(first, entry.requestVisualState())
        assertTrue(entry.fail(first))
        assertFalse(entry.visualStateReady(first))
        val second = entry.beginNavigation()
        assertFalse(entry.fail(first))
        assertFalse(entry.visualStateReady(first))
        entry.documentFinished()
        entry.bridgeReady()
        assertEquals(second, entry.requestVisualState())
        assertTrue(entry.visualStateReady(second))
    }
}
