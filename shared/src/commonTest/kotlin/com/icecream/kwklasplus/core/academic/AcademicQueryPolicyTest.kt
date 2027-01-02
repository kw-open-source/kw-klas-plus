package com.icecream.kwklasplus.core.academic

import com.icecream.kwklasplus.core.notification.ReminderTime
import kotlin.test.*

class AcademicQueryPolicyTest {
    private val now = ReminderTime.parse("2026-05-04 09:00")!!
    private val course = AcademicWidgetClass("한국문화사", 0, "9:0", "10:15", "N4/비공개", TimetableColorPolicy.resolve("한국문화사"))
    private val data = AcademicWidgetDisplay(owner = "a", term = "t", month = "2026-05",
        timetableFetchedAt = now, calendarFetchedAt = now, classes = listOf(course))

    @Test fun nextExcludesOngoingAndHidesProfessor() {
        val later = course.copy(startTime = "10:30", endTime = "11:45")
        val display = data.copy(classes = listOf(later, course, later))
        assertEquals(AcademicRow("한국문화사", "10:30 – 11:45", "N4"),
            AcademicQueryPolicy.read(AcademicQuestion.NEXT, display, now)?.rows?.single())
        assertEquals(0, AcademicQueryPolicy.read(AcademicQuestion.NEXT, data, now)?.total)
        assertEquals(1, AcademicQueryPolicy.read(AcademicQuestion.TODAY, data, now)?.total)
        assertNull(AcademicQueryPolicy.read(AcademicQuestion.TODAY, data, now - 1))
        assertNull(AcademicQueryPolicy.read(AcademicQuestion.NEXT, data, now + ReminderTime.DAY + 1))
    }

    @Test fun schoolOnlyAndCoverage() {
        val event = AcademicWidgetEvent("e", "중간고사", "2026-05-03", "2026-05-06", "", "학사일정")
        val mixed = data.copy(events = listOf(event, event.copy(kind = "개인일정"), event.copy(kind = "과제")))
        assertEquals(1, AcademicQueryPolicy.read(AcademicQuestion.WEEK, mixed, now)?.total)
        assertNull(AcademicQueryPolicy.read(AcademicQuestion.EVENTS, mixed.copy(events = listOf(event.copy(kind = ""))), now))
        val first = ReminderTime.parse("2026-05-01")!!
        assertNull(AcademicQueryPolicy.read(AcademicQuestion.WEEK, mixed.copy(calendarFetchedAt = first), first))
    }

    @Test fun deadlineBoundaryAndExpiry() {
        val item = PendingWork("과목", "task", now)
        assertEquals(1, AcademicQueryPolicy.deadlines(listOf(item, item.copy(due = now + 1)), now, now)?.total)
        assertNull(AcademicQueryPolicy.deadlines(emptyList(), now, now + 1_800_001))
    }

    @Test fun indexEventsProjectsWeeklyClassesAndMultiMonthSchoolEventsOnly() {
        val dropEvent = AcademicWidgetEvent("d1", "수강포기 기간", "2026-06-01", "2026-06-03", "", "학사일정")
        val personal = AcademicWidgetEvent("p1", "개인 약속", "2026-05-05", "2026-05-05", "", "개인일정")
        val display = data.copy(
            classes = listOf(course.copy(title = "한국\n문화사", info = "N4/교수명")),
            events = listOf(dropEvent, personal),
        )
        val indexed = AcademicQueryPolicy.indexEvents(display, now)
        assertEquals(2, indexed.size)
        val lecture = indexed.first { it.kind == AcademicCalendarKind.TIMETABLE }
        assertEquals("한국 문화사", lecture.title)
        assertEquals("N4", lecture.place)
        assertEquals(0, lecture.weekday)
        assertFalse(lecture.isAllDay)
        val academic = indexed.first { it.kind == AcademicCalendarKind.ACADEMIC }
        assertEquals("수강포기 기간", academic.title)
        assertTrue(academic.isAllDay)
        assertNull(academic.weekday)
        assertTrue("드랍" in academic.keywords)
        assertEquals(ReminderTime.parse("2026-06-04 00:00"), academic.endAt)
        assertTrue(lecture.id.startsWith("cls_"))
        assertFalse("한국" in lecture.id)
        assertTrue(academic.id.startsWith("acd_"))
        assertEquals(now + ReminderTime.DAY, lecture.expiresAt)

        val otherAccount = AcademicQueryPolicy.indexEvents(display.copy(owner = "other_owner"), now)
        assertNotEquals(lecture.id, otherAccount.first { it.kind == AcademicCalendarKind.TIMETABLE }.id)
        assertNotEquals(academic.id, otherAccount.first { it.kind == AcademicCalendarKind.ACADEMIC }.id)

        val snapshot = AcademicQueryPolicy.indexSnapshot(
            display.copy(calendarFetchedAt = now - 3_600_000L),
            now,
        )
        assertEquals(now - 3_600_000L + ReminderTime.DAY, snapshot.expiresAt)
    }

    @Test fun indexEventsExcludesExpiredOrLegacyEvents() {
        val legacy = AcademicWidgetEvent("e1", "중간고사", "2026-05-03", "2026-05-06", "", "")
        val expiredDisplay = data.copy(
            timetableFetchedAt = now - ReminderTime.DAY - 1,
            events = listOf(legacy),
        )
        assertTrue(AcademicQueryPolicy.indexEvents(expiredDisplay, now).isEmpty())
    }
}
