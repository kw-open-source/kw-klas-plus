package com.icecream.kwklasplus.core.demo

import com.icecream.kwklasplus.core.academic.*
import io.ktor.util.date.GMTDate

object DemoWidgetFixtures {
    fun snapshot(owner: String, now: Long, localDate: String? = null): AcademicWidgetSnapshot {
        val date = GMTDate(now)
        val month = localDate?.take(7) ?: "${date.year}-${(date.month.ordinal + 1).toString().padStart(2, '0')}"
        val day = localDate ?: "$month-${date.dayOfMonth.toString().padStart(2, '0')}"
        val hour = 3_600_000L
        val dayMs = 86_400_000L
        return AcademicWidgetSnapshot(
            owner = owner,
            term = DemoFixtures.term,
            timetable = listOf(
                TimetableEntry("컴퓨터프로그래밍", 0, "09:00", "10:30", "새빛관 101", "DEMO001"),
                TimetableEntry("자료구조", 1, "10:30", "12:00", "새빛관 202", "DEMO002"),
                TimetableEntry("대학영어", 2, "13:00", "14:30", "한울관 301", "DEMO003"),
            ),
            timetableFetchedAt = now,
            month = month,
            calendar = listOf(
                CalendarEvent("demo-study", "데모 학습 계획", day + "T15:00:00", day + "T16:00:00", "개인일정", "#D9822B", "새빛관"),
                CalendarEvent("demo-exam", "중간고사 기간", day + "T00:00:00", day + "T23:59:00", "학사일정", "#8B3A4E", ""),
            ),
            calendarFetchedAt = now,
            calendarStatus = WidgetSyncStatus.READY,
            deadlines = listOf(
                AcademicWidgetDeadline("demo-dl-1", "DEMO002", "자료구조", "이진 탐색 트리 구현", "task", now - dayMs, now + 12 * hour + 43 * 60_000L),
                AcademicWidgetDeadline("demo-dl-2", "DEMO001", "컴퓨터프로그래밍", "6주차 온라인 강의", "onlineLecture", now - dayMs, now + dayMs + 5 * hour),
                AcademicWidgetDeadline("demo-dl-3", "DEMO003", "대학영어", "조별 발표 자료 제출", "teamTask", now - dayMs, now + 3 * dayMs),
                AcademicWidgetDeadline("demo-dl-4", "DEMO002", "자료구조", "7주차 강의 시청", "onlineLecture", now - dayMs, now + 7 * dayMs),
            ),
            deadlinesFetchedAt = now,
            deadlinesStatus = WidgetSyncStatus.READY,
        )
    }
}
