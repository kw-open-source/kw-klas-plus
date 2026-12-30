import Shared
import SwiftUI
import WebKit

@MainActor
final class VideoScreenModel: ObservableObject {
    let listHolder: WebViewHolder
    let klasHolder: WebViewHolder
    let videoHolder: WebViewHolder
    let subjectId: String
    let yearSemester: String
    let sessionToken: SecretValue?
    weak var coordinator: HomeCoordinator?

    @Published var uiState = VideoPlayerUiState()
    @Published var isPlayerVisible = false {
        willSet {
            if newValue != isPlayerVisible { releaseKlasFocus() }
        }
    }
    @Published var showingKlas = false
    @Published private(set) var isUsingEmbeddedKlasPlayer = false {
        willSet {
            if newValue != isUsingEmbeddedKlasPlayer { releaseKlasFocus() }
        }
        didSet {
            if oldValue != isUsingEmbeddedKlasPlayer {
                coordinator?.objectWillChange.send()
            }
        }
    }

    var isKlasConfirmPresentationEnabled: Bool {
        showingKlas || (isUsingEmbeddedKlasPlayer && isPlayerVisible)
    }

    // 포커스를 가진 WKWebView를 SwiftUI 갱신 중 옮기면 순환 갱신으로 앱이 멈춘다.
    private func releaseKlasFocus() {
        guard useEmbeddedKlasPlayer, !klasHolder.isDisposed else { return }
        klasHolder.endEditing()
    }
    var useEmbeddedKlasPlayer = true
    @Published var isInPictureInPicture = false {
        didSet {
            if oldValue != isInPictureInPicture {
                coordinator?.objectWillChange.send()
            }
        }
    }
    @Published var isPictureInPictureSupported = true
    @Published var showSpeedSheet = false
    @Published var showCloseConfirm = false
    @Published var showLectureChangeConfirm = false
    private var pendingLectureChangeJson: String?

    private(set) var lastVideoScriptSource: String?
    private(set) var lastKlasScriptSource: String?

    private var host: VideoHostAdapter
    private var embeddedVideoBridge: EmbeddedVideoFrameBridge?
    private var activeEmbeddedVideoFrame: WKFrameInfo?
    private var activeEmbeddedControllerFrame: WKFrameInfo?
    private var activeEmbeddedMediaFrame: WKFrameInfo?
    private let codec = PlayerBridgeCodec.companion.create()
    private let originPolicy = KlasContentOriginPolicy()
    private let haptics = IosHaptics()
    private var didInjectKlasLocalStorage = false
    private var isKlasLoaded = false
    private var lastPlaytime: Float = 0
    private var duration: Float = 0
    private var isFullscreen = false
    private var pictureInPictureSupportResolved = false
    private var pictureInPictureSupportCheckInFlight = false
    private var pictureInPictureSupportGeneration = 0
    private var titleFetchTask: Task<Void, Never>?
    private(set) var didStart = false
    private var lastOnlineContentRequest: PlayerWebScripts.OnlineContentRequest?
    private var pendingOnlineContentScript: WebScript?
    private var isKlasOnViewerPage = false
    private var lastKlasProgressHeartbeatAt: Date?
    private var backgroundedAt: Date?
    private var klasProgressInterrupted = false
    private var didWarnBackgroundProgressInterruption = false
    var onDismissRequested: (() -> Void)?

    static let speedOptions: [Double] = [0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0]

    init(
        subjectId: String,
        yearSemester: String,
        sessionToken: SecretValue?,
        coordinator: HomeCoordinator
    ) {
        self.subjectId = subjectId
        self.yearSemester = yearSemester
        self.sessionToken = sessionToken
        self.coordinator = coordinator
        PiPRestoreTracker.shared.installIfNeeded()
        let host = VideoHostAdapter()
        self.host = host
        self.listHolder = WebViewHolder.withLegacyBridge(
            surface: .video,
            handler: IosVideoLegacyBridgeCommandHandler(host: host)
        )
        self.klasHolder = WebViewHolder.withLegacyBridge(
            surface: .video,
            handler: IosVideoLegacyBridgeCommandHandler(host: host)
        )
        self.videoHolder = WebViewHolder.withLegacyBridge(
            surface: .video,
            handler: IosVideoLegacyBridgeCommandHandler(host: host)
        )
        host.model = self
        listHolder.autoDismissJavaScriptAlerts = true
        listHolder.onJavaScriptAlertReceived = { [weak self] message in
            guard let self, !message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            self.coordinator?.showToast(message)
        }
        klasHolder.autoDismissJavaScriptAlerts = true
        klasHolder.onJavaScriptAlertReceived = { [weak self] message in
            guard let self, !message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            self.coordinator?.showToast(Self.normalizedKlasAlertMessage(message))

            // KLAS 본인인증 완료 후 자동 전환
            // Android는 알림창(AlertDialog)의 '확인'을 누르면 KLAS 웹페이지가 알아서 다음 영상 화면으로 넘어갑니다.
            // 반면 iOS는 알림창으로 멈추지 않고 백그라운드에서 자동 처리(토스트 안내)하므로,
            // "인증 완료" 메시지가 오면 앱이 직접 영상 화면 여는 스크립트(openOnlineContentViewer)를 실행해 주어야 합니다.
            if (message.contains("인증") && (message.contains("되었습니다") || message.contains("완료"))),
               let lastReq = self.lastOnlineContentRequest {
                let viewerScript = PlayerWebScripts.shared.openOnlineContentViewer(request: lastReq)
                self.evaluateKlas(viewerScript)
            }
        }
        videoHolder.autoDismissJavaScriptAlerts = true
        videoHolder.onJavaScriptAlertReceived = { [weak self] message in
            guard let self, !message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
            self.coordinator?.showToast(message)
        }
        klasHolder.addDocumentStartScript(
            IosWebCallbacks.shared.setLocalStorage(key: "selectYearhakgi", value: yearSemester)
        )
        klasHolder.addDocumentStartScript(
            IosWebCallbacks.shared.setLocalStorage(key: "selectSubj", value: subjectId)
        )
        klasHolder.addDocumentStartScript(
            KlasWebAutomationScripts.shared.redirectWindowOpenToSameFrame()
        )
        let embeddedBridge = EmbeddedVideoFrameBridge(
            originPolicy: originPolicy,
            onFrameReady: { [weak self] frameInfo, url, speed, hasController, hasVideo in
                self?.handleEmbeddedVideoFrameReady(
                    frameInfo,
                    url: url,
                    initialSpeed: speed,
                    hasController: hasController,
                    hasVideo: hasVideo
                )
            },
            onPlayerStates: { [weak self] frameInfo, currentTime, duration, isMuted, isPlaying, isFullscreen, hasController, hasVideo in
                self?.handleEmbeddedPlayerStates(
                    frameInfo,
                    currentTime: currentTime,
                    duration: duration,
                    isMuted: isMuted,
                    isPlaying: isPlaying,
                    isFullscreen: isFullscreen,
                    hasController: hasController,
                    hasVideo: hasVideo
                )
            },
            onDuplicateWindow: { [weak self] in
                self?.handleDuplicateLectureWindowDetected()
            }
        )
        self.embeddedVideoBridge = embeddedBridge
        klasHolder.addScriptMessageHandler(embeddedBridge, name: EmbeddedVideoFrameBridge.handlerName)
        klasHolder.addUserScript(
            Self.embeddedFrameBootstrapScript,
            injectionTime: .atDocumentEnd,
            forMainFrameOnly: false
        )
        klasHolder.onNavigationStateChange = { [weak self] state in
            self?.handleKlasNavigation(state)
        }
        klasHolder.onWindowCloseRequested = { [weak self] in
            self?.handleKlasWindowCloseRequested()
        }
        klasHolder.shouldReloadOnWebContentProcessDidTerminate = { [weak self] in
            guard let self else { return true }
            return !(self.isKlasOnViewerPage && (self.isPlayerVisible || self.isInPictureInPicture))
        }
        klasHolder.onWebContentProcessDidTerminate = { [weak self] in
            self?.handleKlasWebContentProcessDidTerminate()
        }
        videoHolder.onNavigationStateChange = { [weak self] state in
            self?.handleVideoNavigation(state)
        }
    }

    /// 화면이 실제로 나타난 뒤(.onAppear) 강의 목록을 불러옵니다.
    /// 화면에 뜨기 전에 미리 불러오면 자바스크립트가 실행되지 않아 강의 목록이 무한 로딩에 빠집니다.
    func start() {
        guard !didStart else { return }
        didStart = true
        listHolder.load(KlasUrls.shared.ONLINE_LECTURE)
        if !DemoSession.shared.active { klasHolder.load(KlasUrls.shared.KLAS_ONLINE_CONTENTS) }
    }

    deinit {
        titleFetchTask?.cancel()
        activeEmbeddedVideoFrame = nil
        activeEmbeddedControllerFrame = nil
        activeEmbeddedMediaFrame = nil
        listHolder.dispose()
        klasHolder.dispose()
        videoHolder.dispose()
        IosPlaybackAudioSession.deactivate()
    }

    func completePageLoad() {
        guard let token = sessionToken else { return }
        listHolder.evaluate(
            IosWebCallbacks.shared.receivedData(
                token: token.reveal(),
                subjectId: subjectId,
                yearHakgi: yearSemester
            )
        )
    }

    func openInKLAS() {
        isPlayerVisible = false
        showingKlas = true
        if isUsingEmbeddedKlasPlayer {
            klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: false))
        }
    }

    func requestOnlineLecture(json: String) {
        if DemoSession.shared.active {
            isUsingEmbeddedKlasPlayer = false
            clearEmbeddedVideoFrames()
            uiState.lectureName = "프로그래밍 시작하기 · 데모"
            lastPlaytime = Float(DemoPlaybackState.shared.position)
            videoHolder.load(DemoPlayer.shared.URL + "?start=\(DemoPlaybackState.shared.position)")
            isPlayerVisible = true
            showingKlas = false
            return
        }
        if !isKlasLoaded {
            coordinator?.showToast("아직 강의 정보를 불러오는 중이에요. 몇 초 후에 다시 시도해주세요.")
            return
        }
        let decoded = codec.decodeOnlineContent(value: json)
        guard let success = decoded as? OnlineContentDecodeResultSuccess else {
            coordinator?.showToast("강의를 불러오는 중 오류가 발생했습니다.")
            return
        }
        let req = success.request

        if isSameLecture(as: req) && (isInPictureInPicture || isPlayerVisible) {
            isPlayerVisible = true
            showingKlas = false
            if isUsingEmbeddedKlasPlayer {
                klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: true))
            }
            return
        }

        let hasOtherActivePip = coordinator?.activeVideoModel != nil
            && coordinator?.activeVideoModel !== self
            && coordinator?.activeVideoModel?.isInPictureInPicture == true
        if isInPictureInPicture || hasOtherActivePip {
            pendingLectureChangeJson = json
            showLectureChangeConfirm = true
            return
        }

        coordinator?.activateVideoModel(self)
        loadOnlineLecture(req: req)
    }

    func confirmLectureChange() {
        showLectureChangeConfirm = false
        guard let json = pendingLectureChangeJson else { return }
        pendingLectureChangeJson = nil

        let hasOtherActivePip = coordinator?.activeVideoModel != nil
            && coordinator?.activeVideoModel !== self
            && coordinator?.activeVideoModel?.isInPictureInPicture == true
        if hasOtherActivePip {
            coordinator?.activateVideoModel(self)
        } else {
            evaluateVideo(PlayerWebScripts.shared.playback(command: .pause))
            exitPictureInPictureInActivePlayer()
            if !isUsingEmbeddedKlasPlayer {
                videoHolder.load("about:blank")
            }
            isInPictureInPicture = false
            IosPlayerOrientation.lockPortraitOnPhone()
        }

        let decoded = codec.decodeOnlineContent(value: json)
        guard let success = decoded as? OnlineContentDecodeResultSuccess else { return }
        loadOnlineLecture(req: success.request)
    }

    func cancelLectureChange() {
        showLectureChangeConfirm = false
        pendingLectureChangeJson = nil
    }

    func stopPictureInPictureForReplacement() {
        evaluateVideo(PlayerWebScripts.shared.playback(command: .pause))
        exitPictureInPictureInActivePlayer()
        isInPictureInPicture = false
        IosPlayerOrientation.lockPortraitOnPhone()
        resetToLectureList()
    }

    private func loadOnlineLecture(req: PlayerWebScripts.OnlineContentRequest) {
        self.lastOnlineContentRequest = req
        isUsingEmbeddedKlasPlayer = false
        clearEmbeddedVideoFrames()
        lastKlasProgressHeartbeatAt = nil
        backgroundedAt = nil
        klasProgressInterrupted = false
        didWarnBackgroundProgressInterruption = false
        let script = PlayerWebScripts.shared.openOnlineContent(request: req)
        uiState = VideoPlayerUiState()
        isPlayerVisible = false
        showingKlas = true

        if isKlasOnViewerPage {
            pendingOnlineContentScript = script
            isKlasLoaded = false
            klasHolder.load(KlasUrls.shared.KLAS_ONLINE_CONTENTS)
        } else {
            evaluateKlas(script)
        }
    }

    func isSameLecture(as req: PlayerWebScripts.OnlineContentRequest) -> Bool {
        guard let last = lastOnlineContentRequest else { return false }
        return last.subjectId == req.subjectId &&
            last.year == req.year &&
            last.semester == req.semester &&
            last.classNumber == req.classNumber &&
            last.module == req.module &&
            last.lesson == req.lesson &&
            last.objectId == req.objectId &&
            last.weeklySequence == req.weeklySequence
    }

    func receivePlayerStates(
        currentTime: String,
        duration: String,
        isMuted: String,
        isPlaying: String,
        isFullscreen: String
    ) {
        let state = codec.playerState(
            currentTime: currentTime,
            duration: duration,
            isMuted: isMuted,
            isPlaying: isPlaying,
            isFullscreen: isFullscreen
        )
        if DemoSession.shared.active { DemoPlaybackState.shared.record(position: Double(state.currentSeconds), duration: Double(state.durationSeconds)) }
        self.duration = state.durationSeconds
        self.isFullscreen = state.isFullscreen
        if !state.isFullscreen {
            hideController()
        }
        uiState.progress = state.progressFraction
        uiState.currentTime = codec.formatTime(seconds: state.currentSeconds)
        uiState.totalTime = codec.formatTime(seconds: state.durationSeconds)
        uiState.isPlaying = state.isPlaying
        uiState.isMuted = state.isMuted
        if !pictureInPictureSupportResolved {
            refreshPictureInPictureSupport()
        }
        refreshPictureInPictureMode()
    }

    func receiveInitSpeed(currentSpeed: String) {
        if currentSpeed.isEmpty {
            uiState.speedText = "1.0x"
        } else {
            uiState.speedText = "\(currentSpeed)x"
        }
    }

    func receiveVideoData(progress: String, time: String) {
        lastKlasProgressHeartbeatAt = Date()
        klasProgressInterrupted = false
        didWarnBackgroundProgressInterruption = false
        guard let parsed = codec.lectureProgress(progressHtml: progress, timeHtml: time) else { return }
        lastPlaytime = Float(parsed.playedSeconds)
        uiState.lectureTime = parsed.displayText
    }

    func receiveVideoURL(_ videoURL: String) {
        guard originPolicy.isTrustedVideoUrl(url: videoURL) else {
            if isKlasOnViewerPage && useEmbeddedKlasPlayer {
                // 외부 도메인 iframe 강의는 원본 KLAS 뷰어를 그대로 노출해 재생을 유지한다.
                isUsingEmbeddedKlasPlayer = false
                clearEmbeddedVideoFrames()
                isPlayerVisible = false
                showingKlas = true
                klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: false))
                return
            }
            coordinator?.showToast("강의 영상 주소를 확인하지 못했습니다.")
            return
        }
        if useEmbeddedKlasPlayer && !DemoSession.shared.active {
            IosPlaybackAudioSession.activate()
            isUsingEmbeddedKlasPlayer = true
            isPlayerVisible = true
            showingKlas = false
            klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: true))
            fetchTitle(videoURL)
            return
        }
        isUsingEmbeddedKlasPlayer = false
        videoHolder.load(videoURL)
        isPlayerVisible = true
        showingKlas = false
        fetchTitle(videoURL)
    }

    private func recordEmbeddedFrame(_ frameInfo: WKFrameInfo, hasController: Bool, hasVideo: Bool) {
        activeEmbeddedVideoFrame = frameInfo
        if hasController {
            activeEmbeddedControllerFrame = frameInfo
        }
        if hasVideo {
            activeEmbeddedMediaFrame = frameInfo
        }
    }

    private func clearEmbeddedVideoFrames() {
        activeEmbeddedVideoFrame = nil
        activeEmbeddedControllerFrame = nil
        activeEmbeddedMediaFrame = nil
    }

    private func handleEmbeddedVideoFrameReady(
        _ frameInfo: WKFrameInfo,
        url: String,
        initialSpeed: String,
        hasController: Bool,
        hasVideo: Bool
    ) {
        guard useEmbeddedKlasPlayer, !DemoSession.shared.active, isKlasOnViewerPage else { return }
        recordEmbeddedFrame(frameInfo, hasController: hasController, hasVideo: hasVideo)
        IosPlaybackAudioSession.activate()
        if !isUsingEmbeddedKlasPlayer {
            isUsingEmbeddedKlasPlayer = true
        }
        if !isInPictureInPicture && !showingKlas {
            isPlayerVisible = true
            klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: true))
        }
        receiveInitSpeed(currentSpeed: initialSpeed)
        if uiState.lectureName.isEmpty {
            fetchTitle(url)
        }
        hideController()
        pictureInPictureSupportResolved = false
        pictureInPictureSupportCheckInFlight = false
        pictureInPictureSupportGeneration += 1
        refreshPictureInPictureSupport()
    }

    private func handleEmbeddedPlayerStates(
        _ frameInfo: WKFrameInfo,
        currentTime: String,
        duration: String,
        isMuted: String,
        isPlaying: String,
        isFullscreen: String,
        hasController: Bool,
        hasVideo: Bool
    ) {
        guard useEmbeddedKlasPlayer, !DemoSession.shared.active, isKlasOnViewerPage else { return }
        recordEmbeddedFrame(frameInfo, hasController: hasController, hasVideo: hasVideo)
        if !isUsingEmbeddedKlasPlayer {
            isUsingEmbeddedKlasPlayer = true
        }
        receivePlayerStates(
            currentTime: currentTime,
            duration: duration,
            isMuted: isMuted,
            isPlaying: isPlaying,
            isFullscreen: isFullscreen
        )
    }

    private func handleDuplicateLectureWindowDetected() {
        guard isKlasOnViewerPage else { return }
        exitPictureInPictureInActivePlayer()
        isInPictureInPicture = false
        isUsingEmbeddedKlasPlayer = false
        clearEmbeddedVideoFrames()
        isPlayerVisible = false
        showingKlas = true
        klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: false))
        coordinator?.showToast("중복된 강의창이 열려 학습을 종료했어요.")
        coordinator?.clearActiveVideoModelIfIdle()
    }

    private func handleKlasWindowCloseRequested() {
        guard isKlasOnViewerPage else { return }
        exitPictureInPictureInActivePlayer()
        isInPictureInPicture = false
        resetToLectureList()
        coordinator?.clearActiveVideoModelIfIdle()
    }

    private func handleKlasWebContentProcessDidTerminate() {
        guard isKlasOnViewerPage, isPlayerVisible || isInPictureInPicture else { return }
        if backgroundedAt == nil && UIApplication.shared.applicationState == .active {
            coordinator?.showToast("강의 화면이 예기치 않게 종료되었어요. 강의를 다시 열어주세요.")
            isInPictureInPicture = false
            resetToLectureList()
            coordinator?.clearActiveVideoModelIfIdle()
        } else {
            klasProgressInterrupted = true
        }
    }

    func openExternalLink(url: String) {
        coordinator?.openExternal(url: url)
    }

    func performHapticFeedback(type: String) {
        _ = haptics.performLegacy(contractName: type)
    }

    func handleKlasNavigation(_ state: WebNavigationState) {
        if case .loading = state.loadPhase {
            clearEmbeddedVideoFrames()
            return
        }
        guard case let .ready(url) = state.loadPhase else { return }
        evaluateKlas(KlasWebAutomationScripts.shared.styleOnlineContentsPage())
        if !didInjectKlasLocalStorage {
            klasHolder.evaluate(IosWebCallbacks.shared.setLocalStorage(key: "selectYearhakgi", value: yearSemester))
            klasHolder.evaluate(IosWebCallbacks.shared.setLocalStorage(key: "selectSubj", value: subjectId))
            klasHolder.reload()
            didInjectKlasLocalStorage = true
            return
        }
        isKlasLoaded = true

        if url.contains("OnlineCntntsStdPage") {
            isKlasOnViewerPage = false
            isUsingEmbeddedKlasPlayer = false
            clearEmbeddedVideoFrames()
            if let pending = pendingOnlineContentScript {
                pendingOnlineContentScript = nil
                evaluateKlas(pending)
                return
            }
        }

        if !url.contains("OnlineCntntsStdPage") && !url.contains("Certi") {
            isKlasOnViewerPage = true
            evaluateKlas(KlasWebAutomationScripts.shared.styleViewerPage())
            if useEmbeddedKlasPlayer && !DemoSession.shared.active {
                klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: true))
                klasHolder.evaluateRaw(Self.monitorDuplicateLectureWindowScript)
            }
            evaluateKlas(KlasWebAutomationScripts.shared.monitorLectureProgress())
            evaluateKlas(KlasWebAutomationScripts.shared.reportViewerVideoUrl())
        } else {
            if !url.contains("Certi") {
                isPlayerVisible = false
            }
        }
    }

    // 웹 컨트롤을 숨긴 동안만 강의 페이지의 고정 크기와 여백을 해제한다.
    private static let inlineVideoLayout = """
    (() => {
        const id = 'klas-plus-inline-video';
        if (document.getElementById(id)) return;
        const style = document.createElement('style');
        style.id = id;
        style.textContent = `
            html:has(#klas-plus-hide-player-controller) body,
            html:has(#klas-plus-hide-player-controller) body :has(video) {
                transform: none !important;
                overflow: visible !important;
            }
            html:has(#klas-plus-hide-player-controller) video {
                position: fixed !important;
                inset: 0 !important;
                width: 100vw !important;
                height: 100vh !important;
                min-width: 0 !important;
                min-height: 0 !important;
                max-width: none !important;
                max-height: none !important;
                margin: 0 !important;
                padding: 0 !important;
                transform: none !important;
                object-fit: contain !important;
                object-position: center !important;
            }
        `;
        document.head.appendChild(style);
    })();
    """

    func handleVideoNavigation(_ state: WebNavigationState) {
        guard case let .ready(url) = state.loadPhase else { return }
        guard originPolicy.isTrustedVideoUrl(url: url) || (DemoSession.shared.active && DemoPlayer.shared.isPlayerUrl(url: url)) else { return }
        IosPlaybackAudioSession.activate()
        if DemoSession.shared.active {
            evaluateVideo(DemoPlayer.shared.installController())
        }
        videoHolder.evaluateRaw(Self.inlineVideoLayout)
        evaluateVideo(PlayerWebScripts.shared.monitorIosPlayerState())
        evaluateVideo(PlayerWebScripts.shared.restorePlaybackAfterWebkitFullscreen())
        hideController()
        pictureInPictureSupportResolved = false
        pictureInPictureSupportCheckInFlight = false
        pictureInPictureSupportGeneration += 1
        refreshPictureInPictureSupport()
    }

    func seekToProgress(_ progress: Float) {
        let seconds = Double(progress) * Double(duration)
        guard seconds.isFinite, seconds >= 0 else { return }
        uiState.progress = progress
        uiState.currentTime = codec.formatTime(seconds: Float(seconds))
        evaluateVideo(PlayerWebScripts.shared.seekTo(seconds: seconds))
    }

    func previewTime(for progress: Float) -> String {
        let seconds = Double(progress) * Double(duration)
        guard seconds.isFinite, seconds >= 0 else { return uiState.currentTime }
        return codec.formatTime(seconds: Float(seconds))
    }

    func seekToLastPlaytime() {
        guard lastPlaytime.isFinite, lastPlaytime >= 0 else { return }
        evaluateVideo(PlayerWebScripts.shared.seekTo(seconds: Double(lastPlaytime)))
    }

    func playPause() {
        evaluateVideo(
            PlayerWebScripts.shared.playback(
                command: uiState.isPlaying ? .pause : .play
            )
        )
    }

    func move(_ direction: PlayerSeekDirection) {
        evaluateVideo(PlayerWebScripts.shared.move(direction: direction))
    }

    func toggleMute() {
        let nextMuted = !uiState.isMuted
        uiState.isMuted = nextMuted
        evaluateVideo(PlayerWebScripts.shared.mute(muted: nextMuted))
    }

    func toggleFullscreen() {
        if UIDevice.current.userInterfaceIdiom == .pad {
            let script = PlayerWebScripts.shared.enterWebkitVideoFullscreen()
            evaluateVideo(script, preferMediaFrame: true) { [weak self] result in
                guard result as? String == "unavailable" else { return }
                Task { @MainActor in self?.coordinator?.showToast("전체화면을 열 수 없어요. 잠시 후 다시 시도해주세요.") }
            }
            return
        }
        if isFullscreen {
            evaluateVideo(PlayerWebScripts.shared.closeFullScreenIfAvailable())
        } else {
            evaluateVideo(PlayerWebScripts.shared.openFullScreenIfAvailable())
            evaluateVideo(PlayerWebScripts.shared.setControllerVisible(visible: true))
        }
    }

    func selectSpeed(_ speed: Double) {
        uiState.speedText = "\(speed)x"
        evaluateVideo(PlayerWebScripts.shared.changePlaybackRate(speed: speed))
        showSpeedSheet = false
    }

    func startPictureInPicture(dismiss: (() -> Void)? = nil) {
        guard isPlayerVisible else { return }
        if isInPictureInPicture {
            return
        }
        if !isPictureInPictureSupported {
            coordinator?.showToast("이 기기에서는 PIP를 사용할 수 없습니다.")
            return
        }
        PiPRestoreTracker.shared.reset()
        hideController()
        isInPictureInPicture = true
        isPlayerVisible = false
        evaluateVideo(PlayerWebScripts.shared.enterPictureInPicture(), preferMediaFrame: true)
        dismiss?()
    }

    private var widgetTransition: (() -> Void)?
    private var widgetTimeout: Task<Void, Never>?

    private var canRequestAutomaticPictureInPicture: Bool {
        isPlayerVisible && uiState.isPlaying && !isInPictureInPicture && isPictureInPictureSupported
    }

    func prepareForWidget(open: @escaping () -> Void) {
        widgetTransition = open
        guard canRequestAutomaticPictureInPicture else {
            return finishWidgetTransition()
        }
        guard widgetTimeout == nil else { return }
        requestAutomaticPictureInPicture()
        widgetTimeout = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 800_000_000)
            guard !Task.isCancelled else { return }
            self?.refreshPictureInPictureMode()
            try? await Task.sleep(nanoseconds: 200_000_000)
            guard !Task.isCancelled else { return }
            self?.finishWidgetTransition()
        }
    }

    func cancelWidgetTransition() {
        widgetTimeout?.cancel()
        widgetTimeout = nil
        widgetTransition = nil
    }

    private func finishWidgetTransition() {
        guard let open = widgetTransition else { return }
        cancelWidgetTransition()
        if !isInPictureInPicture && isPlayerVisible && uiState.isPlaying {
            evaluateVideo(PlayerWebScripts.shared.playback(command: .pause))
        }
        open()
    }

    func requestAutomaticPictureInPicture() {
        guard canRequestAutomaticPictureInPicture else { return }
        // 실제 전환을 확인한 뒤에만 기존 플레이어를 닫는다.
        evaluateVideo(PlayerWebScripts.shared.enterPictureInPicture(), preferMediaFrame: true)
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 350_000_000)
            self?.refreshPictureInPictureMode()
        }
    }

    func handleScenePhase(_ phase: ScenePhase) {
        switch phase {
        case .background:
            if isKlasOnViewerPage && (isPlayerVisible || isInPictureInPicture) && !DemoSession.shared.active {
                if backgroundedAt == nil {
                    backgroundedAt = Date()
                }
            }
        case .active:
            refreshPictureInPictureMode()
            checkBackgroundProgressInterruption()
            backgroundedAt = nil
        case .inactive:
            break
        @unknown default:
            break
        }
    }

    private func checkBackgroundProgressInterruption() {
        guard isKlasOnViewerPage,
              isPlayerVisible || isInPictureInPicture,
              !DemoSession.shared.active,
              !didWarnBackgroundProgressInterruption else { return }
        let now = Date()
        let elapsedBackground = backgroundedAt.map { now.timeIntervalSince($0) } ?? 0
        let elapsedSinceHeartbeat = lastKlasProgressHeartbeatAt.map { now.timeIntervalSince($0) } ?? elapsedBackground
        if klasProgressInterrupted || (elapsedBackground >= 45 && elapsedSinceHeartbeat >= 35) {
            didWarnBackgroundProgressInterruption = true
            coordinator?.showToast("백그라운드에서 진도율 기록이 잠시 멈췄어요. 강의를 다시 열어 확인해 주세요.")
        }
    }

    var consumesNativeBack: Bool {
        isPlayerVisible || showingKlas
    }

    func handleBack(dismiss: () -> Void) {
        if isInPictureInPicture {
            if isPlayerVisible || showingKlas {
                isPlayerVisible = false
                showingKlas = false
                return
            }
            dismiss()
            return
        }
        if isPlayerVisible || showingKlas {
            resetToLectureList()
            return
        }
        coordinator?.clearActiveVideoModelIfIdle()
        dismiss()
    }

    func confirmClose() {
        showCloseConfirm = false
        isInPictureInPicture = false
        hideController()
        IosPlayerOrientation.lockPortraitOnPhone()
        resetToLectureList()
        coordinator?.clearActiveVideoModelIfIdle()
    }

    func showPlayerFromPip() {
        guard isInPictureInPicture else { return }
        isPlayerVisible = true
        showingKlas = false
        if isUsingEmbeddedKlasPlayer {
            klasHolder.evaluateRaw(Self.embeddedViewerLayoutScript(fullscreenIframe: true))
        }
    }

    private func resetToLectureList() {
        evaluateVideo(PlayerWebScripts.shared.playback(command: .pause))
        exitPictureInPictureInActivePlayer()
        if !isUsingEmbeddedKlasPlayer {
            videoHolder.load("about:blank")
        }
        isUsingEmbeddedKlasPlayer = false
        clearEmbeddedVideoFrames()
        isPlayerVisible = false
        showingKlas = false
        uiState = VideoPlayerUiState()
        lastPlaytime = 0
        duration = 0
        lastOnlineContentRequest = nil
        pendingOnlineContentScript = nil
        isKlasLoaded = false
        isKlasOnViewerPage = false
        lastKlasProgressHeartbeatAt = nil
        backgroundedAt = nil
        klasProgressInterrupted = false
        didWarnBackgroundProgressInterruption = false
        if !DemoSession.shared.active { klasHolder.load(KlasUrls.shared.KLAS_ONLINE_CONTENTS) }
    }

    func restorePlayerAfterPictureInPicture() {
        guard isInPictureInPicture else { return }
        isInPictureInPicture = false
        isPlayerVisible = true
        hideController()
        IosPlayerOrientation.lockPortraitOnPhone()
        Task { @MainActor in
            if self.coordinator?.isPresentingVideo(self) != true {
                self.coordinator?.openVideo(subjectId: self.subjectId, yearSemester: self.yearSemester)
            }
        }
    }

    func handlePictureInPictureClosedBySystem() {
        guard isInPictureInPicture else { return }
        isInPictureInPicture = false
        isPlayerVisible = false
        hideController()
        IosPlayerOrientation.lockPortraitOnPhone()
        resetToLectureList()
        coordinator?.clearActiveVideoModelIfIdle()
    }

    func refreshPictureInPictureMode() {
        evaluateVideoQuery(PlayerWebScripts.shared.pictureInPicturePresentationMode(), preferMediaFrame: true) { [weak self] result in
            Task { @MainActor in
                guard let self else { return }
                let raw = (result as? String) ?? "inline:playing"
                let parts = raw.split(separator: ":")
                let mode = parts.first.map(String.init) ?? "inline"
                let isPaused = parts.count > 1 ? (parts[1] == "paused") : false
                let pip = (mode == "picture-in-picture")
                if pip {
                    let wasInPip = self.isInPictureInPicture
                    let wasPlayerVisible = self.isPlayerVisible
                    self.isInPictureInPicture = true
                    if !wasInPip {
                        self.isPlayerVisible = false
                        if self.widgetTransition != nil {
                            self.finishWidgetTransition()
                        } else if wasPlayerVisible && self.coordinator?.isPresentingVideo(self) == true {
                            self.onDismissRequested?()
                        }
                    }
                } else if self.isInPictureInPicture {
                    let isRestoreRequested = PiPRestoreTracker.shared.isRestoreRequested
                    PiPRestoreTracker.shared.reset()

                    let shouldRestore = isRestoreRequested || (mode == "fullscreen")

                    if shouldRestore {
                        self.restorePlayerAfterPictureInPicture()
                    } else {
                        self.handlePictureInPictureClosedBySystem()
                    }
                }
            }
        }
    }

    private func refreshPictureInPictureSupport() {
        guard !pictureInPictureSupportCheckInFlight else { return }
        pictureInPictureSupportCheckInFlight = true
        let generation = pictureInPictureSupportGeneration
        evaluateVideoQuery(PlayerWebScripts.shared.isPictureInPictureSupported(), preferMediaFrame: true) { [weak self] result in
            Task { @MainActor in
                guard let self else { return }
                guard self.pictureInPictureSupportGeneration == generation else { return }
                self.pictureInPictureSupportCheckInFlight = false
                if let value = result as? String {
                    guard value == "true" || value == "false" else { return }
                    self.isPictureInPictureSupported = value == "true"
                    self.pictureInPictureSupportResolved = true
                } else if let value = result as? Bool {
                    self.isPictureInPictureSupported = value
                    self.pictureInPictureSupportResolved = true
                }
            }
        }
    }

    private func hideController() {
        evaluateVideo(PlayerWebScripts.shared.setControllerVisible(visible: false))
    }

    private func fetchTitle(_ url: String) {
        guard let repository = coordinator?.mediaMetadataRepository else { return }
        titleFetchTask?.cancel()
        titleFetchTask = Task { @MainActor [weak self] in
            let result = await withCheckedContinuation { continuation in
                repository.fetchTitle(url: url) { value, _ in
                    continuation.resume(returning: value)
                }
            }
            guard !Task.isCancelled, let self else { return }
            if let success = result as? MediaMetadataResultSuccess {
                self.uiState.lectureName = success.title
            }
        }
    }

    private func evaluateVideo(
        _ script: WebScript,
        preferMediaFrame: Bool = false,
        completion: ((Any?) -> Void)? = nil
    ) {
        lastVideoScriptSource = script.reveal()
        evaluateVideoQuery(script, preferMediaFrame: preferMediaFrame, completion: completion)
    }

    private func evaluateVideoQuery(
        _ script: WebScript,
        preferMediaFrame: Bool = false,
        completion: ((Any?) -> Void)? = nil
    ) {
        if isUsingEmbeddedKlasPlayer {
            let targetFrame = preferMediaFrame
                ? (activeEmbeddedMediaFrame ?? activeEmbeddedVideoFrame ?? activeEmbeddedControllerFrame)
                : (activeEmbeddedControllerFrame ?? activeEmbeddedVideoFrame ?? activeEmbeddedMediaFrame)
            guard let frame = targetFrame else {
                completion?(nil)
                return
            }
            klasHolder.evaluate(script, in: frame, completion: completion)
        } else {
            videoHolder.evaluate(script, completion: completion)
        }
    }

    private func exitPictureInPictureInActivePlayer() {
        let script = "(function(){var v=document.querySelector('video');if(v&&v.webkitSetPresentationMode){try{v.webkitSetPresentationMode('inline');}catch(e){}}if(document.exitPictureInPicture){try{document.exitPictureInPicture();}catch(e){}}})();"
        if isUsingEmbeddedKlasPlayer {
            guard let frame = activeEmbeddedMediaFrame ?? activeEmbeddedVideoFrame ?? activeEmbeddedControllerFrame else { return }
            klasHolder.evaluateRaw(script, in: frame)
        } else {
            videoHolder.evaluateRaw(script)
        }
    }

    private func evaluateKlas(_ script: WebScript) {
        lastKlasScriptSource = script.reveal()
        klasHolder.evaluate(script)
    }

    private static func normalizedKlasAlertMessage(_ message: String) -> String {
        if message.contains("무단복제") && message.contains("무단배포") && message.contains("저작권법") {
            return "강의 영상은 저작권 보호 대상이에요. 무단 복제·배포할 수 없어요."
        }
        return message
    }

    private static func embeddedViewerLayoutScript(fullscreenIframe: Bool) -> String {
        if fullscreenIframe {
            return """
            (() => {
                const id = 'klas-plus-embedded-viewer-layout';
                let style = document.getElementById(id);
                if (!style) {
                    style = document.createElement('style');
                    style.id = id;
                    document.head.appendChild(style);
                }
                style.textContent = `
                    html, body {
                        margin: 0 !important;
                        padding: 0 !important;
                        width: 100% !important;
                        height: 100% !important;
                        overflow: hidden !important;
                        background: #000 !important;
                    }
                    .antopbak, #appHeaderSubj {
                        display: none !important;
                    }
                    #LEARN_IFRAME, iframe[name="LEARN_IFRAME"], #learnEmbed, #learnEmbed embed {
                        position: fixed !important;
                        inset: 0 !important;
                        width: 100% !important;
                        height: 100% !important;
                        border: none !important;
                    }
                `;
            })();
            """
        }
        return """
        (() => {
            const style = document.getElementById('klas-plus-embedded-viewer-layout');
            if (style) style.remove();
        })();
        """
    }

    private static let monitorDuplicateLectureWindowScript = """
    (() => {
        if (window.__klasPlusDuplicateWindowWatch) return;
        window.__klasPlusDuplicateWindowWatch = true;
        function check() {
            const hasEmbed = !!document.querySelector('#LEARN_IFRAME, iframe[name="LEARN_IFRAME"], #learnEmbed embed');
            const text = (document.body && document.body.innerText) ? document.body.innerText : '';
            if (!hasEmbed && text.indexOf('중복된 강의창') >= 0) {
                const handler = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.\(EmbeddedVideoFrameBridge.handlerName);
                if (handler && typeof handler.postMessage === 'function') {
                    handler.postMessage({ type: 'duplicateWindow' });
                }
                clearInterval(window.__klasPlusDuplicateWindowTimer);
            }
        }
        window.__klasPlusDuplicateWindowTimer = setInterval(check, 3000);
    })();
    """

    private static let embeddedFrameBootstrapScript = """
    (() => {
        if (window === window.top) return;
        if (window.__klasPlusEmbeddedFrameBootstrap) return;
        window.__klasPlusEmbeddedFrameBootstrap = true;

        function post(payload) {
            const handler = window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.\(EmbeddedVideoFrameBridge.handlerName);
            if (handler && typeof handler.postMessage === 'function') {
                try { handler.postMessage(payload); } catch (e) {}
            }
        }

        function installLayoutAndHooks() {
            try { \(inlineVideoLayout) } catch (e) {}
            try { \(PlayerWebScripts.shared.setControllerVisible(visible: false).reveal()) } catch (e) {}
            try { \(PlayerWebScripts.shared.restorePlaybackAfterWebkitFullscreen().reveal()) } catch (e) {}
        }

        function startReporting() {
            if (window.__klasPlusEmbeddedFrameReporting) return;
            window.__klasPlusEmbeddedFrameReporting = true;
            const speedEl = document.querySelector('.vc-pctrl-playback-rate-toggle-btn');
            const initialSpeed = speedEl ? (speedEl.textContent || '').replace('x ', '').trim() : '';
            installLayoutAndHooks();
            const initController = !!(window.bcPlayController && typeof window.bcPlayController.getPlayController === 'function' && window.bcPlayController.getPlayController());
            const initVideo = !!document.querySelector('video');
            post({
                type: 'frameReady',
                url: String(window.location.href || ''),
                speed: initialSpeed,
                hasController: initController,
                hasVideo: initVideo
            });
            clearInterval(window.__klasPlusEmbeddedStateInterval);
            window.__klasPlusEmbeddedStateInterval = setInterval(() => {
                const meta = document.getElementById('content-metadata');
                if (meta) meta.remove();
                const player = (window.bcPlayController && typeof window.bcPlayController.getPlayController === 'function')
                    ? window.bcPlayController.getPlayController()
                    : null;
                const v = document.querySelector('video');
                if (!player && !v) return;
                const isMuted = player && typeof player._isMuted === 'boolean' ? player._isMuted : (v ? v.muted : false);
                const isPlaying = v ? (!v.paused && !v.ended) : (player && player._isPlaying !== undefined ? player._isPlaying : false);
                const currTime = player && player._currTime !== undefined ? player._currTime : (v ? v.currentTime : 0);
                const duration = player && player._duration !== undefined ? player._duration : (v ? v.duration : 0);
                const isFullscreen = player && player._isFullScreen !== undefined ? player._isFullScreen : false;
                post({
                    type: 'playerStates',
                    currentTime: String(currTime),
                    duration: String(duration),
                    isMuted: String(isMuted),
                    isPlaying: String(isPlaying),
                    isFullscreen: String(isFullscreen),
                    hasController: !!player,
                    hasVideo: !!v
                });
            }, 200);
        }

        function probe(remaining) {
            const hasController = typeof window.bcPlayController !== 'undefined'
                && typeof window.bcPlayController.getPlayController === 'function'
                && !!window.bcPlayController.getPlayController();
            const hasVideo = !!document.querySelector('video');
            if (hasController || hasVideo) {
                startReporting();
                return;
            }
            if (remaining > 0) {
                setTimeout(() => probe(remaining - 1), 250);
            }
        }
        probe(60);
    })();
    """
}

private final class EmbeddedVideoFrameBridge: NSObject, WKScriptMessageHandler {
    static let handlerName = "klasEmbeddedPlayer"

    private let originPolicy: KlasContentOriginPolicy
    private let onFrameReady: @MainActor (WKFrameInfo, String, String, Bool, Bool) -> Void
    private let onPlayerStates: @MainActor (WKFrameInfo, String, String, String, String, String, Bool, Bool) -> Void
    private let onDuplicateWindow: @MainActor () -> Void

    init(
        originPolicy: KlasContentOriginPolicy,
        onFrameReady: @escaping @MainActor (WKFrameInfo, String, String, Bool, Bool) -> Void,
        onPlayerStates: @escaping @MainActor (WKFrameInfo, String, String, String, String, String, Bool, Bool) -> Void,
        onDuplicateWindow: @escaping @MainActor () -> Void
    ) {
        self.originPolicy = originPolicy
        self.onFrameReady = onFrameReady
        self.onPlayerStates = onPlayerStates
        self.onDuplicateWindow = onDuplicateWindow
    }

    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == Self.handlerName,
              let body = message.body as? [String: Any],
              let type = body["type"] as? String else { return }

        let frameInfo = message.frameInfo
        let frameUrl = frameInfo.request.url?.absoluteString ?? ""

        if type == "duplicateWindow" {
            guard frameInfo.isMainFrame,
                  URL(string: frameUrl)?.host?.lowercased() == "klas.kw.ac.kr" else { return }
            Task { @MainActor in
                self.onDuplicateWindow()
            }
            return
        }

        guard !frameInfo.isMainFrame,
              originPolicy.isTrustedVideoUrl(url: frameUrl) else { return }

        let hasController = (body["hasController"] as? Bool) ?? false
        let hasVideo = (body["hasVideo"] as? Bool) ?? false

        switch type {
        case "frameReady":
            let reportedUrl = Self.bounded(body["url"] as? String, maxLength: 2048)
            let targetUrl = originPolicy.isTrustedVideoUrl(url: reportedUrl) ? reportedUrl : frameUrl
            let speed = Self.bounded(body["speed"] as? String, maxLength: 32)
            Task { @MainActor in
                self.onFrameReady(frameInfo, targetUrl, speed, hasController, hasVideo)
            }
        case "playerStates":
            let currentTime = Self.bounded(body["currentTime"] as? String, maxLength: 64)
            let duration = Self.bounded(body["duration"] as? String, maxLength: 64)
            let isMuted = Self.bounded(body["isMuted"] as? String, maxLength: 16)
            let isPlaying = Self.bounded(body["isPlaying"] as? String, maxLength: 16)
            let isFullscreen = Self.bounded(body["isFullscreen"] as? String, maxLength: 16)
            Task { @MainActor in
                self.onPlayerStates(frameInfo, currentTime, duration, isMuted, isPlaying, isFullscreen, hasController, hasVideo)
            }
        default:
            break
        }
    }

    private static func bounded(_ value: String?, maxLength: Int) -> String {
        guard let value, value.count <= maxLength else { return "" }
        return value
    }
}

final class VideoHostAdapter: VideoBridgeHost {
    weak var model: VideoScreenModel?

    func completePageLoad() {
        Task { @MainActor in model?.completePageLoad() }
    }

    func openExternalLink(url: String) {
        Task { @MainActor in model?.openExternalLink(url: url) }
    }

    func openInKLAS() {
        Task { @MainActor in model?.openInKLAS() }
    }

    func requestOnlineLecture(json: String) {
        Task { @MainActor in model?.requestOnlineLecture(json: json) }
    }

    func receivePlayerStates(
        currentTime: String,
        duration: String,
        isMuted: String,
        isPlaying: String,
        isFullscreen: String
    ) {
        Task { @MainActor in
            model?.receivePlayerStates(
                currentTime: currentTime,
                duration: duration,
                isMuted: isMuted,
                isPlaying: isPlaying,
                isFullscreen: isFullscreen
            )
        }
    }

    func receiveInitSpeed(currentSpeed: String) {
        Task { @MainActor in model?.receiveInitSpeed(currentSpeed: currentSpeed) }
    }

    func receiveVideoData(progress: String, time: String) {
        Task { @MainActor in model?.receiveVideoData(progress: progress, time: time) }
    }

    func receiveVideoURL(videoURL: String) {
        Task { @MainActor in model?.receiveVideoURL(videoURL) }
    }

    func performHapticFeedback(type: String) {
        Task { @MainActor in model?.performHapticFeedback(type: type) }
    }
}

struct VideoView: View {
    @StateObject private var model: VideoScreenModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    init(
        subjectId: String,
        yearSemester: String,
        sessionToken: SecretValue?,
        coordinator: HomeCoordinator
    ) {
        let videoModel = coordinator.videoModel(
            subjectId: subjectId,
            yearSemester: yearSemester
        )
        _model = StateObject(wrappedValue: videoModel)
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            if !(model.isUsingEmbeddedKlasPlayer && model.isPlayerVisible) {
                WebViewContainer(webView: model.klasHolder.webView)
                    .id(model.klasHolder.creationID)
                    .webSurfaceLayout()
                    .opacity(model.isPlayerVisible ? 0.01 : 1)
                    .allowsHitTesting(showsKlas)
                    .accessibilityHidden(!showsKlas)
            }
            WebViewContainer(webView: model.listHolder.webView)
                .webSurfaceLayout()
                .webSurfaceTopBackground()
                .opacity(showsList ? 1 : 0)
                .allowsHitTesting(showsList)
                .accessibilityHidden(!showsList)
            if model.isPlayerVisible {
                VideoPlayerOverlay(
                    state: model.uiState,
                    isPictureInPictureSupported: model.isPictureInPictureSupported && !model.isInPictureInPicture,
                    onSeek: { model.seekToProgress($0) },
                    previewTime: { model.previewTime(for: $0) },
                    onPlayPauseClick: { model.playPause() },
                    onBackwardClick: { model.move(.backward) },
                    onForwardClick: { model.move(.forward) },
                    onMuteClick: { model.toggleMute() },
                    onFullscreenClick: { model.toggleFullscreen() },
                    onPictureInPictureClick: { model.startPictureInPicture(dismiss: { dismiss() }) },
                    onSpeedClick: { model.showSpeedSheet = true },
                    onCloseClick: { model.showCloseConfirm = true },
                    onLectureTimeClick: { model.seekToLastPlaytime() }
                ) {
                    if model.isUsingEmbeddedKlasPlayer {
                        WebViewContainer(webView: model.klasHolder.webView)
                            .id(model.klasHolder.creationID)
                    } else {
                        WebViewContainer(webView: model.videoHolder.webView)
                            .id(model.videoHolder.creationID)
                    }
                }
            } else {
                WebViewContainer(webView: model.videoHolder.webView)
                    .id(model.videoHolder.creationID)
                    .opacity(0)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
        .navigationTitle("")
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(true)
        .toolbarBackground(.hidden, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button {
                    model.handleBack(dismiss: { dismiss() })
                } label: {
                    Label("뒤로", systemImage: "chevron.left")
                }
                .accessibilityIdentifier("toolbar_web_back")
            }
        }
        .floatingWebBack(
            holder: model.listHolder,
            enabled: showsList,
            initialURL: URL(string: KlasUrls.shared.ONLINE_LECTURE),
            onBack: { model.handleBack(dismiss: { dismiss() }) }
        )
        .webJavaScriptAlert(
            model.listHolder,
            model.klasHolder,
            secondaryEnabled: model.isKlasConfirmPresentationEnabled
        )
        .webJavaScriptAlert(model.videoHolder, enabled: model.isPlayerVisible)
        .webSurfaceTopBackground(dimmedBy: showsList ? model.listHolder : nil)
        .webDownloadOverlay(model.listHolder)
        .webDownloadOverlay(model.klasHolder)
        .interactivePopGesture(
            consumesNativeBack: model.consumesNativeBack,
            onConsumeBack: { model.handleBack(dismiss: { dismiss() }) }
        )
        .onAppear {
            model.videoHolder.webView.alpha = 1
            model.klasHolder.webView.alpha = 1
            model.start()
            NoticePresentation.shared.player = model
            model.coordinator?.presentedVideoModel = model
            model.coordinator?.isVideoScreenPresented = true
            model.onDismissRequested = {
                dismiss()
            }
        }
        .onDisappear {
            if NoticePresentation.shared.player === model { NoticePresentation.shared.player = nil }
            if !model.isInPictureInPicture && !model.videoHolder.isDisposed {
                model.videoHolder.webView.alpha = 0
            }
            if model.coordinator?.presentedVideoModel === model {
                model.coordinator?.presentedVideoModel = nil
                model.coordinator?.isVideoScreenPresented = false
            }
            model.cancelWidgetTransition()
            model.onDismissRequested = nil
        }
        .onChange(of: scenePhase) { phase in
            model.handleScenePhase(phase)
        }
        .sheet(isPresented: $model.showSpeedSheet) {
            SelectionBottomSheet(
                title: "재생 속도",
                options: VideoScreenModel.speedOptions.map { speed in
                    SelectionOptionRow(
                        title: "\(speed)x",
                        isSelected: model.uiState.speedText == "\(speed)x"
                    ) {
                        model.selectSpeed(speed)
                    }
                }
            )
        }
        .confirmationDialog("강의 종료", isPresented: $model.showCloseConfirm, titleVisibility: .visible) {
            Button("확인", role: .destructive) { model.confirmClose() }
            Button("취소", role: .cancel) {}
        } message: {
            Text("정말 강의 수강을 종료할까요?")
        }
        .confirmationDialog("강의 전환", isPresented: $model.showLectureChangeConfirm, titleVisibility: .visible) {
            Button("확인", role: .destructive) { model.confirmLectureChange() }
            Button("취소", role: .cancel) { model.cancelLectureChange() }
        } message: {
            Text("지금 재생 중인 강의를 종료하고 선택한 강의를 재생할까요?")
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("video_view")
    }

    private var showsList: Bool {
        !model.isPlayerVisible && !model.showingKlas
    }

    private var showsKlas: Bool {
        !model.isPlayerVisible && model.showingKlas
    }
}

