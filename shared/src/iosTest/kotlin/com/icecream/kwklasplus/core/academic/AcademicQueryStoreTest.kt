package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.legacy.LegacyPreferenceKeys
import com.icecream.kwklasplus.core.notification.ReminderDeadline
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import kotlin.test.*

@OptIn(ExperimentalForeignApi::class)
class AcademicQueryStoreTest {
    private val suite = "academic.query." + NSUUID().UUIDString
    private val defaults = NSUserDefaults(suiteName = suite)
    private val group = NSUserDefaults(suiteName = "$suite.widgets")
    private val root = NSTemporaryDirectory() + suite
    private val file = "$root/work.json"
    private val widgets = IosAcademicWidgetDisplayStore(defaults = group, containerPath = root)
    private var demo = false
    private val store = AcademicQueryStore(defaults, group, widgets, file) { demo }
    private val now = 1_780_000_000_000L
    private val subject = SubjectDeadlines("한국문화사", "a", emptyList(), emptyList(), emptyList())
    private val success = DeadlinesResult.Success(listOf(subject),
        listOf(ReminderDeadline("test", null, now + 60000, "a", "한국문화사")), fetchedAt = now)

    @BeforeTest fun prepare() {
        NSFileManager.defaultManager.createDirectoryAtPath(root, true, null, null)
        defaults.setObject("test", LegacyPreferenceKeys.KW_ID)
        defaults.setObject("term", LegacyPreferenceKeys.YEAR_HAKGI)
        IosAcademicWidgetSharedFlags(group).writeIdentity("test", "term")
        widgets.write(AcademicWidgetDisplay(owner = academicOwnerHash("test"),
            term = "term", classes = emptyList(), timetableFetchedAt = now))
    }

    @AfterTest fun cleanup() {
        defaults.removePersistentDomainForName(suite)
        group.removePersistentDomainForName("$suite.widgets")
        NSFileManager.defaultManager.removeItemAtPath(root, null)
    }

    @Test fun defaultOnButDemoOwnerChangeAndOptOutDenyAccess() {
        assertTrue(store.enabled())
        assertNotNull(store.answer(AcademicQuestion.TODAY, now))
        demo = true
        assertNull(store.answer(AcademicQuestion.TODAY, now))
        demo = false
        assertFalse(store.setEnabled(false))
        assertNull(store.answer(AcademicQuestion.TODAY, now))
        assertTrue(store.setEnabled(true))
        defaults.setObject("other", LegacyPreferenceKeys.KW_ID)
        assertNull(store.answer(AcademicQuestion.TODAY, now))
    }

    @Test fun partialRefreshAndRevocationInvalidateEarlierWork() {
        val first = store.beginWork()
        store.recordWork(first, success, "term", 1)
        assertEquals(1, store.answer(AcademicQuestion.DEADLINES, now)?.total)
        store.recordWork(store.beginWork(), DeadlinesResult.PartialSuccess(listOf(subject)), "term", 1)
        store.recordWork(first, success, "term", 1)
        assertNull(store.answer(AcademicQuestion.DEADLINES, now))
        val last = store.beginWork()
        store.setEnabled(false)
        store.setEnabled(true)
        store.recordWork(last, success, "term", 1)
        assertFalse(NSFileManager.defaultManager.fileExistsAtPath(file))
    }

    @Test fun deadlinesDoNotRequireWidgetDisplayCache() {
        widgets.clear()
        val ticket = store.beginWork()
        store.recordWork(ticket, success, "term", 1)
        assertEquals(1, store.answer(AcademicQuestion.DEADLINES, now)?.total)
        assertNull(store.answer(AcademicQuestion.TODAY, now))
        assertTrue(store.indexEvents(now).isEmpty())
    }

    @Test fun indexEventsRespectsOptOutDemoAndIdentity() {
        widgets.write(AcademicWidgetDisplay(
            owner = academicOwnerHash("test"),
            term = "term",
            classes = listOf(AcademicWidgetClass("한국문화사", 0, "09:00", "10:15", "N4/교수", TimetableColorPolicy.resolve("한국문화사"))),
            timetableFetchedAt = now,
        ))
        assertEquals(1, store.indexEvents(now).size)
        val gen0 = store.currentIndexContext().generation
        demo = true
        assertTrue(store.currentIndexContext().isDemo)
        assertTrue(store.indexEvents(now).isEmpty())
        demo = false
        store.setEnabled(false)
        assertTrue(store.currentIndexContext().generation > gen0)
        assertFalse(store.currentIndexContext().enabled)
        assertTrue(store.indexEvents(now).isEmpty())
        store.setEnabled(true)
        assertNotNull(store.indexSnapshot(now))
        defaults.setObject("other", LegacyPreferenceKeys.KW_ID)
        assertNull(store.indexSnapshot(now))
        assertTrue(store.indexEvents(now).isEmpty())
    }

    @Test fun timetableAndDeadlinesUpdatesPreserveCalendarAndTermSwitchResetsTimetableOnly() {
        val widgetManager = IosAcademicWidgets(
            preferences = { defaults.stringForKey(it) },
            store = widgets,
            calendarSync = null,
            credential = { null },
            session = { null },
            reloader = null,
            flags = IosAcademicWidgetSharedFlags(group),
        )
        val initialEvent = AcademicWidgetEvent("ev1", "중간고사", "2026-05-04", "2026-05-08", "", "학사일정")
        widgets.write(AcademicWidgetDisplay(
            owner = academicOwnerHash("test"),
            term = "term",
            month = "2026-05",
            events = listOf(initialEvent),
            calendarFetchedAt = now,
            calendarStatus = WidgetSyncStatus.READY,
        ))
        widgetManager.recordTimetable("term", listOf(TimetableEntry("한국문화사", 0, "09:00", "10:15", "N4/교수", "c1")))
        widgetManager.recordDeadlines("term", listOf(AcademicWidgetDeadline("d1", "s1", "한국문화사", "레포트", "task", dueEpochMillis = now + 60_000L)))

        val merged = widgetManager.snapshot()
        assertNotNull(merged)
        assertEquals(1, merged.timetable?.size)
        assertEquals(1, merged.calendar?.size)
        assertEquals("학사일정", merged.calendar?.first()?.kind)
        assertEquals(1, merged.deadlines?.size)

        defaults.setObject("term2", LegacyPreferenceKeys.YEAR_HAKGI)
        widgetManager.refreshIdentity()
        val afterTermSwitch = widgetManager.snapshot()
        assertNotNull(afterTermSwitch)
        assertEquals("term2", afterTermSwitch.term)
        assertNull(afterTermSwitch.timetable)
        assertNull(afterTermSwitch.deadlines)
        assertEquals(1, afterTermSwitch.calendar?.size)
    }
}
