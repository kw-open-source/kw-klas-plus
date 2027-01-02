package com.icecream.kwklasplus.widget

import android.content.Context
import android.content.SharedPreferences
import android.webkit.WebSettings
import com.icecream.kwklasplus.*
import com.icecream.kwklasplus.core.academic.*
import com.icecream.kwklasplus.core.network.KlasUserAgent
import com.icecream.kwklasplus.core.platform.SecureKey
import com.icecream.kwklasplus.feature.auth.LoginFunnelStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.time.YearMonth

internal fun canScheduleCalendarJob(initialized: Boolean, status: WidgetSyncStatus?): Boolean =
    initialized && status != WidgetSyncStatus.NEEDS_LOGIN

class AcademicWidgetRuntime(private val context: Context) {
    private val preferences = context.accountPreferences
    private val persistence = AcademicWidgetSnapshotPersistence(AndroidAcademicWidgetSnapshotStore(context))
    val ddayStore = AndroidDdayWidgetStore(context)
    private val syncMutex = Mutex()
    private val immediateScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val initialized = CompletableDeferred<Unit>()
    private val immediateRefreshLock = Any()
    private val immediateRefreshCallbacks = mutableListOf<() -> Unit>()
    private var immediateRefreshActive = false
    private var started = false
    @Volatile
    var calendarLoading: Boolean = false
        private set
    @Volatile private var generation = 0L
    @Volatile private var snapshotCache: AcademicWidgetSnapshot? = null
    private var lastMultiMonthSyncOwner: String = ""
    private var lastMultiMonthSyncMonth: YearMonth? = null
    private var identity = identity()
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == AppPrefs.KW_ID || key == AppPrefs.YEAR_HAKGI) {
            immediateScope.launch {
                initialized.await()
                refreshIdentity()
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        com.icecream.kwklasplus.core.demo.DemoSession.onEnd {
            immediateScope.launch {
                initialized.await()
                refreshIdentity()
                render()
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        WidgetDisplayRefresh.start(context)
        immediateScope.launch {
            val loaded = persistence.read()
            snapshotCache = loaded
            refreshIdentity()
            initialized.complete(Unit)
            AcademicWidgetScheduler.schedule(context)
            render()
        }
    }

    private fun identity(): Pair<String, String> {
        val account = preferences.getString(AppPrefs.KW_ID, "").orEmpty()
        val owner = if (account.isBlank()) "" else MessageDigest.getInstance("SHA-256")
            .digest(account.toByteArray()).joinToString("") { "%02x".format(it) }
        return owner to preferences.getString(AppPrefs.YEAR_HAKGI, "").orEmpty()
    }

    private suspend fun refreshIdentity() {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) return
        val next = identity()
        var changed = next != identity
        if (next != identity) {
            generation++
            identity = next
            lastMultiMonthSyncOwner = ""
            lastMultiMonthSyncMonth = null
        }
        val old = snapshotCache
        val updated = AcademicWidgetSnapshotPolicy.forIdentity(old, next.first, next.second)
        if (updated == null) {
            snapshotCache = null
            persistence.clear()
            ddayStore.clearAccountBound("")
            WidgetBitmapCache.clear()
            changed = changed || old != null
        } else if (old != updated) {
            ddayStore.clearAccountBound(next.first)
            persist(updated)
            changed = true
        }
        if (changed) render()
    }

    fun snapshot(): AcademicWidgetSnapshot? {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active && com.icecream.kwklasplus.core.demo.DemoSession.hasSession) return com.icecream.kwklasplus.core.demo.DemoWidgetFixtures.snapshot("demo", System.currentTimeMillis(), java.time.LocalDate.now().toString())
        if (setupIncomplete()) return null
        val key = identity()
        return snapshotCache?.takeIf { key.first.isNotBlank() && it.owner == key.first && it.term == key.second }
    }

    suspend fun recordTimetable(term: String, entries: List<TimetableEntry>) = withContext(Dispatchers.Main.immediate) {
        if (setupIncomplete()) return@withContext
        initialized.await()
        refreshIdentity()
        if (identity.first.isBlank() || identity.second != term) return@withContext
        val old = snapshot() ?: AcademicWidgetSnapshot(identity.first, term)
        val sorted = entries.distinct().sortedWith(compareBy({ it.day }, { AcademicWidgetPolicy.minutes(it.startTime) }, { it.subj }))
        val saved = persist(old.copy(timetable = sorted, timetableFetchedAt = System.currentTimeMillis()))
        if (saved && old.timetable != sorted) render()
    }

    suspend fun recordDeadlines(term: String, deadlines: List<AcademicWidgetDeadline>) = withContext(Dispatchers.Main.immediate) {
        if (setupIncomplete()) return@withContext
        initialized.await()
        refreshIdentity()
        if (identity.first.isBlank() || identity.second != term) return@withContext
        val old = snapshot() ?: AcademicWidgetSnapshot(identity.first, term)
        val updated = AcademicWidgetSnapshotPolicy.applyDeadlines(old, deadlines, System.currentTimeMillis())
        val saved = persist(updated)
        if (saved) {
            render()
            WidgetDisplayRefresh.schedule(context)
        }
    }

    internal fun needsMultiMonthCalendarSync(nowMonth: YearMonth = YearMonth.now()): Boolean {
        val owner = identity().first
        if (owner.isBlank()) return false
        return lastMultiMonthSyncOwner != owner || lastMultiMonthSyncMonth != nowMonth
    }

    fun currentOwnerHash(): String = identity().first

    fun foreground() {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) { render(); return }
        render()
        if (setupIncomplete()) return
        AcademicWidgetScheduler.schedule(context)
        refreshCalendarNow()
    }

    fun refreshCalendarNow(onFinished: () -> Unit = {}) {
        if (setupIncomplete()) {
            render()
            onFinished()
            return
        }
        synchronized(immediateRefreshLock) {
            immediateRefreshCallbacks += onFinished
            if (immediateRefreshActive) return
            immediateRefreshActive = true
        }
        immediateScope.launch {
            CalendarInitialRefresh().run(
                refresh = { syncCalendar(foregroundRefresh = true) },
                scheduleRetry = { AcademicWidgetScheduler.requestCalendar(context, replacePending = true) },
                finish = {
                    val callbacks = synchronized(immediateRefreshLock) {
                        immediateRefreshActive = false
                        immediateRefreshCallbacks.toList().also { immediateRefreshCallbacks.clear() }
                    }
                    callbacks.forEach { runCatching(it) }
                },
            )
        }
    }

    internal fun canScheduleCalendar(): Boolean =
        canScheduleCalendarJob(initialized.isCompleted, snapshot()?.calendarStatus)

    fun requestCalendar() {
        if (setupIncomplete()) return
        immediateScope.launch {
            initialized.await()
            AcademicWidgetScheduler.requestCalendar(context)
        }
    }

    suspend fun syncCalendar(force: Boolean = false, foregroundRefresh: Boolean = false): Boolean = withContext(Dispatchers.Main.immediate) {
        if (setupIncomplete()) return@withContext false
        initialized.await()
        syncMutex.withLock {
            if (setupIncomplete()) return@withLock false
            if (!force && !AcademicWidgets.hasCalendar(context) && !DdayWidgets.hasAny(context)) return@withLock false
            refreshIdentity()
            if (!foregroundRefresh && !canScheduleCalendar()) return@withLock false
            val key = identity
            val version = generation
            if (key.first.isBlank()) return@withLock false
            val month = YearMonth.now()
            val dependencies = context.appDependencies
            calendarLoading = true
            render()
            try {
                val credential = dependencies.credentialStore.load()
                val token = dependencies.secureStore.read(SecureKey.SESSION_TOKEN)
                val ua = KlasUserAgent.fromPlatform(WebSettings.getDefaultUserAgent(context))
                val needsMultiMonth = force || DdayWidgets.hasAny(context)
                val monthsCount = if (needsMultiMonth) 6 else 1
                val monthRanges = AcademicWidgetPolicy.calendarMonthOffsets(monthsCount).map { offset ->
                    val ym = month.plusMonths(offset.toLong())
                    ym.atDay(1).toString() to ym.atEndOfMonth().toString()
                }
                val result = dependencies.calendarSync.syncMonths(credential, token, ua, monthRanges)
                if (setupIncomplete() || version != generation || key != identity() || month != YearMonth.now()) return@withLock false
                when (result) {
                    is CalendarSyncResult.Success -> {
                        if (needsMultiMonth) {
                            lastMultiMonthSyncOwner = key.first
                            lastMultiMonthSyncMonth = month
                        }
                        val old = snapshot() ?: AcademicWidgetSnapshot(key.first, key.second)
                        val saved = persist(old.copy(month = month.toString(), calendar = result.events,
                            calendarFetchedAt = System.currentTimeMillis(), calendarStatus = WidgetSyncStatus.READY))
                        render()
                        AcademicWidgetScheduler.schedule(context)
                        !saved
                    }
                    CalendarSyncResult.NeedsLogin -> {
                        markStatus(WidgetSyncStatus.NEEDS_LOGIN)
                        AcademicWidgetScheduler.cancelCalendar(context)
                        false
                    }
                    CalendarSyncResult.Retry -> { markStatus(WidgetSyncStatus.RETRY); true }
                }
            } catch (cause: CancellationException) {
                throw cause
            } catch (_: Exception) {
                if (version == generation && key == identity()) markStatus(WidgetSyncStatus.RETRY)
                true
            } finally {
                calendarLoading = false
                render()
            }
        }
    }

    private fun setupIncomplete(): Boolean = com.icecream.kwklasplus.core.demo.DemoSession.active || LoginFunnelStatus.blocksHome(
        preferences.getString(LoginFunnelStatus.KEY, null),
    )

    private suspend fun markStatus(status: WidgetSyncStatus) {
        val old = snapshot() ?: AcademicWidgetSnapshot(identity.first, identity.second)
        persist(old.copy(calendarStatus = status))
        render()
    }

    suspend fun clear() = withContext(Dispatchers.Main.immediate) {
        initialized.await()
        generation++
        snapshotCache = null
        lastMultiMonthSyncOwner = ""
        lastMultiMonthSyncMonth = null
        persistence.clear()
        ddayStore.clearAccountBound("")
        WidgetBitmapCache.clear()
        render()
    }

    private suspend fun persist(snapshot: AcademicWidgetSnapshot): Boolean {
        if (setupIncomplete()) return false
        val version = generation
        val saved = runCatching {
            persistence.writeIf(snapshot) {
                val current = identity()
                !setupIncomplete() && version == generation && snapshot.owner == current.first && snapshot.term == current.second
            }
        }.getOrDefault(false)
        if (saved && version == generation) snapshotCache = snapshot
        return saved
    }

    fun render() {
        AcademicWidgets.renderAll(context)
        WidgetDisplayRefresh.schedule(context)
    }
}
