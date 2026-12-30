package com.icecream.kwklasplus.feature.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertTrue

class OnboardingContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun onboardingSwipesAndLoginOpensForm() {
        var onboardingVisible by mutableStateOf(true)
        composeRule.setContent {
            KlasPlusTheme {
                if (onboardingVisible) {
                    OnboardingContent(onStartClick = { onboardingVisible = false }, autoAdvance = false)
                }
            }
        }
        composeRule.onNodeWithText("지금 필요한 정보와\n남은 할 일을 한눈에").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_image").assertIsDisplayed()
        val imageBottom = composeRule.onNodeWithTag("onboarding_image")
            .getUnclippedBoundsInRoot().bottom
        val titleTop = composeRule.onNodeWithText("지금 필요한 정보와\n남은 할 일을 한눈에")
            .getUnclippedBoundsInRoot().top
        val noteBottom = composeRule.onNodeWithText(
            "공식 앱이 아닌 개인이 개발한 비공식 앱입니다."
        ).getUnclippedBoundsInRoot().bottom
        val loginTop = composeRule.onNodeWithTag("login_start").getUnclippedBoundsInRoot().top
        assertTrue(noteBottom > loginTop)
        assertTrue(titleTop >= imageBottom)
        composeRule.onNodeWithTag("onboarding_pager").performTouchInput { swipeLeft() }
        composeRule.onNodeWithText("한눈에 들어오는 나만의 시간표").assertIsDisplayed()
        composeRule.onNodeWithTag("login_start").performClick()
        composeRule.onNodeWithTag("onboarding_pager").assertDoesNotExist()
    }

    @Test
    fun largeTextCanScrollToDescriptionInShortPager() {
        composeRule.setContent {
            val density = Density(LocalDensity.current.density, fontScale = 1.7f)
            CompositionLocalProvider(LocalDensity provides density) {
                KlasPlusTheme {
                    Box(Modifier.size(355.dp, 370.dp)) {
                        OnboardingContent(onStartClick = {}, autoAdvance = false)
                    }
                }
            }
        }
        composeRule.onNodeWithText("지금 필요한 정보와\n남은 할 일을 한눈에").assertIsDisplayed()
        composeRule.onNodeWithText("내 시간표에 맞춰 필요한 정보를 띄워주고", substring = true)
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("login_start").assertIsDisplayed()
    }

    @Test
    fun calendarDescriptionFitsInsideShortPager() {
        composeRule.setContent {
            KlasPlusTheme {
                Box(Modifier.size(355.dp, 480.dp)) {
                    OnboardingContent(onStartClick = {}, autoAdvance = false)
                }
            }
        }
        val pager = composeRule.onNodeWithTag("onboarding_pager")
        repeat(2) {
            pager.performTouchInput { swipeLeft() }
            composeRule.waitForIdle()
        }
        val description = composeRule.onNodeWithText("학사 일정부터 과제 마감일, 개인 일정까지 캘린더로 놓치지 않고 관리하세요.")
        description.assertIsDisplayed()
        assertTrue(description.getUnclippedBoundsInRoot().bottom <= pager.getUnclippedBoundsInRoot().bottom)
    }
}
