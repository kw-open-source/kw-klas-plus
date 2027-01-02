package com.icecream.kwklasplus.core.academic

import kotlin.test.*

class WidgetDesignSystemAndNewWidgetsTest {
    @Test fun designSystemColorsMeetWcagAaContrast() {
        for (tone in WidgetDesignSystem.CalendarTones.curated) {
            assertTrue(WidgetDesignSystem.contrastRatio(tone.light.text, tone.light.tint) >= 4.5)
            assertTrue(WidgetDesignSystem.contrastRatio(tone.dark.text, tone.dark.tint) >= 4.5)
        }
        for (hex in listOf("#895275", "#336699", "#E57373", "#2E7D32", "#F59E0B", "#111111", "#F0F0F0")) {
            val tone = WidgetDesignSystem.resolveEventTone(hex, "seed")
            assertTrue(WidgetDesignSystem.contrastRatio(tone.light.text, tone.light.tint) >= 4.5, "light contrast for $hex")
            assertTrue(WidgetDesignSystem.contrastRatio(tone.dark.text, tone.dark.tint) >= 4.5, "dark contrast for $hex")
        }
        for (urgency in DeadlineUrgency.entries) {
            val badge = WidgetDesignSystem.urgencyBadge(urgency)
            assertTrue(WidgetDesignSystem.contrastRatio(badge.lightText, badge.lightFill) >= 4.5, "light badge $urgency")
            assertTrue(WidgetDesignSystem.contrastRatio(badge.darkText, badge.darkFill) >= 4.5, "dark badge $urgency")
            val hero = WidgetDesignSystem.urgencyHero(urgency)
            assertTrue(WidgetDesignSystem.contrastRatio(hero.text, hero.gradientStart) >= 4.5, "hero start $urgency")
            assertTrue(WidgetDesignSystem.contrastRatio(hero.text, hero.gradientEnd) >= 4.5, "hero end $urgency")
        }
        for (preset in DdayColorPreset.entries) {
            val theme = WidgetDesignSystem.ddayTheme(preset)
            assertTrue(WidgetDesignSystem.contrastRatio(theme.lightInk, theme.lightSurfaceTint) >= 4.5, "dday light $preset")
            assertTrue(WidgetDesignSystem.contrastRatio(theme.darkInk, theme.darkSurfaceTint) >= 4.5, "dday dark $preset")
        }
    }

    @Test fun ddayPolicyCalculatesDaysAndSyncsCalendarStartDates() {
        assertEquals(0, DdayPolicy.daysBetween("2026-06-09", "2026-06-09"))
        assertEquals(12, DdayPolicy.daysBetween("2026-06-01", "2026-06-13"))
        assertEquals(-3, DdayPolicy.daysBetween("2026-06-12", "2026-06-09"))
        assertEquals("D-12", DdayPolicy.formatBadge(12))
        assertEquals("D-Day", DdayPolicy.formatBadge(0))
        assertEquals("D+3", DdayPolicy.formatBadge(-3))

        val events = listOf(
            CalendarEvent("e1", "1학기 기말고사", "2026-06-09T00:00", "2026-06-15T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("e2", "스터디", "2026-06-06T16:40", "2026-06-06T17:10", "개인일정", "#D9822B", ""),
        )
        val selectable = DdayPolicy.selectableCalendarEvents(events)
        assertEquals(listOf("2026-06-06", "2026-06-09"), selectable.map { it.targetDate })
        assertEquals(DdaySourceKind.CALENDAR_EVENT, selectable.first().source)

        val picked = selectable.last()
        val updatedEvents = listOf(events[0].copy(title = "기말고사 일정 변경", start = "2026-06-10T00:00"))
        val synced = DdayPolicy.resolveSelection(picked, updatedEvents)
        assertEquals("기말고사 일정 변경", synced.title)
        assertEquals("2026-06-10", synced.targetDate)

        // 다른 월 스냅샷으로 바뀌어 해당 일정이 없어도 저장된 제목·시작일 유지
        val retained = DdayPolicy.resolveSelection(picked, emptyList())
        assertEquals(picked.title, retained.title)
        assertEquals("2026-06-09", retained.targetDate)
    }

    @Test fun ddayMultiMonthCalendarPrioritizesUpcomingWhileMonthWidgetStaysScoped() {
        val multiMonthEvents = listOf(
            CalendarEvent("past", "중간고사", "2026-06-02T00:00", "2026-06-04T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("thisMonth", "1학기 기말고사", "2026-06-15T00:00", "2026-06-20T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("nextMonth", "하계 계절수업", "2026-07-06T00:00", "2026-07-24T23:59", "학사일정", "#8B3A4E", ""),
            CalendarEvent("autumn", "2학기 개강", "2026-09-01T00:00", "2026-09-01T23:59", "학사일정", "#8B3A4E", ""),
        )
        val selectable = DdayPolicy.selectableCalendarEvents(multiMonthEvents, today = "2026-06-10")
        assertEquals(
            listOf("2026-06-15", "2026-07-06", "2026-09-01", "2026-06-02"),
            selectable.map { it.targetDate },
        )

        val juneBars = AcademicWidgetPolicy.monthBars(multiMonthEvents, "2026-06", 30, 1)
        assertEquals(setOf("past", "thisMonth"), juneBars.map { it.event.id }.toSet())
        val juneAgenda = AcademicWidgetPolicy.agenda(multiMonthEvents, "2026-06-10")
        assertEquals("2026-06-15", juneAgenda.date)
        assertEquals(listOf("thisMonth"), juneAgenda.events.map { it.id })
    }

    @Test fun ddayClearAccountBoundPreservesCustomItemsOnly() {
        val custom = DdayPolicy.createCustom("c1", "토익 시험", "2026-07-20", DdayColorPreset.COBALT)!!
        val cal = DdayItem("calendar:e1", "기말고사", "2026-06-09", DdaySourceKind.CALENDAR_EVENT, "e1")
        val state = DdayWidgetStoreState(
            owner = "owner-a",
            customItems = listOf(custom),
            primarySelection = cal,
            androidBindings = mapOf(1 to cal, 2 to custom),
        )
        val cleared = DdayPolicy.clearAccountBound(state, "")
        assertEquals(listOf(custom), cleared.customItems)
        assertNull(cleared.primarySelection)
        assertEquals(mapOf(2 to custom), cleared.androidBindings)
    }

    @Test fun deadlineWidgetPolicySortsAndClassifiesUrgency() {
        val now = 1_780_000_000_000L // arbitrary KST epoch
        val hour = 3_600_000L
        val day = 86_400_000L
        val items = listOf(
            AcademicWidgetDeadline("late", "S1", "자료구조", "7주차", "onlineLecture", null, now + 5 * day),
            AcademicWidgetDeadline("past", "S1", "자료구조", "지난 과제", "task", null, now - 1000L),
            AcademicWidgetDeadline("crit", "S2", "운영체제", "퀴즈", "task", null, now + 12 * hour + 43 * 60_000L + 29_000L),
            AcademicWidgetDeadline("soon", "S3", "알고리즘", "팀 발표", "teamTask", null, now + 2 * day),
        )
        val sorted = DeadlineWidgetPolicy.upcoming(items, now)
        assertEquals(listOf("crit", "soon", "late"), sorted.map { it.id })

        val critP = DeadlineWidgetPolicy.present(sorted[0], now)
        assertEquals(DeadlineUrgency.CRITICAL, critP.urgency)
        assertTrue(critP.isUnder24Hours)
        assertEquals("12:43:29", critP.countdownText)

        val soonP = DeadlineWidgetPolicy.present(sorted[1], now)
        assertEquals(DeadlineUrgency.SOON, soonP.urgency)
        assertFalse(soonP.isUnder24Hours)
        assertEquals("D-2", soonP.countdownText)

        val lateP = DeadlineWidgetPolicy.present(sorted[2], now)
        assertEquals(DeadlineUrgency.RELAXED, lateP.urgency)
        assertEquals("D-5", lateP.countdownText)
    }

    @Test fun monthBarsTrackStartAndEndSegmentsAcrossWeeks() {
        val multiWeek = CalendarEvent("mw", "1학기 강의평가", "2026-06-02T00:00", "2026-06-15T23:59", "학사일정", "#8B3A4E", "")
        // 2026-06-01 is Monday (sundayOffset = 1)
        val bars = AcademicWidgetPolicy.monthBars(listOf(multiWeek), "2026-06", 30, 1)
        assertEquals(3, bars.size)
        assertTrue(bars[0].startsInBar)
        assertFalse(bars[0].endsInBar)
        assertFalse(bars[1].startsInBar)
        assertFalse(bars[1].endsInBar)
        assertFalse(bars[2].startsInBar)
        assertTrue(bars[2].endsInBar)
    }

    @Test fun widgetDestinationAcceptsDeadlinesAndDdayOnly() {
        assertEquals("feed", WidgetDestination.fromUri("klasplus://widget/deadlines")?.tab)
        assertEquals("feed", WidgetDestination.fromUri("kwklasplus://widget/deadlines")?.tab)
        assertEquals("dday", WidgetDestination.fromUri("klasplus://widget/dday")?.tab)
        assertEquals("dday", WidgetDestination.fromUri("kwklasplus://widget/dday")?.tab)
        assertNull(WidgetDestination.fromUri("klasplus://widget/dday?id=1"))
    }

    @Test fun calendarSyncMonthsQueriesEachMonthAndDeduplicatesEvents() = kotlinx.coroutines.runBlocking {
        val requestedStarts = mutableListOf<String>()
        val transport = com.icecream.kwklasplus.core.network.KlasAuthenticatedTransport { _, _, _, body ->
            val start = (body as kotlinx.serialization.json.JsonObject)["start"]?.let {
                (it as kotlinx.serialization.json.JsonPrimitive).content
            }.orEmpty()
            requestedStarts += start
            when (start) {
                "2026-05-01" -> com.icecream.kwklasplus.core.network.KlasAuthenticatedResult.Success(
                    kotlinx.serialization.json.Json.parseToJsonElement(
                        """[
                            {"id":"old","title":"종료","started":"202605200000","ended":"202605312359"},
                            {"id":"e1","title":"연속","started":"202605310000","ended":"202606020000"},
                            {"id":"e1","title":"기말고사","started":"202606150000","ended":"202606202359","typeNm":"학사일정"}
                        ]"""
                    )
                )
                "2026-06-01" -> com.icecream.kwklasplus.core.network.KlasAuthenticatedResult.Success(
                    kotlinx.serialization.json.Json.parseToJsonElement(
                        """[{"id":"e1","title":"기말고사","started":"2026-06-15 00:00","ended":"2026-06-20 23:59","typeNm":"학사일정","schdulColor":"#8B3A4E","place":""},{"id":"span","title":"하계 계절수업","started":"2026-06-28 00:00","ended":"2026-07-15 23:59","typeNm":"학사일정","schdulColor":"#8B3A4E","place":""}]"""
                    )
                )
                "2026-07-01" -> com.icecream.kwklasplus.core.network.KlasAuthenticatedResult.Success(
                    kotlinx.serialization.json.Json.parseToJsonElement(
                        """[{"id":"span","title":"하계 계절수업","started":"2026-06-28 00:00","ended":"2026-07-15 23:59","typeNm":"학사일정","schdulColor":"#8B3A4E","place":""},{"id":"e2","title":"성적 정정","started":"2026-07-10 00:00","ended":"2026-07-12 23:59","typeNm":"학사일정","schdulColor":"#8B3A4E","place":""}]"""
                    )
                )
                "2026-08-01" -> com.icecream.kwklasplus.core.network.KlasAuthenticatedResult.Timeout
                else -> com.icecream.kwklasplus.core.network.KlasAuthenticatedResult.Success(
                    kotlinx.serialization.json.JsonArray(emptyList())
                )
            }
        }
        val coordinator = com.icecream.kwklasplus.core.session.SessionCoordinator(
            object : com.icecream.kwklasplus.core.session.SessionStore {
                var s: com.icecream.kwklasplus.core.session.Session? = null
                override suspend fun load() = s
                override suspend fun save(session: com.icecream.kwklasplus.core.session.Session) { s = session }
                override suspend fun clear() { s = null }
            },
            object : com.icecream.kwklasplus.core.session.WebCookieStore {
                override suspend fun setSessionCookie(token: com.icecream.kwklasplus.core.security.SecretValue) {}
                override suspend fun clearSessionCookie() {}
            },
            com.icecream.kwklasplus.core.session.Clock { 1_000L },
        )
        val useCase = CalendarSyncUseCase(
            object : com.icecream.kwklasplus.core.session.SessionLeaseGateway {
                override suspend fun fetchInfo(session: com.icecream.kwklasplus.core.security.SecretValue, userAgent: com.icecream.kwklasplus.core.network.KlasUserAgent) =
                    error("unused")
                override suspend fun extend(session: com.icecream.kwklasplus.core.security.SecretValue, userAgent: com.icecream.kwklasplus.core.network.KlasUserAgent) =
                    error("unused")
            },
            com.icecream.kwklasplus.core.auth.WebAuthDriver { error("unused") },
            CalendarRepository(transport, KlasCalendarEventNormalizer()),
            coordinator,
        )
        val result = useCase.syncMonths(
            credential = null,
            token = com.icecream.kwklasplus.core.security.SecretValue.of("tok"),
            ua = com.icecream.kwklasplus.core.network.KlasUserAgent.fromPlatform("test"),
            monthRanges = listOf(
                "2026-06-01" to "2026-06-30",
                "2026-07-01" to "2026-07-31",
                "2026-08-01" to "2026-08-31",
                "2026-05-01" to "2026-05-31",
            ),
        )
        assertIs<CalendarSyncResult.Success>(result)
        assertEquals(setOf("2026-06-01", "2026-07-01", "2026-08-01", "2026-05-01"), requestedStarts.toSet())
        assertEquals(listOf("연속", "기말고사", "하계 계절수업", "성적 정정"), result.events.map { it.title })
        val first = AcademicWidgetPolicy.monthBars(result.events, "2026-06", 30, 1).first()
        assertEquals(1, first.column)
        assertEquals(2, first.span)
        assertEquals(false, first.startsInBar)
        assertEquals(true, first.endsInBar)
        assertEquals(listOf(0, -1), AcademicWidgetPolicy.calendarMonthOffsets(1))
        assertEquals(listOf(0, 1, 2, 3, 4, 5, -1), AcademicWidgetPolicy.calendarMonthOffsets(6))
    }
}
