package com.icecream.kwklasplus.core

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.*
import kotlin.test.*

class LaunchGateTest {
    private val blocked = LaunchNotice(true, "제목", "본문", allowBypass = true, bypassText = "이용")

    @Test
    fun responsesAndFailures(): Unit = runBlocking {
        suspend fun read(body: String, status: Int = 200) = checkLaunchGate {
            HttpClient(MockEngine { respond(body, HttpStatusCode.fromValue(status)) }).use { fetchLaunchNotice(it) }
        }
        val json = """{"is_blocked":true,"title":"제목","message":"본문","bypass_text":"이용","extra":1}"""
        assertNull(read(json)?.buttonText)
        assertEquals(blocked, read(json.replace("1}", """1,"allow_bypass":true}""")))
        assertNull(read(json.replace("true", "false")))
        assertNull(read(json, 503))
        assertNull(read("invalid"))
        assertNull(checkLaunchGate(10) { delay(500); blocked })
        assertFailsWith<CancellationException> { checkLaunchGate { throw CancellationException() } }
    }

    @Test
    fun retryRefreshesPolicyAndCoalescesRequests() = runBlocking {
        var requests = 0
        val cooldown = CompletableDeferred<Unit>()
        val gate = LaunchGate(this, waitForRetry = { cooldown.await() }) {
            when (++requests) {
                1 -> blocked.copy(allowBypass = false)
                2 -> blocked
                else -> null
            }
        }
        var state = GateState(null)
        gate.start { state = it }
        gate.start { fail() }
        yield()
        gate.bypass()
        assertNotNull(state.notice)
        gate.retry()
        gate.retry()
        assertTrue(state.retrying)
        yield()
        assertEquals(2, requests)
        assertEquals("이용", state.notice?.buttonText)
        assertFalse(state.canRetry)
        repeat(200) { gate.retry() }
        yield()
        assertEquals(2, requests)
        cooldown.complete(Unit)
        yield()
        assertTrue(state.canRetry)
        assertEquals(2, requests)
        gate.retry()
        yield()
        assertNull(state.notice)
    }

    @Test
    fun bypassDuringCooldownDoesNotRestoreBlock() = runBlocking {
        var state = GateState(null)
        val gate = LaunchGate(this, waitForRetry = { yield() }) { blocked }
        gate.start { state = it }
        yield()
        gate.retry()
        yield()
        assertFalse(state.canRetry)
        gate.bypass()
        coroutineContext.job.children.toList().joinAll()
        assertNull(state.notice)
    }

    @Test
    fun bypassAndRetryFailureOpenAccess() = runBlocking {
        for (retry in listOf(false, true)) {
            var first = true
            val gate = LaunchGate(this) {
                if (!first) error("offline")
                first = false
                blocked
            }
            var state = GateState(null)
            gate.start { state = it }
            yield()
            assertNotNull(state.notice)
            if (retry) gate.retry() else gate.bypass()
            yield()
            assertNull(state.notice)
        }
    }
}
