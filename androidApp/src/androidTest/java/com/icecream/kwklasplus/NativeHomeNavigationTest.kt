package com.icecream.kwklasplus

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.icecream.kwklasplus.ui.navigation.NativeHomeNavigation
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NativeHomeNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun selectingEachTabReportsItsIdAndMovesSelection() {
        val selected = mutableStateOf("feed")
        val tabs = mapOf("공지" to "notice", "전체" to "menu", "일정" to "timetable", "피드" to "feed")
        compose.setContent {
            KlasPlusTheme { NativeHomeNavigation(selected.value) { selected.value = it } }
        }
        compose.onNodeWithText("피드").assertIsSelected()
        for ((label, id) in tabs) {
            compose.onNodeWithText(label).performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(id, selected.value) }
            for (other in tabs.keys - label) compose.onNodeWithText(other).assertIsNotSelected()
        }
    }
}
