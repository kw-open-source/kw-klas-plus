package com.icecream.kwklasplus.notification

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.icecream.kwklasplus.MainApplication
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme

internal fun android.content.Context.noticePermissionGranted(): Boolean {
    val manager = getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel("notice")?.importance != NotificationManager.IMPORTANCE_NONE
}

class NoticeSettingsActivity : AppCompatActivity() {
    companion object { const val ENABLE_ON_ENTRY = "enable_on_entry" }
    private var pendingEnable = false
    private var enableOnEntry = false
    private val messaging get() = (application as MainApplication).notices
    private val controller get() = messaging.controller
    private var denied by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        denied = !it || !noticePermissionGranted()
        if (!denied) controller.enable(true)
    }

    override fun onResume() {
        super.onResume()
        denied = !noticePermissionGranted() && (controller.prefs.enabled || !canRequestNotifications() || denied)
        if (pendingEnable && noticePermissionGranted()) controller.enable(true)
        pendingEnable = false
    }

    private fun enable(value: Boolean) {
        if (!value || noticePermissionGranted()) controller.enable(value)
        else if (canRequestNotifications()) {
            markNotificationRequest()
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else denied = true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pending_enable", pendingEnable)
        outState.putBoolean("enable_on_entry", enableOnEntry)
        super.onSaveInstanceState(outState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingEnable = savedInstanceState?.getBoolean("pending_enable") == true
        controller.refresh()
        enableOnEntry = savedInstanceState?.getBoolean(ENABLE_ON_ENTRY) ?: intent.getBooleanExtra(ENABLE_ON_ENTRY, false)
        setContent {
            KlasPlusTheme {
                NoticeSettingsScreen(
                    initialKeyword = intent.getStringExtra("noticeKeyword").orEmpty(),
                    controller = controller,
                    configured = messaging.configured,
                    denied = denied,
                    enable = ::enable,
                    openSettings = {
                        pendingEnable = true
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    },
                    close = ::finish,
                    onCatalogReady = {
                        if (enableOnEntry && messaging.configured) {
                            enableOnEntry = false
                            enable(true)
                        }
                    },
                )
            }
        }
    }
}
