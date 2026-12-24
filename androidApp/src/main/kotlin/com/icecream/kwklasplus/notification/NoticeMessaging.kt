package com.icecream.kwklasplus.notification

import android.app.*
import android.content.Intent
import android.net.Uri
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.*
import com.icecream.kwklasplus.MainActivity
import com.icecream.kwklasplus.MainApplication
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.notification.*
import com.icecream.kwklasplus.manager.AppLockManager

class NoticeMessaging(private val app: MainApplication) : NoticePlatform {
    private val store = app.getSharedPreferences("public_notice_v1", 0)
    private val promptKey = "setup_prompt_seen_notice"
    fun markPromptSeen() = store.edit().putBoolean(promptKey, true).apply()
    fun shouldOfferPrompt() = !DemoSession.active && configured && !controller.prefs.enabled &&
        !store.getBoolean(promptKey, false)

    val configured get() = FirebaseApp.getApps(app).isNotEmpty()
    val controller by lazy { NoticeController(this, app.dependencies.klasApiCore) }
    private var pendingUrl: String? = null

    fun install() {
        app.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
            NotificationChannel("notice", "새 공지", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel("notice-updated", "공지 수정", NotificationManager.IMPORTANCE_DEFAULT),
        ))
    }

    override fun nowSeconds() = System.currentTimeMillis() / 1000
    override fun readNotices() = store.getString("preferences", null)
    override fun saveNotices(json: String) = store.edit().putString("preferences", json).apply()
    override fun changeTopic(topic: String, subscribe: Boolean, done: (Boolean) -> Unit) {
        if (!configured) return done(false)
        val client = FirebaseMessaging.getInstance()
        if (subscribe) client.isAutoInitEnabled = true
        val task = if (subscribe) client.subscribeToTopic(topic) else client.unsubscribeFromTopic(topic)
        task.addOnCompleteListener { done(it.isSuccessful) }
    }

    fun capture(intent: Intent) {
        if (DemoSession.active || !intent.hasExtra("google.message_id")) return
        pendingUrl = NoticeLink.validate(listOf("v", "event", "boardId", "category", "noticeId", "title", "url", "external")
            .mapNotNull { key -> intent.getStringExtra(key)?.let { key to it } }.toMap())
    }

    fun foreground(activity: Activity) {
        if (DemoSession.active || (AppLockManager.isAppLockEnabled(activity) && !AppLockManager.isUnlocked)) return
        if (controller.needsSync && configured && !controller.busy) controller.resumeSync()
        val url = pendingUrl ?: return
        pendingUrl = null
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)) }
    }
}

class NoticeService : FirebaseMessagingService() {
    private val notices get() = (application as MainApplication).notices

    override fun onNewToken(token: String) {
        mainExecutor.execute { notices.controller.tokenChanged() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val url = NoticeLink.validate(message.data) ?: return
        val content = message.notification ?: return
        mainExecutor.execute {
            if (DemoSession.active || !notices.controller.prefs.enabled) return@execute
            val channel = if (message.data["event"] == "updated") "notice-updated" else "notice"
            val launch = Intent(this, MainActivity::class.java).apply {
                action = "$packageName.NOTICE.${message.messageId}"
                putExtra("google.message_id", message.messageId)
                message.data.forEach { (key, value) -> putExtra(key, value) }
            }
            val notification = Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_academic_reminder)
                .setContentTitle(content.title).setContentText(content.body)
                .setStyle(Notification.BigTextStyle().bigText(content.body))
                .setContentIntent(PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build()
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.areNotificationsEnabled()) manager.notify(content.tag ?: url, 0, notification)
        }
    }
}
