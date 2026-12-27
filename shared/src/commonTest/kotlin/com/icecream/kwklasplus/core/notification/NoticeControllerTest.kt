package com.icecream.kwklasplus.core.notification

import com.icecream.kwklasplus.core.network.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import kotlin.test.*

class NoticeControllerTest {
    private val category = NoticeCategory("학사", "notice-kw-academic", "notice-kw-academic-updated", true)
    private val catalog = NoticeCatalog(listOf(NoticeBoard("kw", "전체", "main", categories = listOf(category))))
    private val initial = NoticeCache(NoticePreferences().withDepartment(catalog, emptySet()), catalog)

    @Test fun updateAlertsDefaultOffAndPreserveSavedChoices() {
        assertFalse(NoticeCache.restore(null).prefs.updates)
        assertFalse(NoticeCache.restore("{}").prefs.updates)
        assertTrue(NoticeCache.restore("""{"prefs":{"initialized":true,"enabled":true}}""").prefs.updates)
        for (updates in listOf(false, true)) {
            val cache = initial.copy(prefs = initial.prefs.copy(updates = updates))
            val raw = Json.encodeToString(NoticeCache.serializer(), cache)
            assertEquals(updates, NoticeCache.restore(raw).prefs.updates)
        }
    }

    @Test fun interruptedSubscribeIsUndoneEvenIfSuccessWasNeverRecorded() {
        val calls = mutableListOf<Pair<String, Boolean>>()
        var success = false
        val platform = object : NoticePlatform {
            var store = Json.encodeToString(NoticeCache.serializer(), initial)
            override fun readNotices() = store
            override fun saveNotices(json: String) { store = json }
            override fun nowSeconds() = 100L
            override fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit) {
                calls.add(topic to subscribe)
                done(success)
                done(!success)
            }
        }
        val client = HttpClient(MockEngine { error("unexpected request") })
        val klas = KlasApiCore(client, { null }, { KlasUserAgent.fromPlatform("test") })
        fun create() = NoticeController(platform, klas, CoroutineScope(Dispatchers.Unconfined))
        val first = create()
        assertFalse(first.prefs.updates)
        first.enable(true)
        assertNotNull(first.error)
        assertTrue(first.canRetry)
        success = true
        val next = create()
        next.enable(false)
        assertFalse(next.needsSync)
        assertTrue(category.topic to false in calls)
        next.enable(true)
        calls.clear()
        next.resumeSync()
        assertFalse(next.busy)
        assertTrue(calls.isEmpty())
        next.retry()
        assertTrue(calls.isEmpty())
        next.tokenChanged()
        assertEquals(listOf(category.topic to true), calls)
        client.close()
    }

    @Test fun bulkSelectionOnlyChangesSchoolCategoryTopics() {
        val general = NoticeCategory("일반", "notice-kw-general", "notice-kw-general-updated", false)
        val boards = NoticeCatalog(listOf(
            NoticeBoard("kw", "전체", "main", categories = listOf(category, general)),
            NoticeBoard("ce", "학과", "department", "notice-ce"),
        ))
        val preferences = NoticePreferences(enabled = true, updates = true, selected = setOf("ce", category.topic),
            keywords = listOf(NoticeKeyword("장학", "notice-q-test")), customScope = setOf("kw"))
        val cache = NoticeCache(preferences, boards, applied = preferences.topics(boards))
        val calls = mutableListOf<Pair<String, Boolean>>()
        val platform = object : NoticePlatform {
            override fun readNotices() = Json.encodeToString(NoticeCache.serializer(), cache)
            override fun saveNotices(json: String) = Unit
            override fun nowSeconds() = 100L
            override fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit) {
                calls.add(topic to subscribe)
                done(true)
            }
        }
        val client = HttpClient(MockEngine { error("unexpected request") })
        val klas = KlasApiCore(client, { null }, { KlasUserAgent.fromPlatform("test") })
        val controller = NoticeController(platform, klas, CoroutineScope(Dispatchers.Unconfined))
        controller.scope("kw")
        assertNotNull(controller.error)
        assertFalse(controller.canRetry)
        controller.selectAllCategories(true)
        assertEquals(listOf(general.topic to true, general.updatedTopic to true), calls)
        calls.clear()
        controller.selectAllCategories(false)
        assertEquals(preferences.copy(selected = setOf("ce")), controller.prefs)
        assertEquals(setOf(category.topic, category.updatedTopic, general.topic, general.updatedTopic).map { it to false }.toSet(), calls.toSet())
        client.close()
    }

    @Test fun rejectsOversizedCatalogBeforeParsing() = runBlocking {
        val api = NoticeApi(HttpClient(MockEngine {
            respond(" ".repeat(256 * 1024) + Json.encodeToString(NoticeCatalog.serializer(), catalog))
        }))
        try {
            assertFailsWith<IllegalStateException> { api.catalog() }
        } finally {
            api.close()
        }
        Unit
    }

    @Test fun publicApiUsesOnlyKeywordAndNoKlasCredentials() = runBlocking {
        val prefix = "notice-q-" + "a".repeat(32)
        val client = HttpClient(MockEngine { request ->
            assertEquals("klasplus-notice.yuntae.in", request.url.host)
            assertNull(request.headers[HttpHeaders.Cookie])
            assertNull(request.headers[HttpHeaders.Authorization])
            when (request.url.encodedPath) {
                "/v1/boards" -> respond(Json.encodeToString(NoticeCatalog.serializer(), catalog))
                "/v1/keywords" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("""{"keyword":"장학금"}""", request.body.toByteArray().decodeToString())
                    respond("""{"keyword":"장학금","topicPrefix":"$prefix"}""")
                }
                else -> error("unexpected request")
            }
        })
        val api = NoticeApi(client)
        assertEquals(catalog, api.catalog())
        assertEquals(NoticeKeyword("장학금", prefix), api.register("장학금"))
        client.close()
    }
}
