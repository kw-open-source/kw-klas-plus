package com.icecream.kwklasplus

import android.app.NotificationManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.icecream.kwklasplus.notification.NoticeSettingsActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NoticeSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<NoticeSettingsActivity>()

    @Test fun screenAndChannelsAreIndependentOfDeadlineConsent() {
        rule.onNodeWithText("공지사항 알림 받기").assertIsDisplayed()
        val activity = rule.activity
        val manager = activity.getSystemService(NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel("notice"))
        assertNotNull(manager.getNotificationChannel("notice-updated"))
        assertFalse(activity.packageManager.getActivityInfo(activity.componentName, 0).exported)
    }
}
