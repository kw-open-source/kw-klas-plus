package com.icecream.kwklasplus.core.notification

import kotlin.test.*

class NoticePreferencesTest {
    private val academic = NoticeCategory("학사", "notice-kw-academic", "notice-kw-academic-updated", true)
    private val catalog = NoticeCatalog(listOf(
        NoticeBoard("kw", "전체", "main", categories = listOf(academic)),
        NoticeBoard("ce", "컴퓨터정보공학부", "department", "notice-ce", "aicon", listOf("컴퓨터정보공학부")),
        NoticeBoard("aicon", "인공지능융합대학", "college", "notice-aicon"),
        NoticeBoard("ei", "전자정보공과대학", "college", "notice-ei"),
    )).checked()
    private val initial = NoticePreferences().withDepartment(catalog, catalog.department("컴퓨터정보공학부 지능정보전공"))

    @Test fun optInAndUpdates() {
        assertTrue(initial.topics(catalog).isEmpty())
        val on = initial.copy(enabled = true)
        assertEquals(setOf(academic.topic, academic.updatedTopic, "notice-ce", "notice-aicon"), on.topics(catalog))
        assertFalse(academic.updatedTopic in on.copy(updates = false).topics(catalog))
        assertTrue(on.copy(selected = emptySet()).topics(catalog).isEmpty())
    }

    @Test fun keywordsFollowBoardsUnlessCustomized() {
        val on = initial.copy(enabled = true, selected = initial.selected + "ei", keywords = listOf(NoticeKeyword("장학", "notice-q-test")))
        assertTrue("notice-q-test-ce" in on.topics(catalog))
        assertEquals(setOf("notice-ei", academic.topic, academic.updatedTopic, "notice-q-test-ei", "notice-q-test-kw"),
            on.withDepartment(catalog, emptySet()).topics(catalog))
        assertFalse("notice-q-test-ce" in on.copy(customScope = setOf("kw")).topics(catalog))
    }

    @Test fun validateBeforeNavigation() {
        val data = mapOf("v" to "1", "event" to "new", "category" to "", "external" to "false",
            "boardId" to "ce", "title" to "공지", "noticeId" to "1", "url" to "https://ce.kw.ac.kr/a")
        assertEquals(data["url"], NoticeLink.validate(data))
        assertNull(NoticeLink.validate(data - "category"))
        assertNull(NoticeLink.validate(data + ("v" to "2")))
        for (host in listOf("kw.ac.kr.evil", "a@kw.ac.kr", "kw.ac.kr:443", "kw.ac.kr\\@evil")) {
            assertNull(NoticeLink.validate(data + ("url" to "https://$host/a")))
        }
    }
}
