import Shared
import SwiftUI
import UIKit
import WebKit

struct HomeRootView: View {
    @StateObject private var coordinator: HomeCoordinator
    @EnvironmentObject private var appLock: AppLockController
    @EnvironmentObject private var libraryQr: LibraryQrController
    @EnvironmentObject private var academicWidgets: AcademicWidgetOpenController
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var showNoticePrompt = false
    @State private var openSettingsAfterPrompt = false
    @State private var bottomNavigationHeight: CGFloat?
    private let fromOnboarding: Bool
    private let onSessionExpired: () -> Void

    init(
        authRuntime: IosAuthRuntime,
        fromOnboarding: Bool = false,
        onLogout: @escaping () -> Void,
        onSessionExpired: @escaping () -> Void
    ) {
        _coordinator = StateObject(
            wrappedValue: HomeCoordinator(authRuntime: authRuntime, onLogout: onLogout)
        )
        self.fromOnboarding = fromOnboarding
        self.onSessionExpired = onSessionExpired
    }

    var body: some View {
        ZStack {
            // PiP 중 VideoView가 닫혀도 KLAS 원본 뷰어·플레이어 WKWebView를 UIWindow에 계속 연결해 둔다.
            BackgroundPipWebHost(model: coordinator.activeBackgroundVideoModel)
                .frame(width: 320, height: 180)
                .allowsHitTesting(false)
                .accessibilityHidden(true)

            NavigationStack(path: $coordinator.path) {
                homeContent
                    .navigationDestination(for: HomeDestination.self) { destination in
                        pushedScreen(destination)
                    }
            }
        }
        .interactivePopGesture()
        .preferredColorScheme(coordinator.colorScheme)
        .tint(KlasTheme.primary)
        .onAppear {
            coordinator.libraryQr = libraryQr
            academicWidgets.attach { [weak coordinator] in coordinator?.openWidgetTab($0) }
            coordinator.start()
            if NSClassFromString("XCTestCase") == nil { ContextualSetup.recordLaunch() }
            academicWidgets.consumeIfPossible(isAuthenticated: true, appLock: appLock)
            coordinator.onForeground()
        }
        .onChange(of: scenePhase) { phase in
            if phase == .active {
                coordinator.onForeground()
            }
            if let active = coordinator.activeVideoModel,
               coordinator.presentedVideoModel !== active {
                active.handleScenePhase(phase)
            }
        }
        .homeOverlays(coordinator)
        .onChange(of: coordinator.currentTab) { tab in
            if tab == "notice", coordinator.noticeRequest == nil, NoticeMessaging.shared.shouldOfferPrompt {
                showNoticePrompt = true
            }
        }
        .sheet(isPresented: $showNoticePrompt, onDismiss: {
            if openSettingsAfterPrompt {
                openSettingsAfterPrompt = false
                coordinator.noticeRequest = .init(keyword: "", enableOnEntry: true)
            }
        }) {
            NoticePromptSheet {
                openSettingsAfterPrompt = true
                showNoticePrompt = false
            }
            .onAppear { NoticeMessaging.shared.markPromptSeen() }
        }
        .sheet(item: $coordinator.noticeRequest) { request in
            NoticeSettingsView(enableOnEntry: request.enableOnEntry, initialKeyword: request.keyword)
        }
        .onPreferenceChange(HomeSystemTabBarHeightKey.self) { height in
            bottomNavigationHeight = height
            updateToastBottomNavigationHeight()
        }
        .onChange(of: coordinator.path.isEmpty) { _ in updateToastBottomNavigationHeight() }
        .onDisappear { ToastBanner.homeBottomNavigationHeight = nil }
        .overlay(alignment: .bottom) {
            ContextualSetupOverlay(setup: coordinator.contextualSetup, coordinator: coordinator, appLock: appLock, libraryQr: libraryQr,
                bottomNavigationHeight: bottomNavigationHeight)
        }
        .accessibilityHidden(showsOnboardingLoading)
        .overlay {
            ZStack {
                if showsOnboardingLoading {
                    HomeEntryLoadingView(fromOnboarding: true)
                        .transition(.opacity)
                }
            }
            .animation(reduceMotion ? nil : .easeOut(duration: 0.24), value: showsOnboardingLoading)
        }
    }

    private var showsOnboardingLoading: Bool {
        guard fromOnboarding else { return false }
        switch coordinator.bootstrapPhase {
        case .loading: return true
        case .ready: return coordinator.isWaitingForFirstHomeRender
        default: return false
        }
    }

    private func updateToastBottomNavigationHeight() {
        ToastBanner.homeBottomNavigationHeight = coordinator.path.isEmpty ? bottomNavigationHeight : nil
    }

    @ViewBuilder
    private var homeContent: some View {
        switch coordinator.bootstrapPhase {
        case .loading:
            initialLoading
        case .ready:
            if let holder = coordinator.homeHolder {
                HomeView(holder: holder, coordinator: coordinator, fromOnboarding: fromOnboarding)
            } else {
                initialLoading
            }
        case .emptyTerms:
            LinkView(
                url: ProductWebUrls.shared.notReady(),
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case .sessionExpired:
            HomeSessionExpiredView { coordinator.confirmSessionExpiry(onSessionExpired) }
        case .failed(let message):
            HomeFailureView(message: message, onRetry: {
                coordinator.reloadHome()
            })
        }
    }

    @ViewBuilder
    private var initialLoading: some View {
        if fromOnboarding { Color.clear }
        else { HomeEntryLoadingView(fromOnboarding: false) }
    }

    @ViewBuilder
    private func pushedScreen(_ destination: HomeDestination) -> some View {
        switch destination {
        case let .lecture(subjectId, subjectName, yearSemester):
            LectureView(
                subjectId: subjectId,
                subjectName: subjectName,
                yearSemester: yearSemester,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .boardList(path, title, subjectId, yearSemester):
            BoardView(
                mode: .list(title: title),
                path: path,
                subjectId: subjectId,
                yearSemester: yearSemester,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .boardView(path, boardNumber, masterNumber, subjectId, yearSemester):
            BoardView(
                mode: .view(boardNumber: boardNumber, masterNumber: masterNumber),
                path: path,
                subjectId: subjectId,
                yearSemester: yearSemester,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .task(path, subjectId, yearSemester):
            TaskView(
                path: path,
                subjectId: subjectId,
                yearSemester: yearSemester,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .lecturePlan(subjectId):
            LecturePlanView(
                subjectId: subjectId,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .video(subjectId, yearSemester):
            VideoView(
                subjectId: subjectId,
                yearSemester: yearSemester,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case let .publicNotice(url):
            PublicNoticeScreen(url: url)
                .navigationBarBackButtonHidden()
        case let .link(url):
            LinkView(
                url: url,
                sessionToken: coordinator.sessionToken,
                coordinator: coordinator
            )
        case .settings:
            SettingsView(coordinator: coordinator, appLock: appLock)
        }
    }
}

struct HomeEntryLoadingView: View {
    let fromOnboarding: Bool

    var body: some View {
        if fromOnboarding {
            ZStack {
                KlasTheme.background.ignoresSafeArea()
                FunnelGlow(animates: false)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .ignoresSafeArea(edges: .top)
                VStack(spacing: 24) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 80))
                        .foregroundStyle(KlasTheme.primary)
                    Text("모든 준비가 끝났어요").font(.title3.bold())
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("홈 피드를 불러오고 있어요").font(.footnote)
                    }.foregroundStyle(KlasTheme.onSurfaceVariant)
                }.foregroundStyle(KlasTheme.onBackground)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .accessibilityIdentifier("onboarding_completion_loading")
        } else {
            LaunchSplashView(playEntrance: false)
        }
    }
}

struct KlasLoadingView: View {
    var message: String

    var body: some View {
        ZStack {
            KlasTheme.background.ignoresSafeArea()
            VStack(spacing: 12) {
                ProgressView()
                    .controlSize(.large)
                    .tint(KlasTheme.primary)
                Text(message)
                    .font(.body)
                    .foregroundStyle(KlasTheme.onBackground)
            }
            .accessibilityElement(children: .combine)
        }
        .accessibilityIdentifier("klas_loading")
    }
}

struct HomeFailureView: View {
    var message: String
    var onRetry: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Text(message)
                .multilineTextAlignment(.center)
                .foregroundStyle(KlasTheme.onBackground)
            Button("다시 시도", action: onRetry)
                .buttonStyle(KlasInverseButtonStyle())
                .padding(.horizontal, 24)
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(KlasTheme.background.ignoresSafeArea())
    }
}

struct HomeSessionExpiredView: View {
    var onExit: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            Text("인증 오류")
                .font(.title3.weight(.semibold))
            Text("로그인 후 일정 시간이 지나 세션이 만료되었어요. 앱을 재시작하면 정상적으로 정보가 표시될 거예요.")
                .multilineTextAlignment(.center)
                .foregroundStyle(KlasTheme.onSurfaceVariant)
            Button("종료", action: onExit)
                .buttonStyle(KlasInverseButtonStyle())
                .padding(.horizontal, 24)
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(KlasTheme.background.ignoresSafeArea())
    }
}

private struct ContextualSetupOverlay: View {
    @ObservedObject var setup: ContextualSetup
    @ObservedObject var coordinator: HomeCoordinator
    @ObservedObject var appLock: AppLockController
    @ObservedObject var libraryQr: LibraryQrController
    let bottomNavigationHeight: CGFloat?
    @Environment(\.scenePhase) private var scenePhase
    @State private var completedAttempt: Int64?
    var body: some View {
        Group {
            if let kind = setup.suggestion, coordinator.bootstrapPhase == .ready, scenePhase == .active, coordinator.path.isEmpty,
               (kind != .library || coordinator.currentTab == "menu"),
               appLock.mode == nil, libraryQr.presentedSheet == nil, !coordinator.isIdCardModalActive,
               let bottomNavigationHeight,
               !coordinator.showOptionsMenu, !coordinator.showYearHakgiPicker, !coordinator.isWebBottomSheetOpen, !coordinator.isSearchOverlayOpen {
                SetupSuggestionCard(kind: kind, onClose: setup.dismiss, onAction: {
                    setup.dismiss()
                    switch kind {
                    case .library: libraryQr.presentSettingsFromSetupSuggestion()
                    case .appLock: appLock.presentContextualPasswordSetup { success in
                        coordinator.synchronizeLockSettings(appLock.store.currentSettings())
                        if success { coordinator.showToast("앱 잠금이 설정되었어요.") }
                    }
                    case .notifications: setup.configureNotifications(onFailure: coordinator.showToast)
                    }
                }, horizontalInset: HomeSystemTabBarMetrics.horizontalInset)
                .padding(.bottom, bottomNavigationHeight + HomeSystemTabBarMetrics.suggestionGap)
                .onAppear { setup.displayed(kind) }
            }
        }
        .sheet(item: $setup.notificationAttempt, onDismiss: {
            if let completedAttempt { IosReminderRuntime.shared.cancelConsent(attempt: completedAttempt) }
            completedAttempt = nil
        }) { attempt in
            DeadlineNotificationSettingsView(attempt: attempt.id, onCompleted: {
                coordinator.showToast("마감 알림이 설정되었어요.")
            }, showsCompletion: false)
            .onAppear { completedAttempt = attempt.id }
        }
    }
}

private struct NoticePromptSheet: View {
    @Environment(\.dismiss) private var dismiss
    let openSettings: () -> Void

    var body: some View {
        DeadlineNotificationSheetLayout(showsActions: true) {
            VStack(alignment: .leading, spacing: 12) {
                Text(NoticeCopy.shared.promptTitle)
                    .font(.title2.bold())
                    .accessibilityAddTraits(.isHeader)
                Text("게시판이나 키워드를 선택하면 관련 공지가 올라올 때 알려드려요.")
                    .font(.subheadline)
                    .foregroundStyle(KlasTheme.onSurfaceVariant)
                    .lineSpacing(3)
                HStack(spacing: 12) {
                    Image(systemName: "bell.badge.fill")
                        .font(.title3)
                        .foregroundStyle(KlasTheme.primary)
                        .frame(width: 44, height: 44)
                        .background(KlasTheme.primary.opacity(0.12), in: RoundedRectangle(cornerRadius: 14))
                        .accessibilityHidden(true)
                    VStack(alignment: .leading, spacing: 5) {
                        Text("알림 예시 · 학교 전체 공지")
                            .font(.caption).foregroundStyle(KlasTheme.onSurfaceVariant)
                        Text("교내 장학금 신청 안내").font(.subheadline.weight(.semibold))
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(KlasTheme.onSurfaceVariant.opacity(0.08), in: RoundedRectangle(cornerRadius: 18))
                .accessibilityElement(children: .combine)
                .padding(.vertical, 6)
            }
        } actions: {
            VStack(spacing: 6) {
                Button(action: openSettings) {
                    Text(NoticeCopy.shared.promptAction).frame(maxWidth: .infinity)
                }
                .buttonStyle(KlasInverseButtonStyle(enabled: true))
                Button { dismiss() } label: {
                    Text("나중에").font(.subheadline.weight(.medium))
                        .foregroundStyle(KlasTheme.onSurfaceVariant)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
    }
}

private struct BackgroundPipWebHost: UIViewRepresentable {
    let model: VideoScreenModel?

    func makeUIView(context: Context) -> BackgroundPipHostContainerView {
        let view = BackgroundPipHostContainerView()
        view.isUserInteractionEnabled = false
        view.alpha = 0.01
        view.clipsToBounds = true
        return view
    }

    func updateUIView(_ uiView: BackgroundPipHostContainerView, context: Context) {
        uiView.sync(model: model)
    }

    static func dismantleUIView(_ uiView: BackgroundPipHostContainerView, coordinator: ()) {
        uiView.sync(model: nil)
    }
}

private final class BackgroundPipHostContainerView: UIView {
    private weak var hostedModel: VideoScreenModel?
    private var ownedWebViews: [WKWebView] = []

    func sync(model: VideoScreenModel?) {
        hostedModel = model
        let desired: [WKWebView]
        if let model {
            let holders = model.isUsingEmbeddedKlasPlayer
                ? [model.klasHolder]
                : [model.klasHolder, model.videoHolder]
            desired = holders
                .filter { !$0.isDisposed }
                .map(\.webView)
        } else {
            desired = []
        }

        for webView in ownedWebViews where !desired.contains(where: { $0 === webView }) {
            if webView.superview === self {
                webView.removeFromSuperview()
            }
        }

        for webView in desired {
            attach(webView)
        }
        ownedWebViews = desired

        if let model {
            // NavigationStack pop 애니메이션이 끝난 뒤 webView가 떨어지는 경우를 한 번 더 보정한다.
            DispatchQueue.main.async { [weak self, weak model] in
                guard let self, let model, self.hostedModel === model else { return }
                let holders = model.isUsingEmbeddedKlasPlayer
                    ? [model.klasHolder]
                    : [model.klasHolder, model.videoHolder]
                for holder in holders where !holder.isDisposed {
                    let webView = holder.webView
                    if webView.superview == nil {
                        self.attach(webView)
                    }
                }
            }
        }
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        for webView in ownedWebViews where webView.superview === self {
            webView.frame = bounds
        }
    }

    private func attach(_ webView: WKWebView) {
        if webView.superview !== self {
            addSubview(webView)
        }
        webView.alpha = 1
        webView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        webView.frame = bounds
    }
}
