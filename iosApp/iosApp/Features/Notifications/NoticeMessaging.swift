import CryptoKit
import FirebaseCore
import FirebaseMessaging
import WebKit
import Shared
import SwiftUI
import UserNotifications

final class NoticeMessaging: NSObject, ObservableObject, NoticePlatform, MessagingDelegate {
    static let shared = NoticeMessaging()
    private let key = "public_notice_v1"
    private var configured = false
    private var tokenFingerprint: String?
    @Published var ready = false
    @Published var denied = false
    @Published private(set) var permissionGranted = false

    @MainActor func refreshPermission() {
        AcademicReminderHost.shared.permission(kind: "notice") { status in
            self.permissionGranted = status == "authorized" || status == "provisional"
            self.denied = status == "denied"
        }
    }
    @Published var registrationError: String?
    lazy var controller: NoticeController = {
        let dependencies = IosSharedDependencies.companion.createDefault()
        let value = NoticeController(platform: self, klas: dependencies.klasApiCore)
        value.changed = { [weak self] in self?.objectWillChange.send() }
        return value
    }()

    func install() {
        guard Bundle.main.url(forResource: "GoogleService-Info", withExtension: "plist") != nil else { return }
        FirebaseApp.configure()
        configured = true
        Messaging.messaging().delegate = self
    }

    private let promptKey = "setup_prompt_seen_notice"
    func markPromptSeen() { UserDefaults.standard.set(true, forKey: promptKey) }
    var shouldOfferPrompt: Bool {
        !DemoSession.shared.active && configured && !controller.prefs.enabled &&
            !UserDefaults.standard.bool(forKey: promptKey)
    }

    var available: Bool { configured }

    @MainActor func foreground(settings: Bool = false) {
        guard !DemoSession.shared.active, settings || controller.needsSync else { return }
        refreshPermission()
        if configured && controller.needsSync && !ready {
            UIApplication.shared.registerForRemoteNotifications()
        }
        if settings {
            if !controller.busy { controller.refresh() }
        } else { controller.resumeSync() }
    }

    private var awaitingRegistration = false
    @Published private(set) var awaitingEnable = false

    @MainActor func enable(_ value: Bool) {
        guard value else {
            awaitingRegistration = false
            awaitingEnable = false
            controller.enable(value: false)
            return
        }
        guard configured, !awaitingEnable else { return }
        awaitingEnable = true
        checkPermissionForEnable()
    }

    private func checkPermissionForEnable() {
        AcademicReminderHost.shared.permission(kind: "notice") { [weak self] status in
            guard let self, self.awaitingEnable else { return }
            if status == "notDetermined" {
                AcademicReminderHost.shared.requestPermission { self.finishPermissionRequest() }
            } else {
                self.finishEnable(status)
            }
        }
    }

    private func finishPermissionRequest() {
        AcademicReminderHost.shared.permission(kind: "notice") { self.finishEnable($0) }
    }

    private func finishEnable(_ status: String) {
        guard awaitingEnable else { return }
        permissionGranted = status == "authorized" || status == "provisional"
        denied = !permissionGranted
        guard permissionGranted else { awaitingEnable = false; return }
        registrationError = nil
        if ready {
            awaitingEnable = false
            controller.enable(value: true)
        } else {
            awaitingRegistration = true
            UIApplication.shared.registerForRemoteNotifications()
        }
    }

    func registered(_ token: Data) {
        guard configured else { return }
        Messaging.messaging().apnsToken = token
        Messaging.messaging().isAutoInitEnabled = true
        ready = true
        registrationError = nil
        if let tokenFingerprint { controller.tokenAvailable(fingerprint: tokenFingerprint) }
        if awaitingRegistration {
            awaitingRegistration = false
            awaitingEnable = false
            controller.enable(value: true)
        } else if controller.needsSync { controller.retry() }
    }

    func registrationFailed() {
        awaitingRegistration = false
        awaitingEnable = false
        registrationError = "기기에 알림을 등록하지 못했어요. 잠시 후 다시 시도해 주세요."
    }

    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken, !fcmToken.isEmpty else { return }
        let fingerprint = Data(SHA256.hash(data: Data(fcmToken.utf8))).base64EncodedString()
        DispatchQueue.main.async {
            self.tokenFingerprint = fingerprint
            if self.ready { self.controller.tokenAvailable(fingerprint: fingerprint) }
        }
    }

    func changeTopic(topic: String, subscribe: Bool, done: @escaping (KotlinBoolean) -> Void) {
        guard ready else { done(KotlinBoolean(bool: false)); return }
        let finish: (Error?) -> Void = { error in done(KotlinBoolean(bool: error == nil)) }
        if subscribe { Messaging.messaging().subscribe(toTopic: topic, completion: finish) }
        else { Messaging.messaging().unsubscribe(fromTopic: topic, completion: finish) }
    }

    func nowSeconds() -> Int64 { Int64(Date().timeIntervalSince1970) }
    func readNotices() -> String? { UserDefaults.standard.string(forKey: key) }
    func saveNotices(json: String) { UserDefaults.standard.set(json, forKey: key) }

    static func link(_ info: [AnyHashable: Any]) -> URL? {
        guard let id = info["gcm.message_id"] as? String, !id.isEmpty, !DemoSession.shared.active,
              UserDefaults(suiteName: "com.icecream.kwklasplus.demo")?.bool(forKey: "demo_session_active") != true
        else { return nil }
        var data = [String: String]()
        for (key, value) in info {
            if let name = key as? String, let text = value as? String { data[name] = text }
        }
        guard let value = NoticeLink.shared.validate(data: data) else { return nil }
        return URL(string: value)
    }
}

struct PublicNotice: Identifiable {
    let id: String
    let url: URL
    let inApp: Bool

    init?(_ info: [AnyHashable: Any]) {
        guard let url = NoticeMessaging.link(info), let id = info["gcm.message_id"] as? String else { return nil }
        self.id = id
        self.url = url
        inApp = NoticeLink.shared.inApp(url: url.absoluteString, external: info["external"] as? String == "true")
    }
}

@MainActor
final class NoticePresentation: ObservableObject {
    static let shared = NoticePresentation()
    @Published private(set) var pending: PublicNotice?
    weak var player: VideoScreenModel?
    private var window: UIWindow?
    private weak var previousWindow: UIWindow?
    private var presentedID: String?
    private let openBrowser: (URL, @escaping (Bool) -> Void) -> Void
    private var leftForBrowser = false
    private var lastResponse: String?
    var isReading: Bool { pending != nil }

    init(openBrowser: @escaping (URL, @escaping (Bool) -> Void) -> Void = { url, completion in
        UIApplication.shared.open(url, completionHandler: completion)
    }) {
        self.openBrowser = openBrowser
    }

    func receive(_ response: UNNotificationResponse) {
        guard response.actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        receive(response.notification.request.content.userInfo)
    }

    func receive(_ info: [AnyHashable: Any]) {
        guard let notice = PublicNotice(info), notice.id != lastResponse else { return }
        leftForBrowser = false
        lastResponse = notice.id
        pending = notice
    }

    func closeForWidget(_ url: URL) {
        guard isReading, LibraryQrRouter.isLibraryQrURL(url) || AcademicWidgetRouter.tab(from: url) != nil else { return }
        close()
    }

    func handlePhase(_ phase: ScenePhase) {
        guard let notice = pending, notice.id == presentedID, !notice.inApp else { return }
        if phase != .active { leftForBrowser = true }
        if phase == .active && leftForBrowser { close() }
    }

    func presentIfNeeded(in activatedScene: UIWindowScene? = nil) {
        guard let notice = pending, notice.id != presentedID else { return }
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = activatedScene ?? scenes.first(where: { $0.activationState == .foregroundActive })
            ?? scenes.first(where: { $0.activationState == .foregroundInactive }) else { return }
        presentedID = notice.id
        player?.requestAutomaticPictureInPicture()
        if !notice.inApp {
            hideReader()
            openBrowser(notice.url) { opened in
                guard self.pending?.id == notice.id else { return }
                if !opened { return self.close() }
                // iPad 분할 화면 등에서 앱이 비활성화되지 않는 경우도 처리한다.
                Task { @MainActor in
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                    if self.pending?.id == notice.id && scene.activationState == .foregroundActive {
                        self.close()
                    }
                }
            }
            return
        }
        // 잠금 화면이나 기존 모달의 표시 상태를 변경하지 않는다.
        if window == nil { previousWindow = scene.keyWindow }
        let host = window ?? UIWindow(windowScene: scene)
        host.windowLevel = .normal + 1
        switch UserDefaults.standard.string(forKey: "appTheme") {
        case "dark": host.overrideUserInterfaceStyle = .dark
        case "light": host.overrideUserInterfaceStyle = .light
        default: host.overrideUserInterfaceStyle = .unspecified
        }
        host.rootViewController = UIHostingController(rootView: NavigationStack {
            PublicNoticeScreen(url: notice.url) { [weak self] in self?.close() }
        }.tint(KlasTheme.primary))
        window = host
        host.makeKeyAndVisible()
    }

    private func hideReader() {
        window?.isHidden = true
        window = nil
        previousWindow?.makeKey()
        previousWindow = nil
    }

    func close() {
        hideReader()
        leftForBrowser = false
        presentedID = nil
        pending = nil
    }
}

struct PublicNoticeScreen: View {
    let url: URL
    @Environment(\.dismiss) private var dismiss
    private let close: (() -> Void)?

    init(url: URL, close: (() -> Void)? = nil) {
        self.url = url
        self.close = close
    }

    @State private var navigation = PublicNoticeReader.Coordinator()
    @Environment(\.openURL) private var openURL

    @Environment(\.usesVerticalWebToolbar) private var verticalToolbar

    var body: some View {
        PublicNoticeReader(url: url, navigation: navigation)
            .ignoresSafeArea(.container, edges: .bottom)
            .background(KlasTheme.background.ignoresSafeArea(.container))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(verticalToolbar ? .visible : .hidden, for: .navigationBar)
            .toolbar {
                if verticalToolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button(action: goBack) { Label("뒤로", systemImage: "chevron.left") }
                            .accessibilityIdentifier("toolbar_web_back")
                    }
                    ToolbarItem(placement: .klasPinnedTrailing) {
                        Button(action: openInBrowser) { Label("다른 브라우저로 열기", systemImage: "arrow.up.right.square") }
                            .accessibilityIdentifier("public_notice_browser")
                    }
                }
            }
            .overlay(alignment: .top) {
                if !verticalToolbar {
                    HStack {
                        FloatingWebButton(systemImage: "chevron.left", action: goBack)
                            .accessibilityLabel("뒤로")
                            .accessibilityIdentifier("floating_web_back")
                        Spacer()
                        FloatingWebButton(systemImage: "arrow.up.right.square", action: openInBrowser)
                            .accessibilityLabel("다른 브라우저로 열기")
                            .accessibilityIdentifier("public_notice_browser")
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 4)
                }
            }
    }

    private func goBack() {
        if let view = navigation.view, view.canGoBack { view.goBack() }
        else if let close { close() }
        else { dismiss() }
    }

    private func openInBrowser() {
        let current = navigation.view?.url
        openURL(current.flatMap {
            NoticeLink.shared.inApp(url: $0.absoluteString, external: false) ? $0 : nil
        } ?? url)
    }
}

private struct PublicNoticeReader: UIViewRepresentable {
    let url: URL
    let navigation: Coordinator

    func makeCoordinator() -> Coordinator { navigation }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let view = WKWebView(frame: .zero, configuration: config)
        context.coordinator.view = view
        view.navigationDelegate = context.coordinator
        view.allowsBackForwardNavigationGestures = true
        view.load(URLRequest(url: url))
        return view
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.stopLoading()
        uiView.navigationDelegate = nil
        coordinator.view = nil
    }

    final class Coordinator: NSObject, WKNavigationDelegate {
        weak var view: WKWebView?

        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            guard let url = action.request.url else { return decisionHandler(.cancel) }
            if action.targetFrame?.isMainFrame == false {
                let allowed = url.absoluteString == "about:blank" || NoticeLink.shared.inApp(url: url.absoluteString, external: false)
                return decisionHandler(allowed ? .allow : .cancel)
            }
            if NoticeLink.shared.inApp(url: url.absoluteString, external: false) {
                if action.shouldPerformDownload {
                    decisionHandler(.cancel)
                    UIApplication.shared.open(url)
                } else if action.targetFrame == nil {
                    decisionHandler(.cancel)
                    webView.load(action.request)
                } else { decisionHandler(.allow) }
                return
            }
            decisionHandler(.cancel)
            if action.navigationType == .linkActivated, url.scheme == "https", url.host != nil,
               url.user == nil, url.password == nil, url.port == nil {
                UIApplication.shared.open(url)
            }
        }

        func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                     decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
            let disposition = (response.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition")
            guard response.isForMainFrame, let url = response.response.url,
                  NoticeLink.shared.inApp(url: url.absoluteString, external: false),
                  !response.canShowMIMEType || disposition?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased().hasPrefix("attachment") == true else {
                return decisionHandler(.allow)
            }
            decisionHandler(.cancel)
            UIApplication.shared.open(url)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            guard let url = webView.url, NoticeLink.shared.inApp(url: url.absoluteString, external: false),
                  url.lastPathComponent == "notice.jsp" else { return }
            webView.evaluateJavaScript(KlasWebAutomationScripts.shared.makeNoticeScrollable().reveal())
        }
    }
}
