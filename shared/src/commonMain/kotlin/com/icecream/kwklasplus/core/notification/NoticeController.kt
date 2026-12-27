package com.icecream.kwklasplus.core.notification

import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.network.KlasApiCore
import com.icecream.kwklasplus.core.network.KlasApiResult
import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

interface NoticePlatform {
    fun readNotices(): String?
    fun saveNotices(json: String)
    fun nowSeconds(): Long
    fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit)
}

@Serializable
internal data class NoticeCache(
    val prefs: NoticePreferences = NoticePreferences(),
    val catalog: NoticeCatalog? = null,
    val applied: Set<String> = emptySet(),
    val pending: Set<String> = emptySet(),
    val tokenFingerprint: String? = null,
) {
    companion object {
        fun restore(raw: String?): NoticeCache {
            if (raw == null) return NoticeCache()
            return runCatching {
                val data = Json.parseToJsonElement(raw).jsonObject
                val saved = Json.decodeFromJsonElement<NoticeCache>(data)
                // 이전 버전은 수정 알림이 켜져 있으면 기본값이라 저장하지 않았다.
                val configured = saved.prefs.initialized || saved.prefs.enabled
                if (configured && data["prefs"]?.jsonObject?.containsKey("updates") == false) {
                    saved.copy(prefs = saved.prefs.copy(updates = true))
                } else saved
            }.getOrElse { NoticeCache() }
        }
    }
}

private class NoticeError(val reason: String) : Exception()

internal class NoticeApi(private val http: HttpClient) {
    private val base = "https://klasplus-notice.yuntae.in/v1"
    private val json = Json { ignoreUnknownKeys = true }

    fun close() = http.close()

    private suspend fun HttpResponse.boundedText(): String {
        val channel = bodyAsChannel()
        val bytes = ByteArray(256 * 1024 + 1)
        var size = 0
        while (size < bytes.size) {
            val read = channel.readAvailable(bytes, size, bytes.size - size)
            if (read < 0) break
            size += read
        }
        check(size < bytes.size)
        return bytes.decodeToString(endIndex = size)
    }

    suspend fun catalog(): NoticeCatalog = http.prepareGet("$base/boards").execute { response ->
        check(response.status.isSuccess())
        json.decodeFromString<NoticeCatalog>(response.boundedText()).checked()
    }

    suspend fun register(word: String): NoticeKeyword = http.preparePost("$base/keywords") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("keyword", word) }.toString())
        }.execute { response ->
        when (response.status.value) {
            400 -> throw NoticeError("키워드는 공백 제외 2~20자로 입력해 주세요.")
            429 -> throw NoticeError("요청이 많아요. 잠시 후 다시 시도해 주세요.")
            503 -> throw NoticeError("지금은 새 키워드를 추가할 수 없어요. 나중에 다시 시도해 주세요.")
        }
        check(response.status.isSuccess())
        json.decodeFromString<NoticeKeyword>(response.boundedText()).also {
            require(it.topicPrefix.matches(Regex("notice-q-[0-9a-f]{32}")))
        }
    }
}

private const val KEYWORD_RENEWAL_SECONDS = 30L * 24 * 60 * 60

private fun NoticePreferences.renewalDue(now: Long) =
    enabled && keywords.isNotEmpty() && (renewed <= 0 || now < renewed || now - renewed >= KEYWORD_RENEWAL_SECONDS)

internal suspend fun NoticePreferences.renewKeywords(
    now: Long,
    register: suspend (String) -> NoticeKeyword,
): NoticePreferences {
    if (!renewalDue(now)) return this
    return copy(keywords = keywords.map { register(it.keyword) }, renewed = now)
}

class NoticeController internal constructor(
    private val platform: NoticePlatform,
    private val klas: KlasApiCore,
    private val scope: CoroutineScope,
    apiFactory: () -> NoticeApi = {
        NoticeApi(HttpClient {
            followRedirects = false
            install(HttpTimeout) { requestTimeoutMillis = 10000 }
        })
    },
) {
    constructor(platform: NoticePlatform, klas: KlasApiCore) :
        this(platform, klas, CoroutineScope(SupervisorJob() + Dispatchers.Main))

    private val apiDelegate = lazy(apiFactory)
    private var catalogRecovery: Job? = null
    private val api by apiDelegate

    fun close() {
        changed = null
        scope.cancel()
        if (apiDelegate.isInitialized()) api.close()
    }

    private val mutex = Mutex()
    private var cache = NoticeCache.restore(platform.readNotices()).let { stored ->
        stored.copy(catalog = runCatching { stored.catalog?.checked() }.getOrNull())
    }
    val prefs get() = cache.prefs
    val categories get() = cache.catalog?.categories.orEmpty()
    val boards get() = cache.catalog?.boards.orEmpty().sortedByDescending { it.boardId in prefs.mine }
    val needsSync get() = prefs.enabled || cache.pending.isNotEmpty() || cache.applied.isNotEmpty()
    var changed: (() -> Unit)? = null
    private var topicFailure = false
    private var tokenGeneration = 0L
    var syncing = false
        private set
    var busy = false
        private set
    var canRetry = false
        private set
    var error: String? = null
        private set

    private fun save(next: NoticeCache) {
        if (DemoSession.active || next == cache) return
        platform.saveNotices(Json.encodeToString(NoticeCache.serializer(), next))
        val notify = next.prefs != cache.prefs || next.catalog != cache.catalog
        cache = next
        if (notify) changed?.invoke()
    }

    private fun update(next: NoticePreferences) = save(cache.copy(prefs = next))

    private fun submit(blocking: Boolean = false, block: suspend () -> Unit) {
        enqueue(blocking, block)
    }

    private fun enqueue(blocking: Boolean, block: suspend () -> Unit): Job? {
        if (DemoSession.active) return null
        return scope.launch {
            mutex.withLock {
                if (DemoSession.active) return@withLock
                topicFailure = false
                busy = blocking
                canRetry = true
                error = null
                if (blocking) changed?.invoke()
                try {
                    block()
                    startSync()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: NoticeError) {
                    canRetry = false
                    error = e.reason
                } catch (_: Exception) {
                    error = "인터넷 연결을 확인하고 다시 시도해 주세요."
                } finally {
                    busy = false
                    changed?.invoke()
                }
            }
        }
    }

    fun resumeSync() {
        if (!needsSync || DemoSession.active || busy) return
        if (prefs.enabled && cache.catalog == null) {
            if (catalogRecovery?.isActive == true) return
            catalogRecovery = enqueue(blocking = false) {
                if (prefs.enabled && cache.catalog == null) refreshCatalog()
            }
        } else if (prefs.renewalDue(platform.nowSeconds())) {
            submit { renewIfDue() }
        } else if (!syncing && (cache.pending.isNotEmpty() || cache.applied != desiredTopics())) {
            retry()
        }
    }

    fun refresh() = submit(blocking = true) { refreshCatalog() }

    private suspend fun refreshCatalog() {
        if (!prefs.enabled && needsSync) startSync()
        val catalog = runCatching { api.catalog() }.getOrElse {
            if (it is CancellationException) throw it
            error = "게시판을 불러오지 못했어요."
            cache.catalog ?: return
        }
        val profile = runCatching {
            val result = klas.request("/std/cps/inqire/AtnlcScreHakjukInfo.do", "{}") as KlasApiResult.Success
            check(result.session == klas.currentSession())
            Json.parseToJsonElement(result.body).jsonObject
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (DemoSession.active) return
        val dept = profile?.get("hakgwa")?.jsonPrimitive?.contentOrNull
        val ids = when {
            dept == null -> prefs.mine
            profile["gubun"]?.jsonPrimitive?.content != "학부" -> emptySet()
            else -> catalog.department(dept)
        }
        save(cache.copy(catalog = catalog, prefs = prefs.withDepartment(catalog, ids)))
        renewIfDue()
    }

    private suspend fun renewIfDue() {
        val renewed = runCatching { prefs.renewKeywords(platform.nowSeconds(), api::register) }.onFailure { if (it is CancellationException) throw it }.getOrNull()
        if (DemoSession.active) return
        if (renewed == null) error = "키워드를 갱신하지 못했어요."
        else if (renewed !== prefs) update(renewed)
    }

    fun enable(value: Boolean) = submit {
        if (value && cache.catalog == null) throw NoticeError("게시판을 불러온 뒤 알림을 켤 수 있어요.")
        update(prefs.copy(enabled = value))
    }
    fun updates(value: Boolean) = submit { update(prefs.copy(updates = value)) }
    fun selectAllCategories(selected: Boolean) = submit {
        val topics = categories.mapTo(mutableSetOf()) { it.topic }
        update(prefs.copy(selected = if (selected) prefs.selected + topics else prefs.selected - topics))
    }

    fun toggle(id: String) = submit {
        update(prefs.copy(selected = if (id in prefs.selected) prefs.selected - id else prefs.selected + id))
    }
    fun scope(id: String) = submit {
        val current = prefs.scopeIds().intersect(boards.map { it.boardId }.toSet())
        val next = if (id in current) current - id else current + id
        if (next.isEmpty()) throw NoticeError("게시판을 하나 이상 선택해 주세요.")
        update(prefs.copy(customScope = next))
    }
    fun resetScope() = submit { update(prefs.copy(customScope = null)) }
    fun add(word: String) = submit(blocking = true) {
        if (prefs.keywords.size >= 10) throw NoticeError("키워드는 10개까지 등록할 수 있어요.")
        if (word.isBlank() || word.length > 100) throw NoticeError("키워드를 확인해 주세요.")
        val item = try {
            api.register(word)
        } catch (error: CancellationException) {
            throw error
        } catch (error: NoticeError) {
            throw error
        } catch (_: Exception) {
            throw NoticeError("인터넷 연결을 확인하고 키워드를 다시 추가해 주세요.")
        }
        if (DemoSession.active) return@submit
        if (prefs.keywords.any { it.topicPrefix == item.topicPrefix }) throw NoticeError("이미 추가한 키워드예요.")
        update(prefs.copy(keywords = prefs.keywords + item,
            renewed = if (prefs.keywords.isEmpty()) platform.nowSeconds() else prefs.renewed))
    }
    fun remove(word: String) = submit { update(prefs.copy(keywords = prefs.keywords.filterNot { it.keyword == word })) }
    fun tokenChanged() = submit { invalidateTopics(null) }

    fun tokenAvailable(fingerprint: String) = submit {
        if (fingerprint != cache.tokenFingerprint) invalidateTopics(fingerprint)
    }

    private fun invalidateTopics(fingerprint: String?) {
        tokenGeneration++
        save(cache.copy(pending = cache.pending + cache.applied, tokenFingerprint = fingerprint))
    }

    fun retry() = submit {}

    fun retryFailure() {
        if (topicFailure) retry() else refresh()
    }

    private fun reportTopicFailure() {
        topicFailure = true
        canRetry = true
        error = "알림 설정을 반영하지 못했어요. 다시 시도해 주세요."
    }

    private fun desiredTopics() = cache.catalog?.let { prefs.topics(it) }.orEmpty()

    private fun startSync() {
        if (syncing || DemoSession.active) return
        if (cache.pending.isEmpty() && cache.applied == desiredTopics()) return
        syncing = true
        scope.launch {
            try {
                sync()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                reportTopicFailure()
            } finally {
                syncing = false
                changed?.invoke()
            }
        }
    }

    private suspend fun sync() {
        while (!DemoSession.active) {
            val desired = desiredTopics()
            val changes = (cache.applied - desired) + cache.pending + (desired - cache.applied)
            if (changes.isEmpty()) return
            val batch = changes.take(MAX_IN_FLIGHT)
            val generation = tokenGeneration
            save(cache.copy(pending = cache.pending + batch))
            val succeeded = coroutineScope {
                batch.map { topic ->
                    async { if (changeTopic(topic, topic in desired)) topic else null }
                }.awaitAll().filterNotNull().toSet()
            }
            // 이전 토큰의 응답으로 새 토큰의 재구독 목록을 지우지 않는다.
            if (generation != tokenGeneration) continue
            save(cache.copy(
                pending = cache.pending - succeeded,
                applied = (cache.applied - succeeded) + succeeded.intersect(desired),
            ))
            if (succeeded.size != batch.size) {
                if (desiredTopics() != desired) continue
                reportTopicFailure()
                return
            }
        }
    }

    private suspend fun changeTopic(topic: String, subscribe: Boolean): Boolean {
        if (!TOPIC.matches(topic)) return false
        return withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val completed = kotlinx.coroutines.flow.MutableStateFlow(false)
                fun complete(result: Boolean) {
                    if (completed.compareAndSet(false, true)) cont.resumeWith(Result.success(result))
                }
                try {
                    platform.changeTopic(topic, subscribe, ::complete)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    complete(false)
                }
            }
        } == true
    }

    private companion object {
        const val MAX_IN_FLIGHT = 4
        val TOPIC = Regex("notice-[a-z0-9-]{1,200}")
    }
}
