package com.icecream.kwklasplus

import org.junit.Assert.*
import org.junit.Test

class DeferredNoticeTest {
    @Test fun resumeAndPipShareTheOriginalDeadline() {
        val notice = DeferredNotice(taskId = 3, requestedAt = 1000) {}
        assertTrue(notice.isFresh(1000))
        assertTrue(notice.isFresh(5999))
        assertFalse(notice.isFresh(6000))
        assertFalse(notice.isFresh(100_000))
    }
}
