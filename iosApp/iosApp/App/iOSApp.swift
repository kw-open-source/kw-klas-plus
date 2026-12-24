import Shared
import SwiftUI

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(ReminderAppDelegate.self) private var reminderDelegate
    fileprivate static let installStartupServices: Void = {
        IosAcademicWidgets.companion.installDemoLifecycle(reloader: IosAcademicWidgetReloader())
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
    @ObservedObject private var notices = NoticePresentation.shared
    @Environment(\.scenePhase) private var scenePhase
    @State private var startupMounted = false
    @State private var splashVisible = true

    var body: some View {
        ZStack {
            if startupMounted {
                StartupRootView(splashVisible: $splashVisible)
            }
            LaunchOverlay(loading: splashVisible)
                .zIndex(1)
        }
        .background(KlasTheme.background.ignoresSafeArea())
        .onReceive(NotificationCenter.default.publisher(for: UIScene.didActivateNotification)) { event in
            if let scene = event.object as? UIWindowScene { notices.presentIfNeeded(in: scene) }
        }
        .onChange(of: scenePhase) { phase in
            notices.handlePhase(phase)
        }
        .task(id: scenePhase == .active ? notices.pending?.id : nil) {
            if scenePhase == .active { notices.presentIfNeeded() }
        }
        .task(id: scenePhase == .active && !notices.isReading) {
            guard scenePhase == .active, !startupMounted, !notices.isReading else { return }
            // 첫 로고 프레임이 표시될 여유를 준 뒤 앱 의존성을 초기화한다.
            do { try await Task.sleep(nanoseconds: 32_000_000) } catch { return }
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
