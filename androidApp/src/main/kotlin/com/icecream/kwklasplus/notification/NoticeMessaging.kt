package com.icecream.kwklasplus.notification

import android.app.*
import android.content.Intent
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.*
import com.icecream.kwklasplus.MainApplication
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.VideoPlayerActivity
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

    fun openNotification(activity: Activity, intent: Intent): Boolean {
        if (DemoSession.active || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 ||
            intent.getStringExtra("google.message_id").isNullOrBlank()
        ) return false
        val data = listOf("v", "event", "boardId", "category", "noticeId", "title", "url", "external")
            .mapNotNull { key -> intent.getStringExtra(key)?.let { key to it } }.toMap()
        val url = NoticeLink.validate(data) ?: return false
        val inApp = NoticeLink.inApp(url, data["external"] == "true")
        val originalTask = activity.taskId
        fun open(host: Activity) {
            if (inApp) {
                val reader = PublicNoticeActivity.intent(host, url)
                if (host.isInPictureInPictureMode) {
                    // PiP에 남은 태스크를 재사용하면 공지가 강의를 덮고 재생이 종료된다.
                    if (host.taskId != originalTask) {
                        val started = runCatching {
                            host.getSystemService(ActivityManager::class.java).appTasks
                                .firstOrNull { it.taskInfo?.taskId == originalTask }
                                ?.startActivity(host, reader, null)
                        }.getOrNull()
                        if (started != null) return
                    }
                    reader.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                }
                host.startActivity(reader)
            } else host.openPublicLink(url)
        }
        val locked = AppLockManager.isAppLockEnabled(activity) && !AppLockManager.isUnlocked
        if (locked || !VideoPlayerActivity.deferNoticeUntilResume(originalTask, ::open)) open(activity)
        return true
    }

    fun foreground(activity: Activity) {
        if (DemoSession.active || (AppLockManager.isAppLockEnabled(activity) && !AppLockManager.isUnlocked)) return
        if (controller.needsSync && configured && !controller.busy) controller.resumeSync()
    }
}

class NoticeOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) (application as MainApplication).notices.openNotification(this, intent)
        finish()
    }
}

class NoticeService : FirebaseMessagingService() {
    private val notices get() = (application as MainApplication).notices

    override fun onNewToken(token: String) {
        mainExecutor.execute { notices.controller.tokenChanged() }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val messageId = message.messageId?.takeIf { it.isNotBlank() } ?: return
        val url = NoticeLink.validate(message.data) ?: return
        val content = message.notification ?: return
        mainExecutor.execute {
            if (DemoSession.active || !notices.controller.prefs.enabled) return@execute
            val channel = if (message.data["event"] == "updated") "notice-updated" else "notice"
            val launch = Intent(this, NoticeOpenActivity::class.java).apply {
                action = "$packageName.NOTICE.$messageId"
                message.data.forEach { (key, value) -> putExtra(key, value) }
                putExtra("google.message_id", messageId)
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
