import Shared
import SwiftUI
import UIKit

@MainActor
private final class StartupControllers: ObservableObject {
    let auth: AuthSessionController
    let lock: AppLockController
    let library: LibraryQrController

    init() {
        let auth = AuthSessionController()
        let lock = AppLockController(store: auth.authRuntime.dependencies.appLockStore)
        self.auth = auth
        self.lock = lock
        library = LibraryQrController(
            service: auth.authRuntime.dependencies.libraryService,
            appLock: lock,
            isSessionAuthenticated: { [weak auth] in auth?.phase == .authenticated }
        )
    }
}

struct StartupRootView: View {
    @Binding var splashVisible: Bool
    @Binding var pendingURL: URL?
    @StateObject private var controllers = StartupControllers()

    var body: some View {
        StartupContent(splashVisible: $splashVisible, pendingURL: $pendingURL,
                       controller: controllers.auth, appLock: controllers.lock, libraryQr: controllers.library)
    }
}

private struct StartupContent: View {
    @EnvironmentObject private var access: LaunchAccess
    @Binding var splashVisible: Bool
    @Binding var pendingURL: URL?
    @ObservedObject private var noticePresentation = NoticePresentation.shared
    @State private var needsNoticeRefresh = true
    @State private var supportSummary: String?
    @ObservedObject var controller: AuthSessionController
    @ObservedObject var appLock: AppLockController
    @ObservedObject var libraryQr: LibraryQrController
    @StateObject private var academicWidgets = AcademicWidgetOpenController()
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase

    private var showsStartupSplash: Bool {
        switch controller.phase {
        case .checkingNetwork, .bootstrapping, .blocked: true
        case .authenticating: controller.loginState.step != .authenticating
        case .needsCredentials, .setup, .authenticated: false
        }
    }

    var body: some View {
        ZStack {
            if controller.phase == .authenticated {
                HomeRootView(
                    authRuntime: controller.authRuntime,
                    fromOnboarding: controller.loginState.step == .complete,
                    onLogout: { controller.handleHomeLogout() },
                    onSessionExpired: { controller.handleHomeSessionExpired() }
                )
                .environmentObject(academicWidgets)
                .protectedHomeContent(isHidden: shouldHideHome)
                .transition(.identity)
            } else if !showsStartupSplash {
                loginFlow.transition(.identity)
            }
        }
        .background(KlasTheme.background.ignoresSafeArea())
        .onChange(of: showsStartupSplash) { visible in
            withAnimation(reduceMotion || controller.phase == .authenticated ? nil : .easeOut(duration: 0.24)) {
                splashVisible = visible
            }
        }
        .task(id: isSessionAuthenticated && scenePhase == .active && !noticePresentation.isReading) {
            guard isSessionAuthenticated, scenePhase == .active, !noticePresentation.isReading, needsNoticeRefresh else { return }
            await Task.yield()
            guard !Task.isCancelled, !noticePresentation.isReading else { return }
            needsNoticeRefresh = false
            NoticeMessaging.shared.foreground()
        }
        .environmentObject(appLock)
        .environmentObject(libraryQr)
        .libraryQrHost(libraryQr, colorScheme: lockColorScheme)
        .overlay {
            AppUpdatePrompt(enabled: isSessionAuthenticated && !shouldHideHome && appLock.mode == nil
                && libraryQr.presentedSheet == nil && !libraryQr.addWidgetAlertPresented)
        }
        .alert(blockedAlertTitle, isPresented: blockedAlertPresented) {
            blockedAlertButtons
        } message: {
            Text(blockedAlertMessage)
        }
        .alert(LoginFailureNotices.shared.SUPPORT_TITLE, isPresented: Binding(
            get: { supportSummary != nil },
            set: { if !$0 { supportSummary = nil } }
        ), presenting: supportSummary) { summary in
            Button(LoginFailureNotices.shared.OPEN_EMAIL) {
                openLoginSupportEmail(summary)
                dismissLoginFailure()
            }
            Button("취소", role: .cancel) { supportSummary = nil }
        } message: { _ in
            Text(LoginFailureNotices.shared.SUPPORT_MESSAGE)
        }
        .accessibilityIdentifier(isBlocked ? "auth_alert" : "")
        .fullScreenCover(item: lockCoverMode, onDismiss: appLock.coverDidDismiss) { _ in
            LockScreenView(controller: appLock)
                .preferredColorScheme(lockColorScheme)
                .onAppear { appLock.coverDidAppear() }
        }
        .task {
            guard access.state.notice == nil else { return }
            access.controller = controller
            await Task.yield()
            guard !Task.isCancelled, access.state.notice == nil else { return }
            controller.setAppActive(scenePhase == .active)
            controller.start()
            openPendingURL()
            if scenePhase == .active { AcademicReminderHost.shared.foreground() }
            applyAppLock(for: scenePhase)
        }
        .onChange(of: scenePhase) { phase in
            if phase == .active { AcademicReminderHost.shared.foreground() }
            if phase == .background {
                needsNoticeRefresh = true
                AcademicReminderHost.shared.scheduleRefresh()
            }
            controller.setAppActive(phase == .active)
            libraryQr.handleScenePhase(phase)
            applyAppLock(for: phase)
        }
        .onChange(of: controller.phase) { phase in
            if phase == .authenticated {
                applyAppLock(for: scenePhase)
                academicWidgets.consumeIfPossible(
                    isAuthenticated: true,
                    appLock: appLock
                )
            } else {
                needsNoticeRefresh = true
                academicWidgets.detachHost()
                if !isRestoringSession { academicWidgets.clearPending() }
                appLock.dismissUnlockCover()
            }
            if !isRestoringSession { libraryQr.consumePendingWidgetSettings() }
        }
        .onChange(of: noticePresentation.isReading) { reading in
            if !reading && scenePhase == .active { applyAppLock(for: .active) }
        }
        .onChange(of: pendingURL) { _ in
            openPendingURL()
        }
    }

    private func openPendingURL() {
        guard let url = pendingURL else { return }
        pendingURL = nil
        if academicWidgets.handleOpenURL(url, isAuthenticated: isSessionAuthenticated, appLock: appLock) {
            return
        }
        _ = libraryQr.handleOpenURL(url, isRestoringSession: isRestoringSession)
    }

    private var isRestoringSession: Bool {
        switch controller.phase {
        case .checkingNetwork, .bootstrapping, .authenticating: true
        case .authenticated, .needsCredentials, .setup, .blocked: false
        }
    }

    private var shouldHideHome: Bool {
        libraryQr.isQrBypassActive || (appLock.store.isEnabled() && (scenePhase != .active || !appLock.store.isUnlocked))
    }

    private var loginFlow: some View {
        LoginView(
            state: $controller.loginState,
            toastMessage: controller.toastMessage,
            onStartClick: { controller.beginFunnelFromOnboarding() },
            onOpenURL: { controller.openLoginURL($0) },
            onFunnelContinue: { controller.continueFunnel() },
            onFunnelBack: { controller.backFunnel() },
            onLibrarySave: { controller.saveLibrary() },
            onLibrarySkip: { controller.skipLibrary() },
            onFunnelFinish: { controller.finishFunnel() },
            onStudentIdChange: { controller.updateStudentId($0) },
            canReturnToOnboarding: controller.canReturnToOnboarding
        )
        .fullScreenCover(
            item: Binding(
                get: { controller.presentedLinkURL.map { PresentedLinkURL(url: $0) } },
                set: { controller.presentedLinkURL = $0?.url }
            )
        ) { item in
            LinkWebViewScreen(url: item.url, onDismiss: { controller.dismissLinkWeb() })
        }
    }

    private var isSessionAuthenticated: Bool {
        controller.phase == .authenticated
    }

    private var lockCoverMode: Binding<AppLockController.Mode?> {
        Binding(
            get: {
                AppLockCoverPolicy.coverMode(
                    isSessionAuthenticated: isSessionAuthenticated,
                    isQrBypassActive: libraryQr.isQrBypassActive,
                    mode: appLock.mode,
                    allowsOnboardingSetup: controller.phase == .setup && (controller.loginState.step == .appLock || controller.loginState.step == .agreements)
                )
            },
            set: { proposed in
                appLock.mode = AppLockCoverPolicy.assignedMode(
                    isQrBypassActive: libraryQr.isQrBypassActive,
                    current: appLock.mode,
                    proposed: proposed
                )
            }
        )
    }

    private func applyAppLock(for phase: ScenePhase) {
        if phase == .background {
            appLock.handleScenePhase(phase)
            return
        }
        if phase == .active {
            appLock.reconcileBackgroundLock()
        }
        guard isSessionAuthenticated, !noticePresentation.isReading, !libraryQr.isQrBypassActive else { return }
        appLock.handleScenePhase(phase)
    }

    private var lockColorScheme: ColorScheme? {
        switch controller.authRuntime.dependencies.stringPreference(key: "appTheme") {
        case "dark": return .dark
        case "light": return .light
        default: return nil
        }
    }

    private var isBlocked: Bool {
        if case .blocked = controller.phase { return true }
        return false
    }

    private var blockedAlertPresented: Binding<Bool> {
        Binding(
            get: { !libraryQr.isQrBypassActive && supportSummary == nil && (isBlocked || controller.loginFailureNotice != nil) },
            set: { _ in }
        )
    }

    private var blockedAlertTitle: String {
        if let notice = controller.loginFailureNotice { return notice.title }
        guard case .blocked(let reason) = controller.phase else { return "" }
        switch reason {
        case .noNetwork:
            return "네트워크 연결 오류"
        case .loginFailed:
            return "로그인 실패"
        case .storageFailure:
            return "저장 오류"
        }
    }

    private var blockedAlertMessage: String {
        if let notice = controller.loginFailureNotice { return notice.message }
        guard case .blocked(let reason) = controller.phase else { return "" }
        switch reason {
        case .noNetwork:
            return "네트워크 연결 상태를 확인해주세요."
        case .loginFailed:
            return "알 수 없는 오류로 인해 로그인에 실패했어요. 먼저 기기의 네트워크 상태가 불안정한지 확인 후 다시 시도해보세요. 어쩌면 전체적인 서버 장애가 발생했을 수도 있어요. 이 경우 담당자가 빠르게 대응하고 있을거예요."
        case .storageFailure:
            return "로그인 상태를 저장하지 못했습니다. 다시 시도해 주세요."
        }
    }

    @ViewBuilder
    private var blockedAlertButtons: some View {
        if let notice = controller.loginFailureNotice {
            if notice.webAction {
                Button(LoginFailureNotices.shared.OPEN_KLAS) {
                    if let url = URL(string: KlasUrls.shared.KLAS_BASE) { controller.openExternal(url) }
                    dismissLoginFailure()
                }
                if isBlocked && notice.diagnosticSummary != nil {
                    Button("다시 시도") {
                        controller.loginFailureNotice = nil
                        controller.handleBlockedAction(.retry)
                    }
                } else {
                    Button("닫기", role: .cancel) { dismissLoginFailure() }
                }
            } else {
                Button("확인") { dismissLoginFailure() }
            }
            if let summary = notice.diagnosticSummary {
                Button(LoginFailureNotices.shared.CONTACT) {
                    supportSummary = summary
                }
            }
        } else if case .blocked(let reason) = controller.phase {
            switch reason {
            case .noNetwork:
                Button("확인") { controller.handleBlockedAction(.dismissNoNetwork) }
            case .loginFailed:
                Button("다시 시도") { controller.handleBlockedAction(.retry) }
                Button("서버 상태 확인") { controller.handleBlockedAction(.openStatus) }
                Button("앱 종료", role: .destructive) {
                    controller.handleBlockedAction(.wipeAndExit)
                }
            case .storageFailure:
                Button("다시 시도") { controller.handleBlockedAction(.retry) }
            }
        }
    }

    private func dismissLoginFailure() {
        supportSummary = nil
        controller.loginFailureNotice = nil
        if isBlocked { controller.handleBlockedAction(.goToLogin) }
    }

    private func openLoginSupportEmail(_ summary: String) {
        var components = URLComponents()
        components.scheme = "mailto"
        components.path = LoginFailureNotices.shared.SUPPORT_EMAIL
        components.queryItems = [
            URLQueryItem(name: "subject", value: "KLAS+ 로그인 문의"),
            URLQueryItem(name: "body", value: summary)
        ]
        if let url = components.url { UIApplication.shared.open(url) }
    }

}

private struct PresentedLinkURL: Identifiable {
    let url: URL
    var id: String { url.absoluteString }
}
