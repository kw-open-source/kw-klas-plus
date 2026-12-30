package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.IosSharedDependencies
import com.icecream.kwklasplus.core.auth.LoginTokenEncryptor
import com.icecream.kwklasplus.core.legacy.LegacyPreferenceKeys
import com.icecream.kwklasplus.core.network.KlasUserAgent
import com.icecream.kwklasplus.core.platform.SecureKey
import com.icecream.kwklasplus.core.session.SessionResult
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitHour
import platform.Foundation.NSCalendarUnitMinute
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitSecond
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSLock
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.Foundation.timeIntervalSince1970

fun interface AcademicWidgetTimelineReloader {
    fun reload()
}

class IosAcademicWidgets(
    private val preferences: (String) -> String?,
    private val store: IosAcademicWidgetDisplayStore,
    private val calendarSync: CalendarSyncUseCase?,
    private val credential: suspend () -> com.icecream.kwklasplus.core.auth.StoredCredential?,
    private val session: suspend () -> com.icecream.kwklasplus.core.security.SecretValue?,
    private val reloader: AcademicWidgetTimelineReloader?,
    private val flags: IosAcademicWidgetSharedFlags? = null,
    private val syncMonthsCount: Int = 6,
) {
    private val syncMutex = Mutex()
    private val stateLock = NSLock()

    private inline fun <T> withStateLock(block: () -> T): T {
        stateLock.lock()
        return try {
            block()
        } finally {
            stateLock.unlock()
        }
    }

    fun snapshot(): AcademicWidgetSnapshot? = withStateLock { snapshotLocked() }

    private fun snapshotLocked(): AcademicWidgetSnapshot? {
        val owner = owner()
        val term = identityTerm()
        val display = store.read() ?: return null
        if (owner.isBlank() || display.owner != owner || display.term != term) return null
        return snapshotFrom(display)
    }

    fun recordTimetable(term: String, entries: List<TimetableEntry>) {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) return
        val reloaded = withStateLock {
            var changed = refreshIdentityLocked()
            val owner = owner()
            if (owner.isBlank() || identityTerm() != term) return@withStateLock changed
            val previous = snapshotLocked() ?: AcademicWidgetSnapshot(owner, term)
            val sorted = entries.distinct().sortedWith(
                compareBy({ it.day }, { AcademicWidgetPolicy.minutes(it.startTime) }, { it.subj }),
            )
            store.write(AcademicWidgetDisplayFactory.from(previous.copy(timetable = sorted, timetableFetchedAt = currentMillis())))
            changed = true
            changed
        }
        if (reloaded) reloader?.reload()
    }

    fun recordDeadlines(term: String, deadlines: List<AcademicWidgetDeadline>) {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) return
        val reloaded = withStateLock {
            var changed = refreshIdentityLocked()
            val owner = owner()
            if (owner.isBlank() || identityTerm() != term) return@withStateLock changed
            val previous = snapshotLocked() ?: AcademicWidgetSnapshot(owner, term)
            store.write(AcademicWidgetDisplayFactory.from(AcademicWidgetSnapshotPolicy.applyDeadlines(previous, deadlines, currentMillis())))
            changed = true
            changed
        }
        if (reloaded) reloader?.reload()
    }

    suspend fun syncCalendar(userAgent: String): Boolean = syncMutex.withLock {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) return@withLock false
        refreshIdentity()
        val owner = owner()
        val term = identityTerm()
        val startedRevision = flags?.revision()
        val sync = calendarSync ?: return false
        if (owner.isBlank()) return false
        val monthRanges = monthlySyncRanges(monthsCount = syncMonthsCount)
        val month = monthRanges.first().first.take(7)
        val result = try {
            val checkpoint = sync.checkpoint()
            sync.syncMonths(
                credential(),
                session(),
                KlasUserAgent.fromPlatform(userAgent),
                monthRanges,
                checkpoint,
            )
        } catch (cause: kotlinx.coroutines.CancellationException) {
            throw cause
        } catch (_: Exception) {
            if (!sameIdentity(owner, term, startedRevision, allowOwnSessionBump = true)) return false
            persistCalendar(owner, term, CalendarSyncResult.Retry, month)
            return true
        }
        if (!sameIdentity(
                owner,
                term,
                startedRevision,
                allowOwnSessionBump = result is CalendarSyncResult.Success || result is CalendarSyncResult.Retry,
            )
        ) {
            return false
        }
        persistCalendar(owner, term, result, month)
        result is CalendarSyncResult.Retry
    }

    fun refreshIdentity() {
        val reloaded = withStateLock { refreshIdentityLocked() }
        if (reloaded) reloader?.reload()
    }

    private fun refreshIdentityLocked(): Boolean {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) {
            if (!com.icecream.kwklasplus.core.demo.DemoSession.hasSession) {
                store.clearDemo()
                return true
            }
            val formatter = NSDateFormatter().apply { dateFormat = "yyyy-MM-dd"; timeZone = NSTimeZone.localTimeZone; locale = NSLocale(localeIdentifier = "en_US_POSIX") }
            store.writeDemo(AcademicWidgetDisplayFactory.from(com.icecream.kwklasplus.core.demo.DemoWidgetFixtures.snapshot(owner(), currentMillis(), formatter.stringFromDate(NSDate()))))
            return true
        }
        store.clearDemo()
        flags?.writeIdentity(
            preferences(LegacyPreferenceKeys.KW_ID),
            preferences(LegacyPreferenceKeys.YEAR_HAKGI),
        )
        val owner = owner()
        val term = identityTerm()
        val previous = store.read()?.let(::snapshotFrom)
        val updated = AcademicWidgetSnapshotPolicy.forIdentity(previous, owner, term)
        if (updated == null) {
            if (previous != null) {
                clearLocked()
                return true
            }
        } else if (previous != null && updated != previous) {
            IosDdayWidgetStore().clearAccountBound(owner)
            store.write(AcademicWidgetDisplayFactory.from(updated))
            return true
        }
        return false
    }

    fun clear() {
        withStateLock { clearLocked() }
        reloader?.reload()
    }

    private fun clearLocked() {
        store.clear()
        IosDdayWidgetStore().clearAccountBound("")
        flags?.writeIdentity(null, null)
        flags?.clearCookieSyncNeeded()
    }

    private fun sameIdentity(
        owner: String,
        term: String,
        startedRevision: Long?,
        allowOwnSessionBump: Boolean,
    ): Boolean {
        if (owner() != owner || identityTerm() != term) return false
        val current = flags?.revision() ?: return true
        if (startedRevision == null || current == startedRevision) return true
        return allowOwnSessionBump && current == startedRevision + 1L
    }

    private fun persistCalendar(
        owner: String,
        term: String,
        result: CalendarSyncResult,
        month: String,
    ) {
        withStateLock {
            val current = snapshotLocked() ?: AcademicWidgetSnapshot(owner, term)
            val updated = AcademicWidgetSnapshotPolicy.applyCalendar(current, result, month, currentMillis())
            store.write(AcademicWidgetDisplayFactory.from(updated))
        }
        reloader?.reload()
    }

    private fun snapshotFrom(display: AcademicWidgetDisplay) = AcademicWidgetSnapshot(
        owner = display.owner,
        term = display.term,
        timetable = display.classes?.map {
            TimetableEntry(it.title, it.day, it.startTime, it.endTime, it.info, "")
        },
        timetableFetchedAt = display.timetableFetchedAt,
        month = display.month,
        calendar = display.events?.map {
            CalendarEvent(it.id, it.title, it.start, it.end, it.kind, it.color, "")
        },
        calendarFetchedAt = display.calendarFetchedAt,
        calendarStatus = display.calendarStatus,
        deadlines = display.deadlines,
        deadlinesFetchedAt = display.deadlinesFetchedAt,
        deadlinesStatus = display.deadlinesStatus,
    )

    private fun owner(): String {
        val account = preferences(LegacyPreferenceKeys.KW_ID).orEmpty()
        return if (account.isBlank()) "" else academicOwnerHash(account)
    }

    private fun identityTerm(): String = preferences(LegacyPreferenceKeys.YEAR_HAKGI).orEmpty()

    private fun currentMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    private fun monthlySyncRanges(monthsCount: Int): List<Pair<String, String>> {
        val calendar = NSCalendar.currentCalendar
        calendar.timeZone = NSTimeZone.localTimeZone
        val now = NSDate()
        val units = NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay or
            NSCalendarUnitHour or NSCalendarUnitMinute or NSCalendarUnitSecond
        val comps = calendar.components(units, fromDate = now)
        comps.day = 1
        comps.hour = 0
        comps.minute = 0
        comps.second = 0
        val baseStart = calendar.dateFromComponents(comps) ?: now
        val formatter = NSDateFormatter()
        formatter.locale = NSLocale(localeIdentifier = "en_US_POSIX")
        formatter.timeZone = NSTimeZone.localTimeZone
        formatter.dateFormat = "yyyy-MM-dd"
        val count = monthsCount.coerceAtLeast(1)
        return (0 until count).map { offset ->
            val start = calendar.dateByAddingUnit(NSCalendarUnitMonth, offset.toLong(), baseStart, 0u) ?: baseStart
            val next = calendar.dateByAddingUnit(NSCalendarUnitMonth, 1, start, 0u) ?: start
            val end = calendar.dateByAddingUnit(NSCalendarUnitDay, -1, next, 0u) ?: start
            formatter.stringFromDate(start) to formatter.stringFromDate(end)
        }
    }

    companion object {
        private var demoLifecycleInstalled = false

        fun installDemoLifecycle(reloader: AcademicWidgetTimelineReloader) {
            if (demoLifecycleInstalled) return
            demoLifecycleInstalled = true
            val store = IosAcademicWidgetDisplayStore()
            com.icecream.kwklasplus.core.demo.DemoSession.onEnd {
                store.clearDemo()
                reloader.reload()
            }
        }

        fun create(
            dependencies: IosSharedDependencies,
            tokenEncryptor: LoginTokenEncryptor?,
            reloader: AcademicWidgetTimelineReloader?,
        ): IosAcademicWidgets = IosAcademicWidgets(
            preferences = { dependencies.stringPreference(it) },
            store = IosAcademicWidgetDisplayStore(),
            calendarSync = tokenEncryptor?.let { dependencies.calendarSync(it) },
            credential = { dependencies.credentialStore.load() },
            session = {
                if (dependencies.widgetExtension) {
                    dependencies.secureStore.read(SecureKey.SESSION_TOKEN)
                } else {
                    when (val restored = dependencies.sessionCoordinator.restore()) {
                        is SessionResult.Active -> restored.session.token
                        is SessionResult.Failed -> throw restored.cause
                        SessionResult.Missing, SessionResult.Expired -> null
                    }
                }
            },
            reloader = reloader,
            flags = dependencies.academicWidgetFlags,
        )
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun academicOwnerHash(value: String): String {
    val input = value.encodeToByteArray()
    val digest = UByteArray(CC_SHA256_DIGEST_LENGTH)
    input.usePinned { pinned ->
        digest.usePinned { out ->
            CC_SHA256(pinned.addressOf(0), input.size.convert(), out.addressOf(0))
        }
    }
    return digest.joinToString("") { it.toInt().toString(16).padStart(2, '0') }
}
