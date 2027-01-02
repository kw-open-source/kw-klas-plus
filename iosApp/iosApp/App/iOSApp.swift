import Shared
import SwiftUI

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(ReminderAppDelegate.self) private var reminderDelegate
    fileprivate static let installStartupServices: Void = {
        _ = HomeCoordinator.platformUserAgent()
        IosAcademicWidgets.companion.installDemoLifecycle(reloader: IosAcademicWidgetReloader())
        AcademicSpotlightIndexer.shared.installObservers()
        AcademicSpotlightIndexer.shared.reconcileIfNeeded()
        SentryTelemetry.start()
        AcademicReminderHost.shared.install()
    }()

    var body: some Scene {
        WindowGroup {
            Group {
                #if DEBUG
                if M6011UITestConfiguration.isEnabled {
                    M6011FixtureRootView()
                        .task { _ = Self.installStartupServices }
                        .environment(\.dynamicTypeSize, M6011UITestConfiguration.dynamicTypeSize)
                } else {
                    LaunchHostView()
                }
                #else
                LaunchHostView()
                #endif
            }
                .tint(KlasTheme.primary)
                .background(KlasTheme.background)
        }
    }
}

private struct LaunchHostView: View {
    @StateObject private var access = LaunchAccess()
    @ObservedObject private var notices = NoticePresentation.shared
    @Environment(\.scenePhase) private var scenePhase
    @State private var startupMounted = false
    @State private var splashVisible = true
    @State private var skipsLaunchSplash = false
    @State private var pendingURL: URL?

    var body: some View {
        ZStack {
            if let notice = access.state.notice {
                LaunchNoticeView(notice: notice, state: access.state, retry: access.gate.retry) {
                    access.gate.bypass()
                }
            } else if startupMounted {
                StartupRootView(splashVisible: $splashVisible, pendingURL: $pendingURL)
                    .environmentObject(access)
            }
            if access.state.notice == nil && !skipsLaunchSplash {
                LaunchOverlay(loading: splashVisible)
                    .zIndex(1)
            }
        }
        .background(KlasTheme.background.ignoresSafeArea())
        .onChange(of: access.state.notice != nil) { blocked in
            if blocked { splashVisible = true }
        }
        .onOpenURL { url in
            if LibraryQrRouter.isLibraryQrURL(url) {
                skipsLaunchSplash = true
            }
            pendingURL = url
            notices.closeForWidget(url)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIScene.didActivateNotification)) { event in
            if let scene = event.object as? UIWindowScene { notices.presentIfNeeded(in: scene) }
        }
        .onChange(of: scenePhase) { phase in
            notices.handlePhase(phase)
            if phase == .active { AcademicSpotlightIndexer.shared.reconcileIfNeeded() }
        }
        .task(id: scenePhase == .active ? notices.pending?.id : nil) {
            if scenePhase == .active { notices.presentIfNeeded() }
        }
        .task(id: notices.isReading || scenePhase != .active ? nil : skipsLaunchSplash) {
            access.start()
            guard scenePhase == .active, !startupMounted, !notices.isReading else { return }
            // 첫 로고 프레임이 표시될 여유를 준 뒤 앱 의존성을 초기화한다.
            if !skipsLaunchSplash {
                do { try await Task.sleep(nanoseconds: 32_000_000) } catch { return }
            }
            guard !Task.isCancelled, scenePhase == .active, !notices.isReading else { return }
            _ = iOSApp.installStartupServices
            startupMounted = true
        }
    }
}

private struct LaunchOverlay: View {
    let loading: Bool
    @State private var finished = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            if loading || !finished {
                LaunchSplashView(playEntrance: !finished) {
                    finished = true
                }
                .accessibilityIdentifier("authentication_loading")
                .transition(.opacity)
            }
        }
        .animation(reduceMotion ? nil : .easeOut(duration: 0.24), value: loading || !finished)
    }
}

@MainActor
final class LaunchAccess: ObservableObject {
    let gate = LaunchGate()
    weak var controller: AuthSessionController?
    @Published private(set) var state = GateState(notice: nil, retrying: false, rateLimited: false)

    func start() {
        gate.start { [weak self] next in
            guard let self else { return }
            if next.notice != nil && self.state.notice == nil {
                self.controller?.cancelStartup()
            }
            self.state = next
        }
    }
}

private struct LaunchNoticeView: View {
    let notice: LaunchNotice
    let state: GateState
    let retry: () -> Void
    let bypass: () -> Void

    var body: some View {
        VStack(spacing: 24) {
            GeometryReader { geometry in
                ScrollView {
                    VStack(spacing: 18) {
                        Image("LaunchPang")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 80, height: 100)
                            .accessibilityHidden(true)
                        Text(verbatim: notice.title).font(.title2.bold())
                        Text(verbatim: notice.message).foregroundStyle(.secondary)
                        if let end = notice.endLabel, !end.isEmpty {
                            Text("종료 예정  \(end)").font(.footnote).foregroundStyle(.secondary)
                        }
                    }
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity, minHeight: geometry.size.height)
                }
            }
            VStack(spacing: 8) {
                Button(action: retry) {
                    Text(verbatim: state.retryLabel)
                        .font(.headline).frame(maxWidth: .infinity).padding(.vertical, 10)
                }
                .disabled(!state.canRetry)
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.roundedRectangle(radius: 14))
                if let label = notice.buttonText {
                    Button(action: bypass) {
                        Text(verbatim: label)
                            .font(.subheadline)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .foregroundStyle(.secondary)
                }
            }
            .disabled(state.retrying)
        }
        .padding(24)
        .background(KlasTheme.background.ignoresSafeArea())
    }
}
