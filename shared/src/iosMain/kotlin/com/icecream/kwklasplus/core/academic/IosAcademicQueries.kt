package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.legacy.LegacyPreferenceKeys
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.*

@Serializable
private data class WorkCache(val owner: String, val term: String, val ticket: String, val at: Long, val items: List<PendingWork>)

object IosAcademicQueries {
    internal val store by lazy {
        AcademicQueryStore(
            defaults = NSUserDefaults.standardUserDefaults,
            group = IosAcademicWidgetDisplayStore.APP_GROUP?.let { NSUserDefaults(suiteName = it) },
            displayStore = IosAcademicWidgetDisplayStore(),
            path = (NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
                .firstOrNull() as? String)?.let { "$it/academic_work_v1.json" },
            demo = {
                DemoSession.active ||
                    NSUserDefaults(suiteName = "com.icecream.kwklasplus.demo").boolForKey("demo_session_active")
            },
        )
    }

    fun enabled() = store.enabled()
    fun setEnabled(value: Boolean) = store.setEnabled(value)
    fun answer(question: AcademicQuestion, now: Long) = store.answer(question, now)
    fun indexEvents(now: Long): List<AcademicIndexedEvent> = store.indexEvents(now)
    fun indexSnapshot(now: Long): AcademicIndexSnapshot? = store.indexSnapshot(now)
    fun currentIndexContext(): AcademicIndexContext = store.currentIndexContext()
    fun bumpIndexGeneration(): Long = store.bumpIndexGeneration()
}

private const val ENABLED = "siri_academic_enabled_v1"
private const val TICKET = "siri_work_ticket_v1"
private const val INDEX_GENERATION = "siri_index_generation_v1"

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class AcademicQueryStore(
    private val defaults: NSUserDefaults,
    private val group: NSUserDefaults?,
    private val displayStore: IosAcademicWidgetDisplayStore,
    private val path: String?,
    private val demo: () -> Boolean,
) {
    private val generationLock = NSLock()

    fun enabled(): Boolean = defaults.objectForKey(ENABLED) == null || defaults.boolForKey(ENABLED)

    fun setEnabled(value: Boolean): Boolean {
        if (demo()) return false
        defaults.setBool(value, ENABLED)
        bumpIndexGeneration()
        if (!value) clearWork()
        return enabled()
    }

    fun bumpIndexGeneration(): Long {
        generationLock.lock()
        return try {
            val current = (defaults.objectForKey(INDEX_GENERATION) as? NSNumber)?.longLongValue ?: 0L
            val next = current + 1L
            defaults.setObject(NSNumber(longLong = next), INDEX_GENERATION)
            next
        } finally {
            generationLock.unlock()
        }
    }

    fun currentIndexContext(): AcademicIndexContext {
        val generation = generationLock.let { lock ->
            lock.lock()
            try {
                (defaults.objectForKey(INDEX_GENERATION) as? NSNumber)?.longLongValue ?: 0L
            } finally {
                lock.unlock()
            }
        }
        val flags = group
        val isDemo = demo() || (flags?.boolForKey("academic_widget_demo") == true)
        val account = defaults.stringForKey(LegacyPreferenceKeys.KW_ID)?.takeIf { it.isNotBlank() }
        val term = defaults.stringForKey(LegacyPreferenceKeys.YEAR_HAKGI)?.takeIf { it.isNotBlank() }.orEmpty()
        val owner = if (account == null || isDemo) "" else academicOwnerHash(account)
        return AcademicIndexContext(
            owner = owner,
            term = if (isDemo) "" else term,
            generation = generation,
            enabled = enabled(),
            isDemo = isDemo,
        )
    }

    private fun identity(requireMarker: Boolean = true): Pair<String, String>? {
        if (!enabled() || demo()) return null
        val flags = group ?: return null
        if (flags.boolForKey("academic_widget_demo")) return null
        val account = defaults.stringForKey(LegacyPreferenceKeys.KW_ID)?.takeIf { it.isNotBlank() } ?: return null
        val term = defaults.stringForKey(LegacyPreferenceKeys.YEAR_HAKGI)?.takeIf { it.isNotBlank() } ?: return null
        val shared = IosAcademicWidgetSharedFlags(flags)
        if (shared.accountId() != account || shared.yearHakgi() != term) return null
        val owner = academicOwnerHash(account)
        if (requireMarker && flags.stringForKey(IosAcademicWidgetDisplayStore.OWNER_KEY) != owner) return null
        return owner to term
    }

    internal fun clearWork() {
        bumpIndexGeneration()
        defaults.removeObjectForKey(TICKET)
        path?.let { NSFileManager.defaultManager.removeItemAtPath(it, null) }
    }

    internal fun beginWork(): String? {
        if (identity(requireMarker = false) == null) return null
        clearWork()
        return NSUUID().UUIDString.also { defaults.setObject(it, TICKET) }
    }

    internal fun recordWork(ticket: String?, result: DeadlinesResult, term: String, subjectCount: Int) {
        if (ticket == null || defaults.stringForKey(TICKET) != ticket || result !is DeadlinesResult.Success ||
            subjectCount == 0 || result.subjects.size != subjectCount) return
        val items = result.reminders?.map { PendingWork(it.subjectName, it.kind, it.dueAt) } ?: return
        val owner = identity(requireMarker = false)?.takeIf { it.second == term }?.first ?: return
        val json = Json.encodeToString(WorkCache(owner, term, ticket, result.fetchedAt, items))
        val data = NSString.create(string = json).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        data.writeToFile(path ?: return, options = NSDataWritingAtomic or NSDataWritingFileProtectionComplete, error = null)
    }

    fun answer(question: AcademicQuestion, now: Long): AcademicAnswer? {
        val requireWidget = question != AcademicQuestion.DEADLINES
        val expected = identity(requireMarker = requireWidget) ?: return null
        val answer = if (question == AcademicQuestion.DEADLINES) {
            val json = NSString.stringWithContentsOfFile(path ?: return null, NSUTF8StringEncoding, null) ?: return null
            val cache = runCatching { Json.decodeFromString<WorkCache>(json) }.getOrNull() ?: return null
            if (cache.owner != expected.first || cache.term != expected.second || defaults.stringForKey(TICKET) != cache.ticket) return null
            AcademicQueryPolicy.deadlines(cache.items, cache.at, now)
        } else {
            val display = displayStore.read() ?: return null
            if (display.owner != expected.first || display.term != expected.second) return null
            AcademicQueryPolicy.read(question, display, now)
        }
        return answer?.takeIf { expected == identity(requireMarker = requireWidget) }
    }

    fun indexSnapshot(now: Long): AcademicIndexSnapshot? {
        val ctx = currentIndexContext()
        if (!ctx.enabled || ctx.isDemo || ctx.owner.isBlank() || ctx.term.isBlank()) return null
        val expected = identity(requireMarker = true) ?: return null
        if (expected.first != ctx.owner || expected.second != ctx.term) return null
        val display = displayStore.read() ?: return null
        if (display.owner != expected.first || display.term != expected.second) return null
        val snapshot = AcademicQueryPolicy.indexSnapshot(display, now)
        if (currentIndexContext() != ctx || identity(requireMarker = true) != expected) return null
        return snapshot
    }

    fun indexEvents(now: Long): List<AcademicIndexedEvent> = indexSnapshot(now)?.events ?: emptyList()
}
