package com.icecream.kwklasplus.core.notification

import com.icecream.kwklasplus.core.network.KlasApiCore
import com.icecream.kwklasplus.core.network.KlasUserAgent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.*

class NoticeSyncTest {
    private val categories = (1..11).map {
        NoticeCategory("유형$it", "notice-kw-$it", "notice-kw-$it-updated", false)
    }
    private val catalog = NoticeCatalog(listOf(NoticeBoard("kw", "전체", "main", categories = categories)))
    private val initial = NoticeCache(NoticePreferences(enabled = true, initialized = true, updates = true), catalog)
    private val http = HttpClient(MockEngine { error("unexpected network request") })
    private val klas = KlasApiCore(http, { null }, { KlasUserAgent.fromPlatform("test") })
    private val platform = DeferredTopics(initial)
    private fun create() = NoticeController(platform, klas, CoroutineScope(Dispatchers.Unconfined))
    private val controller = create()

    @AfterTest fun close() { http.close() }

    @Test fun overlappingResumesShareCatalogRecoveryAndAllowRetryAfterFailure() = runBlocking {
        val missing = DeferredTopics(initial.copy(catalog = null))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        val client = HttpClient(MockEngine {
            requests++
            if (requests == 1) {
                started.complete(Unit)
                release.await()
                respond("invalid")
            } else {
                respond(Json.encodeToString(NoticeCatalog.serializer(), catalog))
            }
        })
        try {
            val controller = NoticeController(missing, klas, this) { NoticeApi(client) }
            suspend fun awaitRequests() {
                val pending = coroutineContext.job.children.toList()
                withTimeout(5_000) { pending.joinAll() }
            }
            controller.resumeSync()
            withTimeout(5_000) { started.await() }
            assertFalse(controller.busy)
            repeat(3) { controller.resumeSync() }
            release.complete(Unit)
            awaitRequests()
            assertEquals(1, requests)
            assertNotNull(controller.error)
            assertNull(missing.saved.catalog)
            repeat(3) { controller.resumeSync() }
            awaitRequests()
            assertEquals(2, requests)
            assertEquals(catalog, missing.saved.catalog)
            controller.resumeSync()
            controller.refresh()
            awaitRequests()
            assertEquals(3, requests)
        } finally {
            release.complete(Unit)
            client.close()
        }
    }

    @Test fun keywordRenewalWaitsThirtyDaysAndOnlyAdvancesAfterSuccess() = runBlocking {
        val word = NoticeKeyword("장학", "notice-q-test")
        val prefs = initial.prefs.copy(keywords = listOf(word), renewed = 100L)
        val due = 100L + 30L * 86400
        assertSame(prefs, prefs.renewKeywords(due - 1) { error("too early") })
        assertFailsWith<IllegalStateException> { prefs.renewKeywords(due) { error("offline") } }
        assertEquals(100L, prefs.renewed)
        val next = prefs.renewKeywords(due) { word }
        assertEquals(due, next.renewed)
        assertEquals(prefs.topics(catalog), next.topics(catalog))
        assertSame(next, next.renewKeywords(due + 86400) { error("too early") })
    }

    @Test fun retryAfterFailurePreservesChoiceAndOnlyRetriesTopics() {
        controller.toggle(categories.first().topic)
        val failed = categories.first().topic
        platform.complete(failed)
        assertTrue(failed in controller.prefs.selected)
        assertNotNull(controller.error)
        controller.retryFailure()
        assertEquals(setOf(failed), platform.inFlight.keys)
        platform.complete()
        assertNull(controller.error)
    }

    @Test fun allCategoriesUseSixRoundsAndKeepControlsInteractive() {
        controller.selectAllCategories(true)
        assertFalse(controller.busy)
        assertTrue(controller.syncing)
        assertEquals(4, platform.inFlight.size)
        assertEquals(6, platform.drain())
        assertEquals(22, platform.saved.applied.size)
        assertEquals(13, platform.writes)
        assertFalse(controller.syncing)
        assertTrue(platform.saved.pending.isEmpty())
    }

    @Test fun reversingDuringFirstBatchSkipsUnsentSubscriptions() {
        controller.selectAllCategories(true)
        val started = platform.inFlight.keys.toSet()
        controller.selectAllCategories(false)
        assertTrue(controller.prefs.selected.isEmpty())
        platform.complete()
        assertEquals(started, platform.inFlight.keys)
        assertTrue(platform.inFlight.values.none { it.subscribe })
        assertEquals(1, platform.drain())
        assertTrue(platform.saved.applied.isEmpty())
    }

    @Test fun retryOnlyFailedAndRemainingTopics() {
        controller.selectAllCategories(true)
        val first = platform.inFlight.keys.toSet()
        val failed = first.first()
        platform.complete(failed)
        assertNotNull(controller.error)
        assertEquals(setOf(failed), platform.saved.pending)
        assertEquals(first - failed, platform.saved.applied)
        val restarted = create()
        restarted.retry()
        assertTrue(failed in platform.inFlight)
        assertTrue((first - failed).intersect(platform.inFlight.keys).isEmpty())
        platform.drain()
        assertEquals(22, platform.saved.applied.size)
    }

    @Test fun repeatedTokenAfterRestartSkipsReplayAndNewTokenInvalidatesInFlightResults() {
        controller.tokenAvailable("first")
        controller.selectAllCategories(true)
        val first = platform.inFlight.keys.toSet()
        controller.tokenAvailable("second")
        platform.complete()
        assertEquals(first, platform.inFlight.keys)
        platform.drain()
        val restarted = create()
        restarted.tokenAvailable("second")
        assertTrue(platform.inFlight.isEmpty())
        restarted.tokenAvailable("third")
        assertEquals(6, platform.drain())
    }

    private class DeferredTopics(initial: NoticeCache) : NoticePlatform {
        data class Request(val subscribe: Boolean, val done: (Boolean) -> Unit)
        val inFlight = linkedMapOf<String, Request>()
        var saved = initial
        var writes = 0
        override fun nowSeconds() = 0L
        override fun readNotices() = Json.encodeToString(NoticeCache.serializer(), saved)
        override fun saveNotices(json: String) {
            writes++
            saved = Json.decodeFromString<NoticeCache>(json)
        }
        override fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit) {
            check(topic in saved.pending && topic !in inFlight)
            inFlight[topic] = Request(subscribe, done)
        }
        fun complete(failed: String? = null) {
            val batch = inFlight.toMap()
            inFlight.clear()
            batch.entries.reversed().forEach { (topic, request) -> request.done(topic != failed) }
        }
        fun drain(): Int {
            var rounds = 0
            while (inFlight.isNotEmpty()) {
                check(++rounds <= 22 && inFlight.size <= 4)
                complete()
            }
            return rounds
        }
    }
}
