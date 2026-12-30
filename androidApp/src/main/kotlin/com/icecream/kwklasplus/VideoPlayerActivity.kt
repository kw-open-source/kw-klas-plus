package com.icecream.kwklasplus

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import com.icecream.kwklasplus.feature.player.handleLectureCopyrightNotice
import com.icecream.kwklasplus.feature.player.PipPlaybackLifecycle
import com.icecream.kwklasplus.manager.AppLockManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.PictureInPictureUiState
import android.graphics.Rect
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.gms.common.util.DeviceProperties.isTablet
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.icecream.kwklasplus.modal.SpeedBottomSheetDialog
import com.icecream.kwklasplus.core.web.JavaScriptArgument
import com.icecream.kwklasplus.core.web.LegacyWebCallback
import com.icecream.kwklasplus.core.web.LegacyWebScripts
import com.icecream.kwklasplus.core.web.OnlineContentDecodeResult
import com.icecream.kwklasplus.core.web.PlayerBridgeCodec
import com.icecream.kwklasplus.core.web.KlasWebAutomationScripts
import com.icecream.kwklasplus.core.web.PlayerPlaybackCommand
import com.icecream.kwklasplus.core.web.PlayerSeekDirection
import com.icecream.kwklasplus.core.demo.DemoPlayer
import com.icecream.kwklasplus.core.demo.DemoSession
import com.icecream.kwklasplus.core.demo.DemoPlaybackState
import com.icecream.kwklasplus.core.web.PlayerWebScripts
import com.icecream.kwklasplus.core.media.MediaMetadataResult
import com.icecream.kwklasplus.core.bridge.BridgeSurface
import com.icecream.kwklasplus.core.platform.PictureInPictureState
import com.icecream.kwklasplus.platform.web.AndroidBridgeMessageAdapter
import com.icecream.kwklasplus.platform.web.AndroidWebSurface
import com.icecream.kwklasplus.platform.web.AndroidWebSurfaceClient
import com.icecream.kwklasplus.platform.bridge.legacy.VideoLegacyBridgeCommandHandler
import com.icecream.kwklasplus.core.platform.openValidatedExternalDestination
import com.icecream.kwklasplus.core.platform.PlatformActionResult
import com.icecream.kwklasplus.feature.player.LecturePlaybackMediaState
import com.icecream.kwklasplus.feature.player.LecturePlaybackService
import com.icecream.kwklasplus.feature.player.VideoPlayerScreen
import com.icecream.kwklasplus.feature.player.VideoPlayerUiState
import com.icecream.kwklasplus.feature.player.SingleLecturePlayback
import com.icecream.kwklasplus.feature.player.LectureCertificationContinuation
import com.icecream.kwklasplus.core.web.WebScript
import com.icecream.kwklasplus.ui.theme.KlasPlusTheme
import kotlinx.coroutines.launch

internal class DeferredNotice(
    val taskId: Int,
    private val requestedAt: Long,
    val open: (android.app.Activity) -> Unit,
) {
    fun isFresh(now: Long = SystemClock.elapsedRealtime()) = now - requestedAt in 0L until 5_000L
}

class VideoPlayerActivity : AppCompatActivity() {
    private val backPressedCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            if (playbackGate.isReplacing) return
            if (fullscreenView != null && !isInPictureInPictureMode && !isPipPresentation) {
                VideoWebView.webChromeClient?.onHideCustomView()
                return
            }
            pendingLecture = null
            certificationContinuation.clear()
            lectureNavigationRevision += 1
            when {
                isViewer && !isInPictureInPictureMode -> startPIP()
                isViewer || isLockedPipPlayback -> finishActivity()
                listWebView.canGoBack() -> listWebView.goBack()
                KLASWebView.canGoBack() -> KLASWebView.goBack()
                else -> finishActivity()
            }
        }

        private fun finishActivity() {
            isEnabled = false
            onBackPressedDispatcher.onBackPressed()
            isEnabled = true
        }
    }
    var isPlaying: Boolean = false
    lateinit var KLASWebView: WebView
    lateinit var VideoWebView: WebView
    lateinit var listWebView: WebView
    lateinit var listLayout: SwipeRefreshLayout
    lateinit var KLASListLayout: LinearLayout
    lateinit var videoPlayerLayout: LinearLayout
    lateinit var subj: String
    lateinit var yearHakgi: String
    lateinit var sessionId: String
    var isViewer = false
    internal var isPlayerVisible by mutableStateOf(false)
    private var continuingPip = false
    internal val isContinuingPipPlayback: Boolean
        get() = continuingPip && isPlayerVisible && ownsPlayback() && !isFinishing

    private fun isAppLocked() = !AppLockManager.isUnlocked && AppLockManager.isAppLockEnabled(this)

    private val isLockedPipPlayback: Boolean
        get() = isContinuingPipPlayback && isAppLocked()

    internal fun canOpenLectureContent(): Boolean {
        if (!isLockedPipPlayback) return true
        // 재생 화면과 목록은 같은 Activity라서 화면을 바꿔도 onResume이 호출되지 않는다.
        if (!isInPictureInPictureMode && !isPipPresentation && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            AppLockManager.requestUnlock(this)
        }
        return false
    }

    var originVideoURL: String = ""
    var isLoadedKLASWebView = false
    internal var playerUiState by mutableStateOf(VideoPlayerUiState())
    var duration: Float = 1f
    internal var currentPositionSeconds: Float = 0f
    internal var playbackSpeed: Float = 1f
    var lastPlaytime: Float = 0f
    var isFullscreen: Boolean = false
    internal var isPipPresentation by mutableStateOf(false)
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null
    private var inlineOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    private var deferredInlineOrientation = false
    internal val certificationContinuation = LectureCertificationContinuation<WebScript>()
    private var pipSourceRect: Rect? = null
    internal var lectureNavigationRevision = 0
    private var replacementDialog: androidx.appcompat.app.AlertDialog? = null
    private var klasAlertDialog: androidx.appcompat.app.AlertDialog? = null
    private var selectedLecture: PlayerWebScripts.OnlineContentRequest? = null
    internal var hasPlaybackSession = false
    private val pipPlaybackLifecycle = PipPlaybackLifecycle()
    internal var loadedViewerRevision = -1
    private var pendingLecture: PlayerWebScripts.OnlineContentRequest? = null
    internal var stoppingPlayback = false
        private set
    private var playbackStopped: (() -> Unit)? = null
    private var playbackStopFailed: (() -> Unit)? = null
    private val stopTimeout = Runnable {
        if (stoppingPlayback) {
            val failed = playbackStopFailed
            playbackStopped = null
            disposePlayerWebViews()
            finish()
            playbackGate.release(this)
            failed?.invoke()
        }
    }
    private var playerWebViewsDisposed = false
    private val videoBridge by lazy { VideoBridgeDelegate(this) }
    private val playerBridgeCodec = PlayerBridgeCodec()
    private val bridgeMessageAdapters = mutableListOf<AndroidBridgeMessageAdapter>()
    private val webSurfaces = mutableListOf<AndroidWebSurface>()

    private var originalTaskId = -1

    companion object {
        private val playbackGate = SingleLecturePlayback<VideoPlayerActivity>()

        private val players = java.util.Collections.newSetFromMap(java.util.WeakHashMap<VideoPlayerActivity, Boolean>())
        private var lastPlayer = java.lang.ref.WeakReference<VideoPlayerActivity>(null)
        private var waitingForResume: DeferredNotice? = null

        internal data class PipTask(val current: Int, val original: Int)

        internal fun pipTask(): PipTask? = players.firstOrNull {
            !it.isDestroyed && !it.isFinishing && (it.isInPictureInPictureMode || it.isPipPresentation)
        }?.let { PipTask(it.taskId, it.originalTaskId) }

        internal fun closeForLogout() {
            cancelWaitingNotice()
            players.toList().forEach { player ->
                if (player.isInPictureInPictureMode && player.isTaskRoot) player.finishAndRemoveTask()
                else player.finish()
            }
        }

        internal fun cancelWaitingNotice() {
            waitingForResume = null
        }

        internal fun trackForeground(activity: android.app.Activity) {
            val player = activity as? VideoPlayerActivity
            lastPlayer = java.lang.ref.WeakReference(player)
            val notice = waitingForResume ?: return
            if (!notice.isFresh()) return cancelWaitingNotice()
            if (activity.taskId != notice.taskId) return
            waitingForResume = null
            if (player != null) player.pendingNotice = notice else notice.open(activity)
        }

        internal fun deferNoticeUntilResume(task: Int, open: (android.app.Activity) -> Unit): Boolean {
            val player = playbackGate.owner ?: return false
            if (player.taskId != task || !player.ownsPlayback() || !player.isPlaying || !player.isPlayerVisible ||
                player.isFinishing || player.isDestroyed || player.isPipPresentation || player.isInPictureInPictureMode ||
                !player.lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED) || lastPlayer.get() !== player
            ) return false
            waitingForResume = DeferredNotice(task, SystemClock.elapsedRealtime(), open)
            return true
        }

        internal fun hasActivePlayback(): Boolean {
            val owner = playbackGate.owner ?: return false
            return !owner.isDestroyed && !owner.isFinishing && !owner.playerWebViewsDisposed &&
                !owner.stoppingPlayback && owner.isPlayerVisible
        }

        private const val REQUEST_PLAY = 0
        private const val REQUEST_PAUSE = 1
        private const val REQUEST_FORWARD = 2
        private const val REQUEST_BACKWARD = 3
        internal const val ACTION_MEDIA_CONTROL = "media_control"
        internal const val EXTRA_CONTROL_TYPE = "control_type"
        internal const val EXTRA_SEEK_POSITION_MS = "seek_position_ms"
        internal const val CONTROL_TYPE_PLAY = 0
        internal const val CONTROL_TYPE_PAUSE = 1
        internal const val CONTROL_TYPE_FORWARD = 2
        internal const val CONTROL_TYPE_BACKWARD = 3
        internal const val CONTROL_TYPE_CLOSE = 4
        internal const val CONTROL_TYPE_SEEK = 5
    }

    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        originalTaskId = taskId
        players.add(this)
        onBackPressedDispatcher.addCallback(this, backPressedCallback)
        val intentFilter = IntentFilter(ACTION_MEDIA_CONTROL).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        registerReceiver(MediaControlReceiver, intentFilter, Context.RECEIVER_NOT_EXPORTED)

        lockPortraitOnPhone()

        subj = intent.getStringExtra(IntentExtras.SUBJECT).toString()
        yearHakgi = intent.getStringExtra(IntentExtras.YEAR_HAKGI).toString()
        sessionId = intent.getStringExtra(IntentExtras.SESSION_ID).toString()

        listWebView = BackgroundWebView(this)
        KLASWebView = BackgroundWebView(this)
        VideoWebView = BackgroundWebView(this)
        listLayout = SwipeRefreshLayout(this).apply {
            addView(
                listWebView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        KLASListLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(
                KLASWebView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        videoPlayerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
            addView(
                VideoWebView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
        }
        val webContainer = FrameLayout(this).apply {
            addView(listLayout, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            addView(KLASListLayout, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            addView(videoPlayerLayout, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        }
        setContent {
            KlasPlusTheme {
                VideoPlayerScreen(
                    webContainer = webContainer,
                    state = playerUiState,
                    isPlayerVisible = isPlayerVisible,
                    isPictureInPicture = isPipPresentation,
                    onSeek = { progress -> seekToProgress(progress) },
                    onPlayPauseClick = { pressKey(KeyEvent.KEYCODE_SPACE) },
                    onBackwardClick = { pressKey(KeyEvent.KEYCODE_DPAD_LEFT) },
                    onForwardClick = { pressKey(KeyEvent.KEYCODE_DPAD_RIGHT) },
                    onMuteClick = {
                        val muted = !playerUiState.isMuted
                        playerUiState = playerUiState.copy(isMuted = muted)
                        pressKey(KeyEvent.KEYCODE_M)
                    },
                    onFullscreenClick = {
                        pressKey(KeyEvent.KEYCODE_F)
                        showController()
                    },
                    onPictureInPictureClick = ::startPIP,
                    onSpeedClick = ::openSpeedSelector,
                    onCloseClick = ::confirmClose,
                    onLectureTimeClick = ::seekToLastPlaytime,
                )
            }
        }
        val listSurface = AndroidWebSurface(listWebView).also(webSurfaces::add)
        val klasSurface = AndroidWebSurface(KLASWebView).also(webSurfaces::add)
        val videoSurface = AndroidWebSurface(VideoWebView).also(webSurfaces::add)
        val bridgeDelegate = videoBridge

        listWebView.configureAppWebView(
            allowFileAccess = false,
            allowContentAccess = false,
            javaScriptCanOpenWindowsAutomatically = true,
            disableScrollBars = false
        )
        bridgeMessageAdapters += createBridgeMessageAdapter(listWebView, bridgeDelegate)

        KLASWebView.configureAppWebView(
            allowFileAccess = false,
            allowContentAccess = false,
            javaScriptCanOpenWindowsAutomatically = true,
            disableScrollBars = false
        )
        bridgeMessageAdapters += createBridgeMessageAdapter(KLASWebView, bridgeDelegate)

        VideoWebView.configureAppWebView(
            allowFileAccess = false,
            allowContentAccess = false,
            javaScriptCanOpenWindowsAutomatically = true,
            disableScrollBars = false,
            mediaPlaybackRequiresUserGesture = false
        )
        bridgeMessageAdapters += createBridgeMessageAdapter(VideoWebView, bridgeDelegate)
        VideoWebView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePipActions() }
        listLayout.setOnRefreshListener {
            listWebView.reload()
            listLayout.isRefreshing = false
        }

        var isScriptExecuted = false

        listWebView.webViewClient = AndroidWebSurfaceClient(listSurface)

        KLASWebView.webViewClient = object : AndroidWebSurfaceClient(klasSurface, allowSchoolContent = true) {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                lectureNavigationRevision += 1
                if (url?.contains("/viewer/") == true || url?.contains("Login") == true) certificationContinuation.clear()
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                KLASWebView.executeWebScript(KlasWebAutomationScripts.styleOnlineContentsPage())

                listLayout.isRefreshing = false

                if (!isScriptExecuted) {
                    KLASWebView.executeWebScript(LegacyWebScripts.setLocalStorage("selectYearhakgi", yearHakgi))
                    KLASWebView.executeWebScript(LegacyWebScripts.setLocalStorage("selectSubj", subj))
                    KLASWebView.reload()
                    isScriptExecuted = true
                } else {
                    isLoadedKLASWebView = true
                }

                if (!url.contains("/OnlineCntntsStdPage") && !url.contains("Certi")) {
                    isViewer = true
                    KLASWebView.executeWebScript(KlasWebAutomationScripts.styleViewerPage())
                    KLASWebView.executeWebScript(KlasWebAutomationScripts.monitorLectureProgress())
                    KLASWebView.executeWebScript(KlasWebAutomationScripts.reportViewerVideoUrl())
                } else if (url.contains("/OnlineCntntsStdPage")) {
                    if (isLockedPipPlayback) return
                    isViewer = false
                    isPlayerVisible = false
                    pendingLecture?.let { request ->
                        pendingLecture = null
                        executeLectureRequest(request)
                    }
                }
            }
        }
        listWebView.loadUrl(AppUrls.ONLINE_LECTURE)
        if (!DemoSession.active) KLASWebView.loadUrl(AppUrls.KLAS_ONLINE_CONTENTS)

        KLASWebView.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                if (view !== KLASWebView || url?.isTrustedKlasContentUrl() != true ||
                    Uri.parse(url).host != "klas.kw.ac.kr"
                ) return false
                if (handleLectureCopyrightNotice(url, message, result)) return true
                val script = certificationContinuation.onAlert(message.orEmpty())
                val page = KLASWebView.url
                val revision = lectureNavigationRevision
                if (isInPictureInPictureMode || isPipPresentation) {
                    result?.confirm()
                    if (!message.isNullOrBlank()) {
                        Toast.makeText(this@VideoPlayerActivity, message, Toast.LENGTH_SHORT).show()
                    }
                    if (script != null) {
                        KLASWebView.postDelayed({
                            if (!isFinishing && !isDestroyed && lectureNavigationRevision == revision &&
                                KLASWebView.url == page && !isPlayerVisible
                            ) KLASWebView.executeWebScript(script)
                        }, 250)
                    }
                    return true
                }
                klasAlertDialog?.dismiss()
                var completed = false
                klasAlertDialog = MaterialAlertDialogBuilder(this@VideoPlayerActivity)
                    .setTitle("안내")
                    .setMessage(message)
                    .setPositiveButton("확인") { _, _ ->
                        completed = true
                        result?.confirm()
                        if (script != null) {
                            // 학교 자체 이동을 우선하고, 같은 문서에 남았을 때만 이어서 실행한다.
                            KLASWebView.postDelayed({
                                if (!isFinishing && !isDestroyed && lectureNavigationRevision == revision &&
                                    KLASWebView.url == page && !isPlayerVisible
                                ) KLASWebView.executeWebScript(script)
                            }, 250)
                        }
                    }
                    .setOnDismissListener {
                        if (!completed) result?.confirm()
                        klasAlertDialog = null
                    }
                    .setCancelable(false)
                    .show()
                return true
            }
        }

        listWebView.webChromeClient = object : WebChromeClient() {
            override fun onCloseWindow(window: WebView?) {
                super.onCloseWindow(window)
                finish()
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                if (handleLectureCopyrightNotice(url, message, result)) return true
                runOnUiThread {
                    val builder = MaterialAlertDialogBuilder(this@VideoPlayerActivity)
                    builder.setTitle("안내")
                        .setMessage(message)
                        .setPositiveButton("확인") { dialog, id ->
                            result?.confirm()
                        }
                        .setCancelable(false)
                        .show()
                }
                return true
            }

        }

        VideoWebView.webViewClient = object : AndroidWebSurfaceClient(videoSurface, allowSchoolContent = true) {
            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (url == "about:blank" && stoppingPlayback) {
                    VideoWebView.removeCallbacks(stopTimeout)
                    val completion = playbackStopped
                    playbackStopped = null
                    playbackStopFailed = null
                    completion?.invoke()
                    return
                }
                if (stoppingPlayback || (!url.isTrustedKlasContentUrl() && !(DemoSession.active && DemoPlayer.isPlayerUrl(url)))) return
                VideoWebView.executeWebScript(if (DemoSession.active) {
                    DemoPlayer.installController()
                } else PlayerWebScripts.monitorStateWhenReady())
                hideController()
            }
        }

        VideoWebView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (fullscreenView != null || view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                fullscreenView = view
                inlineOrientation = requestedOrientation
                fullscreenCallback = callback
                (window.decorView as FrameLayout).addView(
                    view, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT,
                    ),
                )
                setFullscreenBars(true)
                if (!isInPictureInPictureMode && !isPipPresentation) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePipActions() }
            }

            override fun onHideCustomView() {
                val view = fullscreenView ?: return
                fullscreenView = null
                (window.decorView as FrameLayout).removeView(view)
                val callback = fullscreenCallback
                fullscreenCallback = null
                if (isInPictureInPictureMode || isPipPresentation) {
                    deferredInlineOrientation = true
                } else {
                    setFullscreenBars(false)
                    requestedOrientation = inlineOrientation
                }
                callback?.onCustomViewHidden()
                updatePipActions()
            }

            override fun onCloseWindow(window: WebView?) {
                super.onCloseWindow(window)
                finish()
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?
            ): Boolean {
                if (handleLectureCopyrightNotice(url, message, result)) return true
                runOnUiThread {
                    val builder = MaterialAlertDialogBuilder(this@VideoPlayerActivity)
                    builder.setTitle("안내")
                        .setMessage(message)
                        .setPositiveButton("확인") { dialog, id ->
                            result?.confirm()
                        }
                        .setCancelable(false)
                        .show()
                }
                return true
            }

        }
    }

    internal fun selectLecture(request: PlayerWebScripts.OnlineContentRequest) {
        if (playbackGate.owner === this && selectedLecture?.let { lectureIdentity(it) } == lectureIdentity(request) &&
            !stoppingPlayback
        ) {
            if (originVideoURL.isEmpty()) return
            isPlayerVisible = true
            showPlayerSurface(keepKlasActive = true)
            syncPlaybackService()
            return
        }
        withSinglePlayback {
            continuingPip = false
            selectedLecture = request
            originVideoURL = ""
            hasPlaybackSession = false
            loadedViewerRevision = -1
            isPlaying = false
            currentPositionSeconds = 0f
            playbackSpeed = 1f
            playerUiState = VideoPlayerUiState()
            lastPlaytime = 0f
            isPlayerVisible = false
            showKlasSurface()
            syncPlaybackService()
            updatePipActions()
            if (KLASWebView.url?.contains("/OnlineCntntsStdPage") != true || isViewer) {
                pendingLecture = request
                isLoadedKLASWebView = false
                KLASWebView.loadUrl(AppUrls.KLAS_ONLINE_CONTENTS)
            } else {
                executeLectureRequest(request)
            }
        }
    }

    private fun lectureIdentity(request: PlayerWebScripts.OnlineContentRequest) = listOf(
        request.subjectId, request.year, request.semester, request.classNumber,
        request.module, request.lesson, request.objectId,
        request.weekNumber.toString(), request.weeklySequence.toString(),
    )

    private fun executeLectureRequest(request: PlayerWebScripts.OnlineContentRequest) {
        if (playbackGate.owner !== this || isFinishing || isDestroyed) return
        lectureNavigationRevision += 1
        certificationContinuation.begin(PlayerWebScripts.openOnlineContentViewer(request))
        KLASWebView.executeWebScript(PlayerWebScripts.openOnlineContent(request))
    }

    internal fun ownsPlayback() = playbackGate.owner === this && !stoppingPlayback

    internal fun onPlayerReady(durationSeconds: Float) {
        if (!ownsPlayback()) return
        if (durationSeconds > 0 && durationSeconds.isFinite()) hasPlaybackSession = true
    }

    internal fun withSinglePlayback(onAccepted: () -> Unit) {
        if (isFinishing || isDestroyed || replacementDialog?.isShowing == true || playbackGate.isReplacing) return
        val previous = playbackGate.owner
        val replace = {
            if (playbackGate.owner !== previous) {
                VideoWebView.post { withSinglePlayback(onAccepted) }
            } else if (!isFinishing && !isDestroyed && playbackGate.begin(this, previous)) {
                val start = {
                    if (!isFinishing && !isDestroyed && playbackGate.complete(this)) {
                        stoppingPlayback = false
                        onAccepted()
                    } else {
                        playbackGate.cancel(this)
                    }
                }
                if (previous != null && !previous.playerWebViewsDisposed) {
                    previous.stopForReplacement(
                        onFailed = {
                            playbackGate.cancel(this)
                            Toast.makeText(this, "강의 전환에 실패했습니다. 강의를 다시 선택해주세요.", Toast.LENGTH_SHORT).show()
                        },
                        onStopped = {
                            if (previous !== this) {
                                previous.disposePlayerWebViews()
                                previous.finish()
                            }
                            start()
                        },
                    )
                } else {
                    start()
                }
            }
        }
        if (previous == null || !previous.hasPlaybackSession) {
            replace()
            return
        }
        replacementDialog = MaterialAlertDialogBuilder(this)
            .setTitle("강의 전환")
            .setMessage("지금 재생 중인 강의를 종료하고 선택한 강의를 재생할까요?")
            .setPositiveButton("종료하고 재생") { _, _ -> replace() }
            .setNegativeButton("취소", null)
            .setOnDismissListener { replacementDialog = null }
            .show()
    }

    private fun stopForReplacement(onFailed: () -> Unit, onStopped: () -> Unit) {
        stoppingPlayback = true
        certificationContinuation.clear()
        pendingLecture = null
        lectureNavigationRevision += 1
        isPlayerVisible = false
        syncPlaybackService()
        updatePipActions()
        playbackStopped = onStopped
        playbackStopFailed = onFailed
        VideoWebView.executeWebScript(PlayerWebScripts.playback(PlayerPlaybackCommand.PAUSE))
        VideoWebView.stopLoading()
        VideoWebView.loadUrl("about:blank")
        VideoWebView.postDelayed(stopTimeout, 3_000)
    }

    private fun disposePlayerWebViews() {
        if (playerWebViewsDisposed) return
        playerWebViewsDisposed = true
        hasPlaybackSession = false
        stopPlaybackServiceIfOwned()
        (KLASWebView as? BackgroundWebView)?.keepVisibleInBackground = false
        klasAlertDialog?.dismiss()
        certificationContinuation.clear()
        pendingLecture = null
        playbackStopped = null
        playbackStopFailed = null
        VideoWebView.removeCallbacks(stopTimeout)
        webSurfaces.forEach(AndroidWebSurface::dispose)
        webSurfaces.clear()
        bridgeMessageAdapters.forEach(AndroidBridgeMessageAdapter::dispose)
        bridgeMessageAdapters.clear()
        listOf(listWebView, KLASWebView, VideoWebView).forEach { view ->
            view.destroyOwnedWebView()
        }
    }

    private fun seekToProgress(progress: Float) {
        val seconds = progress * duration
        if (seconds.isFinite() && seconds >= 0f) {
            VideoWebView.executeWebScript(PlayerWebScripts.seekTo(seconds.toDouble()))
        }
    }

    private fun seekToLastPlaytime() {
        if (lastPlaytime.isFinite() && lastPlaytime >= 0f) {
            VideoWebView.executeWebScript(PlayerWebScripts.seekTo(lastPlaytime.toDouble()))
        }
    }

    private fun openSpeedSelector() {
        SpeedBottomSheetDialog().apply {
            setSpeedSelectionListener(object : SpeedBottomSheetDialog.SpeedSelectionListener {
                override fun onSpeedSelected(speed: Double) {
                    playbackSpeed = speed.toFloat()
                    playerUiState = playerUiState.copy(speedText = "${speed}x")
                    VideoWebView.executeWebScript(PlayerWebScripts.changePlaybackRate(speed))
                    updatePlaybackMediaControls()
                }
            })
        }.show(supportFragmentManager, SpeedBottomSheetDialog.TAG)
    }

    private fun confirmClose() {
        MaterialAlertDialogBuilder(this)
            .setTitle("강의 종료")
            .setMessage("정말 강의 수강을 종료할까요?")
            .setPositiveButton("확인") { _, _ -> finish() }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun pressKey(keyCode: Int) {
        if (DemoSession.active) {
            val script = when (keyCode) {
                KeyEvent.KEYCODE_SPACE -> PlayerWebScripts.playback(if (isPlaying) PlayerPlaybackCommand.PAUSE else PlayerPlaybackCommand.PLAY)
                KeyEvent.KEYCODE_DPAD_LEFT -> PlayerWebScripts.move(PlayerSeekDirection.BACKWARD)
                KeyEvent.KEYCODE_DPAD_RIGHT -> PlayerWebScripts.move(PlayerSeekDirection.FORWARD)
                KeyEvent.KEYCODE_M -> PlayerWebScripts.mute(!playerUiState.isMuted)
                KeyEvent.KEYCODE_F -> if (isFullscreen) PlayerWebScripts.closeFullScreenIfAvailable() else PlayerWebScripts.openFullScreenIfAvailable()
                else -> return
            }
            VideoWebView.executeWebScript(script)
            return
        }
        val eventTime = SystemClock.uptimeMillis()
        VideoWebView.dispatchKeyEvent(
            KeyEvent(
                eventTime,
                eventTime,
                KeyEvent.ACTION_DOWN,
                keyCode,
                0
            )
        )
        VideoWebView.dispatchKeyEvent(
            KeyEvent(
                eventTime,
                eventTime,
                KeyEvent.ACTION_UP,
                keyCode,
                0
            )
        )
    }

    private fun startPIP() {
        requestPip(showFailure = true)
    }

    private fun requestPip(showFailure: Boolean): Boolean {
        if (!isPlayerVisible) return false
        if (
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            !isInPictureInPictureMode
        ) {
            capturePipSourceRect()
            hideController()

            val actions = listOf(
                RemoteAction(
                    Icon.createWithResource(this, R.drawable.baseline_replay_10_24),
                    "Backward",
                    "Backward",
                    PendingIntent.getBroadcast(
                        this,
                        REQUEST_BACKWARD,
                        Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(
                            EXTRA_CONTROL_TYPE,
                            CONTROL_TYPE_BACKWARD
                        ),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                ),
                RemoteAction(
                    Icon.createWithResource(
                        this,
                        if (isPlaying) R.drawable.baseline_pause_24 else R.drawable.baseline_play_arrow_24
                    ),
                    if (isPlaying) "Pause" else "Play",
                    if (isPlaying) "Pause" else "Play",
                    PendingIntent.getBroadcast(
                        this,
                        if (isPlaying) REQUEST_PAUSE else REQUEST_PLAY,
                        Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(
                            EXTRA_CONTROL_TYPE,
                            if (isPlaying) CONTROL_TYPE_PAUSE else CONTROL_TYPE_PLAY
                        ),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                ),
                RemoteAction(
                    Icon.createWithResource(this, R.drawable.baseline_forward_10_24),
                    "Forward",
                    "Forward",
                    PendingIntent.getBroadcast(
                        this,
                        REQUEST_FORWARD,
                        Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(
                            EXTRA_CONTROL_TYPE,
                            CONTROL_TYPE_FORWARD
                        ),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
            )

            val result = appDependencies.pictureInPicture(this).enterNow(pictureInPictureState(), actions, pipSourceRect, closePipAction())
            if (result is PlatformActionResult.Success) return true
            isPipPresentation = false
            if (fullscreenView != null) showController()
            if (showFailure) Toast.makeText(this, "PIP를 시작하지 못했습니다. 다시 시도해주세요.", Toast.LENGTH_SHORT).show()
        }
        return false
    }

    private fun capturePipSourceRect() {
        if (isInPictureInPictureMode || isPipPresentation || !isPlayerVisible) return
        val bounds = Rect()
        if ((fullscreenView ?: VideoWebView).getGlobalVisibleRect(bounds) && !bounds.isEmpty) {
            pipSourceRect = bounds
        }
    }

    private fun setFullscreenBars(fullscreen: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) hide(WindowInsetsCompat.Type.systemBars())
            else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun updatePipActions() {
        if (isFinishing || isDestroyed || playerWebViewsDisposed) return
        capturePipSourceRect()
        val actions = listOf(
            RemoteAction(
                Icon.createWithResource(this, R.drawable.baseline_replay_10_24),
                "Backward",
                "Backward",
                PendingIntent.getBroadcast(
                    this,
                    REQUEST_BACKWARD,
                    Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(
                        EXTRA_CONTROL_TYPE,
                        CONTROL_TYPE_BACKWARD
                    ),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            ),
            RemoteAction(
                Icon.createWithResource(
                    this,
                    if (isPlaying) R.drawable.baseline_pause_24 else R.drawable.baseline_play_arrow_24
                ),
                if (isPlaying) "Pause" else "Play",
                if (isPlaying) "Pause" else "Play",
                PendingIntent.getBroadcast(
                    this,
                    if (isPlaying) REQUEST_PAUSE else REQUEST_PLAY,
                    Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(
                        EXTRA_CONTROL_TYPE,
                        if (isPlaying) CONTROL_TYPE_PAUSE else CONTROL_TYPE_PLAY
                    ),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            ),
            RemoteAction(
                Icon.createWithResource(this, R.drawable.baseline_forward_10_24),
                "Forward",
                "Forward",
                PendingIntent.getBroadcast(
                    this,
                    REQUEST_FORWARD,
                    Intent(ACTION_MEDIA_CONTROL).setPackage(packageName).putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_FORWARD),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        )

        appDependencies.pictureInPicture(this).update(
            state = pictureInPictureState(),
            actions = actions,
            autoEnterEnabled = isPlayerVisible && isPlaying,
            sourceRectHint = pipSourceRect,
            closeAction = closePipAction(),
        )
    }

    private fun closePipAction() = RemoteAction(
        Icon.createWithResource(this, R.drawable.baseline_close_24),
        "강의 종료",
        "강의 종료",
        PendingIntent.getBroadcast(
            this, CONTROL_TYPE_CLOSE,
            Intent(ACTION_MEDIA_CONTROL).setPackage(packageName)
                .putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_CLOSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )

    internal fun showPlayerSurface(keepKlasActive: Boolean) {
        (KLASWebView as? BackgroundWebView)?.keepVisibleInBackground = keepKlasActive
        videoPlayerLayout.visibility = View.VISIBLE
        listLayout.visibility = View.GONE
        if (keepKlasActive) {
            // KLAS 원본 뷰어를 GONE으로 숨기면 Chromium이 hidden 상태로 취급해 진도 타이머를 스로틀링한다.
            KLASListLayout.visibility = View.VISIBLE
            KLASListLayout.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        } else {
            KLASListLayout.visibility = View.GONE
            KLASListLayout.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    internal fun showKlasSurface() {
        (KLASWebView as? BackgroundWebView)?.keepVisibleInBackground = false
        videoPlayerLayout.visibility = View.GONE
        listLayout.visibility = View.GONE
        KLASListLayout.visibility = View.VISIBLE
        KLASListLayout.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }

    internal fun syncPlaybackService() {
        if (DemoSession.active) return
        val shouldRun = ownsPlayback() && isPlayerVisible && !stoppingPlayback &&
            !playerWebViewsDisposed && !isFinishing && !isDestroyed
        if (shouldRun) {
            val state = buildPlaybackMediaState()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                LecturePlaybackService.start(this, state)
            } else {
                LecturePlaybackService.update(state)
            }
        } else {
            stopPlaybackServiceIfOwned()
        }
    }

    internal fun updatePlaybackMediaControls() {
        if (DemoSession.active || !ownsPlayback() || !isPlayerVisible || stoppingPlayback || playerWebViewsDisposed) return
        LecturePlaybackService.update(buildPlaybackMediaState())
    }

    private fun buildPlaybackMediaState(): LecturePlaybackMediaState {
        val durationSeconds = if (duration.isFinite() && duration > 0f) duration else 0f
        val positionSeconds = if (currentPositionSeconds.isFinite() && currentPositionSeconds >= 0f) {
            currentPositionSeconds
        } else {
            0f
        }
        return LecturePlaybackMediaState(
            title = playerUiState.lectureName,
            isPlaying = isPlaying,
            positionMs = (positionSeconds * 1000f).toLong(),
            durationMs = (durationSeconds * 1000f).toLong(),
            playbackSpeed = playbackSpeed,
            isAppLockEnabled = AppLockManager.isAppLockEnabled(this),
        )
    }

    private fun stopPlaybackServiceIfOwned() {
        if (playbackGate.owner == null || playbackGate.owner === this) {
            LecturePlaybackService.stop(this)
        }
    }

    internal fun closePlaybackFromPip() {
        if (playerWebViewsDisposed) return
        stoppingPlayback = true
        isPlaying = false
        isPlayerVisible = false
        playbackGate.release(this)
        stopPlaybackServiceIfOwned()
        disposePlayerWebViews()
        finish()
    }

    private fun pictureInPictureState() = PictureInPictureState(
        isPlaying = isPlaying,
        aspectRatioWidth = 16,
        aspectRatioHeight = 9,
    )

    private val MediaControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!ownsPlayback() || playerWebViewsDisposed) return
            when (intent.getIntExtra(EXTRA_CONTROL_TYPE, 0)) {
                CONTROL_TYPE_CLOSE -> closePlaybackFromPip()
                CONTROL_TYPE_PLAY -> {
                    if (!isPlaying) {
                        if (!DemoSession.active && !hasWindowFocus()) {
                            VideoWebView.executeWebScript(PlayerWebScripts.playback(PlayerPlaybackCommand.PLAY))
                        } else {
                            pressKey(KeyEvent.KEYCODE_SPACE)
                        }
                    }
                }

                CONTROL_TYPE_PAUSE -> {
                    if (isPlaying) {
                        if (!DemoSession.active && !hasWindowFocus()) {
                            VideoWebView.executeWebScript(PlayerWebScripts.playback(PlayerPlaybackCommand.PAUSE))
                        } else {
                            pressKey(KeyEvent.KEYCODE_SPACE)
                        }
                    }
                }

                CONTROL_TYPE_FORWARD -> {
                    if (!DemoSession.active && !hasWindowFocus()) {
                        VideoWebView.executeWebScript(PlayerWebScripts.move(PlayerSeekDirection.FORWARD))
                    } else {
                        pressKey(KeyEvent.KEYCODE_DPAD_RIGHT)
                    }
                }

                CONTROL_TYPE_BACKWARD -> {
                    if (!DemoSession.active && !hasWindowFocus()) {
                        VideoWebView.executeWebScript(PlayerWebScripts.move(PlayerSeekDirection.BACKWARD))
                    } else {
                        pressKey(KeyEvent.KEYCODE_DPAD_LEFT)
                    }
                }

                CONTROL_TYPE_SEEK -> {
                    val positionMs = intent.getLongExtra(EXTRA_SEEK_POSITION_MS, -1L)
                    if (positionMs >= 0L) {
                        val seconds = positionMs / 1000.0
                        if (seconds.isFinite()) {
                            VideoWebView.executeWebScript(PlayerWebScripts.seekTo(seconds))
                        }
                    }
                }
            }
        }
    }

    fun hideController() {
        if (playerWebViewsDisposed) return
        VideoWebView.executeWebScript(PlayerWebScripts.setControllerVisible(false))
    }

    fun showController() {
        if (playerWebViewsDisposed) return
        VideoWebView.executeWebScript(PlayerWebScripts.setControllerVisible(true))
    }

    private var pendingNotice: DeferredNotice? = null
    private val noticeFallback = Runnable { openPendingNotice() }

    private fun openPendingNotice() {
        val notice = pendingNotice ?: return
        pendingNotice = null
        window.decorView.removeCallbacks(noticeFallback)
        if (notice.isFresh()) notice.open(this)
    }

    override fun onPostResume() {
        super.onPostResume()
        resumePendingNotice { requestPip(showFailure = false) }
    }

    internal fun resumePendingNotice(enterPip: () -> Boolean) {
        val notice = pendingNotice ?: return
        if (!notice.isFresh()) {
            pendingNotice = null
            return
        }
        if (!isPlaying || !ownsPlayback() || isInPictureInPictureMode) return openPendingNotice()
        if (!enterPip()) return openPendingNotice()
        // 진입 요청은 수락됐지만 전환 완료 콜백이 오지 않는 경우에만 대비한다.
        window.decorView.postDelayed(noticeFallback, 1000)
    }

    override fun onResume() {
        super.onResume()
        pipPlaybackLifecycle.onResumed(isInPictureInPictureMode)
        if (!isInPictureInPictureMode) {
            restorePlayerAfterPictureInPicture()
        }
    }

    override fun onStop() {
        if (!isInPictureInPictureMode) continuingPip = false
        pendingNotice = null
        window.decorView.removeCallbacks(noticeFallback)
        super.onStop()
        if (pipPlaybackLifecycle.shouldCloseOnStop(
                interactive = getSystemService(PowerManager::class.java).isInteractive,
                locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked,
                changingConfiguration = isChangingConfigurations,
            )) closePlaybackFromPip()
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pipPlaybackLifecycle.onPipModeChanged(isInPictureInPictureMode)
        if (!isInPictureInPictureMode) {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) restorePlayerAfterPictureInPicture()
        } else {
            continuingPip = isPlayerVisible && ownsPlayback() && (continuingPip || !isAppLocked())
            AppLockManager.lockAfterBackground(this)
            isPipPresentation = true
            hideController()
            updatePipActions()
            if (pendingNotice != null) window.decorView.post { openPendingNotice() }
        }
    }

    private fun restorePlayerAfterPictureInPicture() {
        if (!isPipPresentation || playerWebViewsDisposed || isFinishing) return
        isPipPresentation = false
        if (deferredInlineOrientation) {
            deferredInlineOrientation = false
            requestedOrientation = inlineOrientation
        }
        setFullscreenBars(fullscreenView != null)
        if (fullscreenView != null) showController() else hideController()
        VideoWebView.post { updatePipActions() }
    }

    override fun onPictureInPictureUiStateChanged(pipState: PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= 35 && pipState.isTransitioningToPip) {
            capturePipSourceRect()
            isPipPresentation = true
            hideController()
        }
    }

    override fun onDestroy() {
        players.remove(this)
        videoBridge.dispose()
        window.decorView.removeCallbacks(noticeFallback)
        pendingNotice = null
        replacementDialog?.dismiss()
        val completion = playbackStopped
        playbackGate.release(this)
        stopPlaybackServiceIfOwned()
        disposePlayerWebViews()
        completion?.invoke()
        unregisterReceiver(MediaControlReceiver)
        super.onDestroy()
    }

    private fun createBridgeMessageAdapter(
        webView: WebView,
        bridgeDelegate: VideoBridgeDelegate,
    ) = AndroidBridgeMessageAdapter(
        webView,
        BridgeSurface.VIDEO,
        lifecycleScope,
        VideoLegacyBridgeCommandHandler(bridgeDelegate),
    ).also { it.install() }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!isPlayerVisible || !isPlaying || isInPictureInPictureMode) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            updatePipActions()
        } else {
            requestPip(showFailure = false)
        }
    }

}

class VideoBridgeDelegate(
    private val videoPlayerActivity: VideoPlayerActivity,
    private val loadDemoPlayer: (String) -> Unit = { videoPlayerActivity.VideoWebView.loadUrl(it) },
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun dispose() = mainHandler.removeCallbacksAndMessages(null)

    private val playerBridgeCodec = PlayerBridgeCodec()

    fun completePageLoad() {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            videoPlayerActivity.listWebView.executeWebScript(
                LegacyWebScripts.call(
                    LegacyWebCallback.RECEIVE_DATA,
                    JavaScriptArgument.Text(videoPlayerActivity.sessionId),
                    JavaScriptArgument.Text(videoPlayerActivity.subj),
                    JavaScriptArgument.Text(videoPlayerActivity.yearHakgi),
                ),
            )
        }
    }

    fun openExternalLink(url: String) {
        videoPlayerActivity.openValidatedExternalDestination(url)
    }

    fun openInKLAS() {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (!videoPlayerActivity.canOpenLectureContent()) return@post
            videoPlayerActivity.isPlayerVisible = false
            videoPlayerActivity.updatePipActions()
            videoPlayerActivity.showKlasSurface()
            videoPlayerActivity.syncPlaybackService()
        }
    }

    fun requestOnlineLecture(jsonData: String) {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (!videoPlayerActivity.canOpenLectureContent()) return@post
            if (DemoSession.active) {
                videoPlayerActivity.withSinglePlayback {
                    videoPlayerActivity.isPlaying = false
                    videoPlayerActivity.hasPlaybackSession = false
                    videoPlayerActivity.playerUiState = VideoPlayerUiState()
                    videoPlayerActivity.lastPlaytime = DemoPlaybackState.position.toFloat()
                    loadDemoPlayer(DemoPlayer.URL + "?start=" + DemoPlaybackState.position)
                    videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(lectureName = "프로그래밍 시작하기 · 데모")
                    videoPlayerActivity.isPlayerVisible = true
                    videoPlayerActivity.showPlayerSurface(keepKlasActive = false)
                }
                return@post
            }
            val decoded = playerBridgeCodec.decodeOnlineContent(jsonData)
            if (decoded !is OnlineContentDecodeResult.Success) {
                MaterialAlertDialogBuilder(videoPlayerActivity)
                    .setTitle("안내")
                    .setMessage("강의를 불러오는 중 오류가 발생했습니다.")
                    .setPositiveButton("확인") { dialog, _ -> dialog.dismiss() }
                    .show()
                return@post
            }
            if (!videoPlayerActivity.isLoadedKLASWebView) {
                Toast.makeText(
                    videoPlayerActivity,
                    "아직 강의 정보를 불러오는 중이에요. 몇 초 후에 다시 시도해주세요.",
                    Toast.LENGTH_SHORT
                ).show()
                return@post
            }

            videoPlayerActivity.selectLecture(decoded.request)
        }
    }

    fun receivePlayerStates(
        currTime: String,
        duration: String,
        isMuted: String,
        isPlaying: String,
        isFullscreen: String
    ) {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (!videoPlayerActivity.ownsPlayback()) return@post
            val state = playerBridgeCodec.playerState(
                currTime,
                duration,
                isMuted,
                isPlaying,
                isFullscreen,
            )
            if (DemoSession.active) DemoPlaybackState.record(state.currentSeconds.toDouble(), state.durationSeconds.toDouble())
            val playbackChanged = videoPlayerActivity.isPlaying != state.isPlaying
            videoPlayerActivity.isPlaying = state.isPlaying
            videoPlayerActivity.currentPositionSeconds = state.currentSeconds
            videoPlayerActivity.duration = state.durationSeconds
            videoPlayerActivity.onPlayerReady(state.durationSeconds)
            if (playbackChanged) {
                videoPlayerActivity.updatePipActions()
                videoPlayerActivity.syncPlaybackService()
            } else {
                videoPlayerActivity.updatePlaybackMediaControls()
            }
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            videoPlayerActivity.isFullscreen = state.isFullscreen

            if (!state.isFullscreen) {
                videoPlayerActivity.hideController()
            }
            videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(
                progress = state.progressFraction,
                currentTime = playerBridgeCodec.formatTime(state.currentSeconds),
                totalTime = playerBridgeCodec.formatTime(state.durationSeconds),
                durationSeconds = state.durationSeconds,
                isPlaying = state.isPlaying,
                isMuted = state.isMuted,
            )
        }
    }

    fun receiveInitSpeed(currSpeed: String) {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (currSpeed.isNullOrEmpty()) {
                videoPlayerActivity.playbackSpeed = 1f
                videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(speedText = "1.0x")
            } else {
                videoPlayerActivity.playbackSpeed = currSpeed.trim().toFloatOrNull()?.takeIf { it > 0f } ?: 1f
                videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(speedText = "${currSpeed}x")
            }
            videoPlayerActivity.updatePlaybackMediaControls()
        }
    }

    fun receiveVideoData(progress: String, time: String) {
        val parsed = playerBridgeCodec.lectureProgress(progress, time) ?: return
        videoPlayerActivity.lastPlaytime = parsed.playedSeconds.toFloat()

        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(
                lectureTime = parsed.displayText,
            )
        }
    }

    fun receiveVideoURL(videoURL: String) {
        mainHandler.post {
            if (videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (!videoURL.isTrustedKlasContentUrl()) {
                Toast.makeText(
                    videoPlayerActivity,
                    "강의 영상 주소를 확인하지 못했습니다.",
                    Toast.LENGTH_SHORT,
                ).show()
                return@post
            }
            if (videoPlayerActivity.stoppingPlayback || videoPlayerActivity.isFinishing || videoPlayerActivity.isDestroyed) return@post
            if (videoPlayerActivity.ownsPlayback() && videoPlayerActivity.originVideoURL.isNotEmpty() &&
                videoPlayerActivity.loadedViewerRevision == videoPlayerActivity.lectureNavigationRevision
            ) return@post
            val loadVideo = {
                videoPlayerActivity.certificationContinuation.clear()
                videoPlayerActivity.originVideoURL = videoURL
                videoPlayerActivity.loadedViewerRevision = videoPlayerActivity.lectureNavigationRevision
                videoPlayerActivity.VideoWebView.loadUrl(videoURL)
                videoPlayerActivity.isPlayerVisible = true
                videoPlayerActivity.updatePipActions()
                videoPlayerActivity.showPlayerSurface(keepKlasActive = true)
                videoPlayerActivity.syncPlaybackService()

                videoPlayerActivity.lifecycleScope.launch {
                    when (
                        val result = videoPlayerActivity.appDependencies.mediaMetadataRepository
                            .fetchTitle(videoURL)
                    ) {
                        is MediaMetadataResult.Success -> {
                            if (videoPlayerActivity.originVideoURL == videoURL && videoPlayerActivity.ownsPlayback()) {
                                videoPlayerActivity.playerUiState = videoPlayerActivity.playerUiState.copy(
                                    lectureName = result.title,
                                )
                                videoPlayerActivity.updatePlaybackMediaControls()
                            }
                        }
                        else -> Unit
                    }
                }
            }
            if (videoPlayerActivity.ownsPlayback() &&
                (videoPlayerActivity.originVideoURL.isEmpty() || videoPlayerActivity.originVideoURL == videoURL)
            ) loadVideo()
            else videoPlayerActivity.withSinglePlayback { loadVideo() }

        }
    }

    fun performHapticFeedback(type: String) {
        videoPlayerActivity.runOnUiThread {
            videoPlayerActivity.appDependencies.haptics(videoPlayerActivity.listWebView).performLegacy(type)
        }
    }
}
