package com.icecream.kwklasplus.feature.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.icecream.kwklasplus.R
import com.icecream.kwklasplus.VideoPlayerActivity
import kotlin.math.abs

internal data class LecturePlaybackMediaState(
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val isAppLockEnabled: Boolean = false,
)

class LecturePlaybackService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null
    private var defaultArtwork: Bitmap? = null
    private var currentState = LecturePlaybackMediaState()
    private var lastSyncedPositionMs = -1L
    private var lastSyncedAtElapsedMs = 0L
    private var lastSyncedPlaying: Boolean? = null
    private var lastSyncedSpeed = -1f
    private var lastSyncedDurationMs = -1L
    private var lastNotificationTitle: String? = null
    private var lastNotificationPlaying: Boolean? = null
    private var lastNotificationPrivate: Boolean? = null
    private var isForegroundStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureNotificationChannel()
        defaultArtwork = createDefaultArtwork()
        mediaSession = MediaSession(this, SESSION_TAG).apply {
            setSessionActivity(openPlayerPendingIntent())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setMediaButtonBroadcastReceiver(null)
            } else {
                @Suppress("DEPRECATION")
                setMediaButtonReceiver(null)
            }
            setCallback(mediaSessionCallback, mainHandler)
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        val state = intent?.toMediaState() ?: currentState
        applyMediaState(state, forceNotification = !isForegroundStarted)
        if (!isForegroundStarted) {
            val started = runCatching {
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    buildMediaNotification(currentState),
                    serviceType,
                )
            }.isSuccess
            if (!started) {
                stopSelf()
                return START_NOT_STICKY
            }
            isForegroundStarted = true
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!VideoPlayerActivity.hasActivePlayback()) {
            stopForegroundCompat()
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        isForegroundStarted = false
        mediaSession?.run {
            isActive = false
            setCallback(null)
            release()
        }
        mediaSession = null
        defaultArtwork = null
        stopForegroundCompat()
        super.onDestroy()
    }

    internal fun updateMediaState(state: LecturePlaybackMediaState) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            applyMediaState(state, forceNotification = false)
        } else {
            mainHandler.post { applyMediaState(state, forceNotification = false) }
        }
    }

    private fun applyMediaState(state: LecturePlaybackMediaState, forceNotification: Boolean) {
        val sanitized = state.copy(
            positionMs = state.positionMs.coerceAtLeast(0L),
            durationMs = state.durationMs.coerceAtLeast(0L),
            playbackSpeed = if (state.playbackSpeed.isFinite() && state.playbackSpeed > 0f) {
                state.playbackSpeed
            } else {
                1f
            },
        )
        currentState = sanitized
        val session = mediaSession ?: return
        val effectiveTitle = sanitized.displayTitle()

        if (lastNotificationTitle != effectiveTitle || lastSyncedDurationMs != sanitized.durationMs) {
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, effectiveTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, ARTIST_LABEL)
                .apply {
                    defaultArtwork?.let { artwork ->
                        putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                        putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, artwork)
                    }
                    if (sanitized.durationMs > 0L) {
                        putLong(MediaMetadata.METADATA_KEY_DURATION, sanitized.durationMs)
                    }
                }
                .build()
            session.setMetadata(metadata)
        }

        val now = SystemClock.elapsedRealtime()
        val expectedPositionMs = if (lastSyncedPositionMs >= 0L && lastSyncedPlaying == true) {
            lastSyncedPositionMs + ((now - lastSyncedAtElapsedMs) * lastSyncedSpeed).toLong()
        } else {
            lastSyncedPositionMs
        }
        val positionDrifted = lastSyncedPositionMs < 0L || abs(sanitized.positionMs - expectedPositionMs) >= 1_500L
        val shouldSyncPlaybackState = forceNotification ||
            lastSyncedPlaying != sanitized.isPlaying ||
            lastSyncedSpeed != sanitized.playbackSpeed ||
            lastSyncedDurationMs != sanitized.durationMs ||
            positionDrifted

        if (shouldSyncPlaybackState) {
            session.setPlaybackState(buildPlaybackState(sanitized))
            lastSyncedPositionMs = sanitized.positionMs
            lastSyncedAtElapsedMs = now
            lastSyncedPlaying = sanitized.isPlaying
            lastSyncedSpeed = sanitized.playbackSpeed
            lastSyncedDurationMs = sanitized.durationMs
        }

        val shouldNotify = forceNotification ||
            lastNotificationTitle != effectiveTitle ||
            lastNotificationPlaying != sanitized.isPlaying ||
            lastNotificationPrivate != sanitized.isAppLockEnabled

        if (shouldNotify) {
            lastNotificationTitle = effectiveTitle
            lastNotificationPlaying = sanitized.isPlaying
            lastNotificationPrivate = sanitized.isAppLockEnabled
            if (isForegroundStarted) {
                getSystemService(NotificationManager::class.java)
                    ?.notify(NOTIFICATION_ID, buildMediaNotification(sanitized))
            }
        }
    }

    private fun buildPlaybackState(state: LecturePlaybackMediaState): PlaybackState {
        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_FAST_FORWARD
        if (state.durationMs > 0L) {
            actions = actions or PlaybackState.ACTION_SEEK_TO
        }
        val playbackState = if (state.isPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }
        val speed = if (state.isPlaying) state.playbackSpeed else 0f
        return PlaybackState.Builder()
            .setActions(actions)
            .setState(playbackState, state.positionMs, speed, SystemClock.elapsedRealtime())
            .addCustomAction(
                PlaybackState.CustomAction.Builder(
                    CUSTOM_ACTION_BACKWARD_10,
                    "10초 뒤로",
                    R.drawable.baseline_replay_10_24,
                ).build(),
            )
            .addCustomAction(
                PlaybackState.CustomAction.Builder(
                    CUSTOM_ACTION_FORWARD_10,
                    "10초 앞으로",
                    R.drawable.baseline_forward_10_24,
                ).build(),
            )
            .addCustomAction(
                PlaybackState.CustomAction.Builder(
                    CUSTOM_ACTION_CLOSE,
                    "강의 종료",
                    R.drawable.baseline_close_24,
                ).build(),
            )
            .build()
    }

    private val mediaSessionCallback = object : MediaSession.Callback() {
        override fun onPlay() {
            dispatchControl(VideoPlayerActivity.CONTROL_TYPE_PLAY)
        }

        override fun onPause() {
            dispatchControl(VideoPlayerActivity.CONTROL_TYPE_PAUSE)
        }

        override fun onStop() {
            dispatchControl(VideoPlayerActivity.CONTROL_TYPE_CLOSE)
        }

        override fun onRewind() {
            dispatchControl(VideoPlayerActivity.CONTROL_TYPE_BACKWARD)
        }

        override fun onFastForward() {
            dispatchControl(VideoPlayerActivity.CONTROL_TYPE_FORWARD)
        }

        override fun onSeekTo(pos: Long) {
            val intent = Intent(VideoPlayerActivity.ACTION_MEDIA_CONTROL)
                .setPackage(packageName)
                .putExtra(VideoPlayerActivity.EXTRA_CONTROL_TYPE, VideoPlayerActivity.CONTROL_TYPE_SEEK)
                .putExtra(VideoPlayerActivity.EXTRA_SEEK_POSITION_MS, pos.coerceAtLeast(0L))
            sendBroadcast(intent)
        }

        override fun onCustomAction(action: String, extras: Bundle?) {
            when (action) {
                CUSTOM_ACTION_BACKWARD_10 -> dispatchControl(VideoPlayerActivity.CONTROL_TYPE_BACKWARD)
                CUSTOM_ACTION_FORWARD_10 -> dispatchControl(VideoPlayerActivity.CONTROL_TYPE_FORWARD)
                CUSTOM_ACTION_CLOSE -> dispatchControl(VideoPlayerActivity.CONTROL_TYPE_CLOSE)
            }
        }
    }

    private fun dispatchControl(controlType: Int) {
        val intent = Intent(VideoPlayerActivity.ACTION_MEDIA_CONTROL)
            .setPackage(packageName)
            .putExtra(VideoPlayerActivity.EXTRA_CONTROL_TYPE, controlType)
        sendBroadcast(intent)
    }

    private fun stopForegroundCompat() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "온라인 강의 재생",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "온라인 강의 미디어 컨트롤과 진도율 저장을 유지할 때 표시해요."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildMediaNotification(state: LecturePlaybackMediaState): Notification {
        val sessionToken = mediaSession?.sessionToken
        val mediaStyle = Notification.MediaStyle().apply {
            if (sessionToken != null) {
                setMediaSession(sessionToken)
            }
            setShowActionsInCompactView(0, 1, 2)
        }
        val playPauseAction = if (state.isPlaying) {
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.baseline_pause_24),
                "일시정지",
                controlPendingIntent(REQUEST_PAUSE, VideoPlayerActivity.CONTROL_TYPE_PAUSE),
            ).build()
        } else {
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.baseline_play_arrow_24),
                "재생",
                controlPendingIntent(REQUEST_PLAY, VideoPlayerActivity.CONTROL_TYPE_PLAY),
            ).build()
        }
        val backwardAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.baseline_replay_10_24),
            "10초 뒤로",
            controlPendingIntent(REQUEST_BACKWARD, VideoPlayerActivity.CONTROL_TYPE_BACKWARD),
        ).build()
        val forwardAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.baseline_forward_10_24),
            "10초 앞으로",
            controlPendingIntent(REQUEST_FORWARD, VideoPlayerActivity.CONTROL_TYPE_FORWARD),
        ).build()
        val closeAction = Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.baseline_close_24),
            "강의 종료",
            controlPendingIntent(REQUEST_CLOSE_PLAYBACK, VideoPlayerActivity.CONTROL_TYPE_CLOSE),
        ).build()

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_academic_reminder)
            .setLargeIcon(defaultArtwork)
            .setContentTitle(state.displayTitle())
            .setContentText(ARTIST_LABEL)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(openPlayerPendingIntent())
            .setStyle(mediaStyle)
            .addAction(backwardAction)
            .addAction(playPauseAction)
            .addAction(forwardAction)
            .addAction(closeAction)

        if (state.isAppLockEnabled) {
            val publicNotification = Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_academic_reminder)
                .setContentTitle(DEFAULT_TITLE)
                .setContentText(ARTIST_LABEL)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .build()
            builder.setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(publicNotification)
        } else {
            builder.setVisibility(Notification.VISIBILITY_PUBLIC)
        }
        return builder.build()
    }

    private fun openPlayerPendingIntent(): PendingIntent {
        val openPlayerIntent = Intent(this, VideoPlayerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_OPEN_PLAYER,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun controlPendingIntent(requestCode: Int, controlType: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            requestCode,
            Intent(VideoPlayerActivity.ACTION_MEDIA_CONTROL)
                .setPackage(packageName)
                .putExtra(VideoPlayerActivity.EXTRA_CONTROL_TYPE, controlType),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createDefaultArtwork(): Bitmap? = runCatching {
        val drawable = ContextCompat.getDrawable(this, R.drawable.lecture_media_artwork) ?: return null
        val bitmap = Bitmap.createBitmap(ARTWORK_SIZE_PX, ARTWORK_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, ARTWORK_SIZE_PX, ARTWORK_SIZE_PX)
        drawable.draw(canvas)
        bitmap
    }.getOrNull()

    private fun LecturePlaybackMediaState.displayTitle(): String =
        title.trim().ifEmpty { DEFAULT_TITLE }

    companion object {
        private const val SESSION_TAG = "KLASPlusLecturePlayback"
        private const val CHANNEL_ID = "lecture_playback"
        private const val NOTIFICATION_ID = 4101
        private const val REQUEST_OPEN_PLAYER = 4101
        private const val REQUEST_CLOSE_PLAYBACK = 4102
        private const val REQUEST_PLAY = 4103
        private const val REQUEST_PAUSE = 4104
        private const val REQUEST_BACKWARD = 4105
        private const val REQUEST_FORWARD = 4106
        private const val ACTION_START = "com.icecream.kwklasplus.action.LECTURE_PLAYBACK_START"
        private const val ACTION_STOP = "com.icecream.kwklasplus.action.LECTURE_PLAYBACK_STOP"
        private const val CUSTOM_ACTION_BACKWARD_10 = "com.icecream.kwklasplus.action.BACKWARD_10"
        private const val CUSTOM_ACTION_FORWARD_10 = "com.icecream.kwklasplus.action.FORWARD_10"
        private const val CUSTOM_ACTION_CLOSE = "com.icecream.kwklasplus.action.CLOSE_PLAYBACK"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_IS_PLAYING = "extra_is_playing"
        private const val EXTRA_POSITION_MS = "extra_position_ms"
        private const val EXTRA_DURATION_MS = "extra_duration_ms"
        private const val EXTRA_PLAYBACK_SPEED = "extra_playback_speed"
        private const val EXTRA_APP_LOCK_ENABLED = "extra_app_lock_enabled"
        private const val DEFAULT_TITLE = "온라인 강의"
        private const val ARTIST_LABEL = "KLAS+"
        private const val ARTWORK_SIZE_PX = 512

        @Volatile
        private var activeInstance: LecturePlaybackService? = null

        internal fun start(context: Context, state: LecturePlaybackMediaState) {
            activeInstance?.let {
                it.updateMediaState(state)
                return
            }
            val appContext = context.applicationContext
            val intent = Intent(appContext, LecturePlaybackService::class.java).apply {
                action = ACTION_START
                putMediaState(state)
            }
            runCatching {
                ContextCompat.startForegroundService(appContext, intent)
            }
        }

        internal fun update(state: LecturePlaybackMediaState) {
            activeInstance?.updateMediaState(state)
        }

        fun stop(context: Context) {
            val appContext = context.applicationContext
            runCatching {
                appContext.stopService(Intent(appContext, LecturePlaybackService::class.java))
            }
        }

        private fun Intent.putMediaState(state: LecturePlaybackMediaState) {
            putExtra(EXTRA_TITLE, state.title)
            putExtra(EXTRA_IS_PLAYING, state.isPlaying)
            putExtra(EXTRA_POSITION_MS, state.positionMs)
            putExtra(EXTRA_DURATION_MS, state.durationMs)
            putExtra(EXTRA_PLAYBACK_SPEED, state.playbackSpeed)
            putExtra(EXTRA_APP_LOCK_ENABLED, state.isAppLockEnabled)
        }

        private fun Intent.toMediaState() = LecturePlaybackMediaState(
            title = getStringExtra(EXTRA_TITLE).orEmpty(),
            isPlaying = getBooleanExtra(EXTRA_IS_PLAYING, false),
            positionMs = getLongExtra(EXTRA_POSITION_MS, 0L),
            durationMs = getLongExtra(EXTRA_DURATION_MS, 0L),
            playbackSpeed = getFloatExtra(EXTRA_PLAYBACK_SPEED, 1f),
            isAppLockEnabled = getBooleanExtra(EXTRA_APP_LOCK_ENABLED, false),
        )
    }
}
