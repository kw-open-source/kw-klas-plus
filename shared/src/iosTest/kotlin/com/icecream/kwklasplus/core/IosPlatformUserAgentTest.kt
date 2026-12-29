package com.icecream.kwklasplus.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IosPlatformUserAgentTest {
    @Test
    fun preservesWebViewAgentAndUsesNumericVersionForInvalidCache() {
        val agent = "Mozilla/5.0 (iPhone) AppleWebKit/605.1.15"
        assertEquals(agent, IosPlatformUserAgent.resolve(agent))
        val fallback = IosPlatformUserAgent.resolve(null)
        assertTrue(Regex("""iOS/[0-9]+[.][0-9]+[.][0-9]+""").matches(fallback))
        for (invalid in listOf(" ", "버전 26.0", "abc\r\n", "abc\u007f")) {
            assertEquals(fallback, IosPlatformUserAgent.resolve(invalid))
        }
    }
}
