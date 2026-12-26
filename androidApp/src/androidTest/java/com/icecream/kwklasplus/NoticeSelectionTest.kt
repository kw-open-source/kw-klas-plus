package com.icecream.kwklasplus

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.icecream.kwklasplus.core.notification.NoticeController
import com.icecream.kwklasplus.core.notification.NoticePlatform
import com.icecream.kwklasplus.notification.NoticeSettingsScreen
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NoticeSelectionTest {
    @get:Rule val rule = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MainApplication
    private var holdResponses = false
    private val pending = mutableListOf<(Boolean) -> Unit>()
    private val platform = object : NoticePlatform {
        override fun readNotices() = """
            {
              "prefs":{"enabled":true,"initialized":true,"mine":["ce"],"selected":["ce","notice-kw-academic"]},
              "catalog":{"boards":[
                {"boardId":"kw","name":"전체 공지","kind":"main","categories":[
                  {"name":"일반","topic":"notice-kw-general","updatedTopic":"notice-kw-general-updated","defaultSubscribed":false},
                  {"name":"학사","topic":"notice-kw-academic","updatedTopic":"notice-kw-academic-updated","defaultSubscribed":true}
                ]},
                {"boardId":"ei","name":"전자정보공과대학","kind":"college","topic":"notice-ei"},
                {"boardId":"ce","name":"컴퓨터정보공학부","kind":"department","topic":"notice-ce"}
              ]}
            }
        """.trimIndent()
        override fun nowSeconds() = 0L
        override fun saveNotices(json: String) = Unit
        override fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit) {
            if (holdResponses) pending.add(done) else done(true)
        }
    }

    private fun screen(dark: Boolean) {
        val controller = NoticeController(platform, app.dependencies.klasApiCore)
        rule.setContent {
            KlasPlusTheme(darkTheme = dark) {
                NoticeSettingsScreen(controller, true, false, controller::enable, {}, {})
            }
        }
    }

    @Test fun canClearWhileSelectAllIsStillSyncing() {
        holdResponses = true
        screen(dark = true)
        rule.onNodeWithText("학교 전체 공지").performClick()
        rule.onNodeWithText("전체 선택").performClick()
        rule.onNodeWithText("설정을 반영하고 있어요").assertDoesNotExist()
        rule.onNodeWithText("전체 해제").assertIsEnabled().performClick()
        rule.onNodeWithText("학사").assertIsOff()
        rule.runOnIdle {
            assertTrue(pending.isNotEmpty())
            holdResponses = false
            pending.toList().forEach { it(true) }
        }
        rule.onNodeWithText("일반").assertIsOff()
        rule.onNodeWithText("전체 선택").assertIsEnabled()
    }

    @Test fun bulkSelectionKeepsDepartmentAndUpdateSwitch() {
        screen(dark = true)
        val school = rule.onNodeWithText("학교 전체 공지")
        val updates = rule.onNodeWithText("학교 전체 공지 수정 알림 받기")
        val department = rule.onNodeWithText("내 학과")
        assertTrue(school.getUnclippedBoundsInRoot().top < updates.getUnclippedBoundsInRoot().top)
        assertTrue(updates.getUnclippedBoundsInRoot().top < department.getUnclippedBoundsInRoot().top)
        school.performClick()
        rule.onNodeWithText("전체 선택").performClick()
        rule.onNodeWithText("일반").assertIsOn()
        rule.onNodeWithText("학사").assertIsOn()
        rule.onNodeWithText("전체 해제").performClick()
        rule.onNodeWithText("일반").assertIsOff()
        rule.onNodeWithText("학사").assertIsOff()
        rule.onNodeWithText("완료").performClick()
        updates.assertIsOn()
        department.assertIsOn()
        rule.onNodeWithText("0개 유형").assertExists()
    }

    @Test fun keywordScopePutsSchoolFirstAndRestoresDefaults() {
        screen(dark = false)
        rule.onNodeWithText("키워드 적용 범위").performScrollTo().performClick()
        val school = rule.onNodeWithText("전체 공지")
        val department = rule.onNode(hasText("컴퓨터정보공학부") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        val other = rule.onNodeWithText("전자정보공과대학")
        assertTrue(school.getUnclippedBoundsInRoot().top < department.getUnclippedBoundsInRoot().top)
        assertTrue(department.getUnclippedBoundsInRoot().top < other.getUnclippedBoundsInRoot().top)
        school.performClick()
        other.performClick()
        school.assertIsOff()
        other.assertIsOn()
        rule.onNodeWithText("기본 설정으로 되돌리기").performClick()
        school.assertIsOn()
        department.assertIsOn()
        other.assertIsOff()
    }
}
