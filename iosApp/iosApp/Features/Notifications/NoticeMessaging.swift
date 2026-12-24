import CryptoKit
import FirebaseCore
import FirebaseMessaging
import SafariServices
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
    @Published var destination: URL?
    lazy var controller: NoticeController = {
        let dependencies = IosSharedDependencies.companion.create(defaults: .standard, secureStore: nil, cookieStore: nil)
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
        guard info["gcm.message_id"] != nil, !DemoSession.shared.active else { return nil }
        var data = [String: String]()
        for (key, value) in info {
            if let name = key as? String, let text = value as? String { data[name] = text }
        }
        guard let value = NoticeLink.shared.validate(data: data) else { return nil }
        return URL(string: value)
    }
}

struct NoticeBrowser: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> SFSafariViewController { SFSafariViewController(url: url) }
    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}
}

struct NoticeNavigation: ViewModifier {
    @ObservedObject var messaging = NoticeMessaging.shared
    let unlocked: Bool
    func body(content: Content) -> some View {
        content.sheet(isPresented: Binding(get: { unlocked && messaging.destination != nil }, set: {
            if !$0 { messaging.destination = nil }
        })) {
            if let url = messaging.destination { NoticeBrowser(url: url) }
        }
    }
}
