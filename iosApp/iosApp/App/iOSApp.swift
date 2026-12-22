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
    @State private var startupMounted = false
    @State private var splashVisible = true
    @State private var skipsLaunchSplash = false
    @State private var pendingURL: URL?

    var body: some View {
        ZStack {
            if startupMounted {
                StartupRootView(splashVisible: $splashVisible, pendingURL: $pendingURL)
            }
            if !skipsLaunchSplash {
                LaunchOverlay(loading: splashVisible)
                    .zIndex(1)
            }
        }
        .background(KlasTheme.background.ignoresSafeArea())
        .onOpenURL { url in
            if LibraryQrRouter.isLibraryQrURL(url) {
                skipsLaunchSplash = true
            }
            pendingURL = url
        }
        .task(id: skipsLaunchSplash) {
            guard !startupMounted else { return }
            // 첫 로고 프레임이 표시될 여유를 준 뒤 앱 의존성을 초기화한다.
            if !skipsLaunchSplash {
                do { try await Task.sleep(nanoseconds: 32_000_000) } catch { return }
            }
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
