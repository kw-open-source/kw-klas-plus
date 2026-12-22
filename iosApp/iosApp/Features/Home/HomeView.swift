import Shared
import SwiftUI

struct HomeView: View {
    @ObservedObject var holder: WebViewHolder
    @ObservedObject var coordinator: HomeCoordinator
    var fromOnboarding = false
    @State private var enteredHome = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var containerTabBarHeight: CGFloat?

    var body: some View {
        ZStack {
            if holder.isDisposed {
                Color.clear
            } else {
                webSurface
            }
            if coordinator.entryRenderTimedOut {
                HomeFailureView(message: "홈 화면을 준비하지 못했어요. 다시 시도해 주세요.") {
                    coordinator.reloadCurrentTab()
                }
            } else if !coordinator.isPageLoading, case let .failed(_, category) = holder.navigationState.loadPhase {
                HomeFailureView(
                    message: HomeCoordinator.pageLoadFailureMessage(for: category),
                    onRetry: { coordinator.reloadCurrentTab() }
                )
            }
            if coordinator.isPageLoading {
                if enteredHome { KlasLoadingView(message: "불러오는 중") }
                else if !fromOnboarding {
                    HomeEntryLoadingView(fromOnboarding: false)
                        .transition(.opacity)
                        .zIndex(1)
                }
            }

        }
        .animation(reduceMotion ? nil : .easeOut(duration: 0.24), value: coordinator.isPageLoading)
        .webSurfaceTopBackground(
            dimmedBy: holder,
            minimumSheetOpacity: coordinator.currentTab == "notice" && coordinator.isWebBottomSheetOpen ? 0.4 : 0
        )
        .toolbar(.hidden, for: .navigationBar)
        .overlay(alignment: .bottom) {
            if !usesSystemTabContainer && !isTabBarHidden {
                NativeHomeSystemTabBar(
                    selectedTab: coordinator.currentTab == "calendar" ? "timetable" : coordinator.currentTab,
                    onSelect: coordinator.selectNativeTab
                )
                .homeSystemTabBarPlacement()
                .background { GeometryReader { proxy in
                    Color.clear.preference(key: HomeSystemTabBarHeightKey.self, value: proxy.size.height)
                } }
            }
        }
        .overlay {
            if coordinator.refreshPhase != .idle {
                HomeReloadOverlay()
            }
        }
        .webJavaScriptAlert(holder)
        .onAppear {
            updateScrollBounce(for: coordinator.currentTab)
        }
        .task(id: coordinator.isPageLoading) {
            if coordinator.isPageLoading { return }
            if case .ready = holder.navigationState.loadPhase, !coordinator.entryRenderTimedOut {
                enteredHome = true
            }
        }
        .onChange(of: coordinator.currentTab) { tab in
            updateScrollBounce(for: tab)
        }
        .webDownloadOverlay(holder)
        .onDisappear {
            coordinator.endIdCardModalIfNeeded()
        }
        .accessibilityIdentifier("home_view")
    }

    private var isTabBarHidden: Bool {
        coordinator.isPageLoading || coordinator.entryRenderTimedOut || coordinator.isWebBottomSheetOpen || coordinator.isSearchOverlayOpen
    }

    private var isWebAccessibilityHidden: Bool {
        coordinator.isPageLoading || coordinator.entryRenderTimedOut
            || coordinator.showYearHakgiPicker
            || coordinator.showOptionsMenu
            || coordinator.showDatePicker
            || holder.javaScriptAlertMessage != nil
            || holder.downloadProgress != nil
    }

    private var usesSystemTabContainer: Bool {
        guard #available(iOS 18.0, *) else { return false }
        return true
    }

    @ViewBuilder
    private var webSurface: some View {
        if #available(iOS 18.0, *) {
            HomeTabContainer(
                webView: holder.webView,
                selectedTab: coordinator.currentTab == "calendar" ? "timetable" : coordinator.currentTab,
                isTabBarHidden: isTabBarHidden,
                isWebAccessibilityHidden: isWebAccessibilityHidden,
                onSelect: coordinator.selectNativeTab,
                onBottomNavigationHeightChange: { containerTabBarHeight = $0 }
            )
            .id(holder.creationID)
            .ignoresSafeArea()
            .preference(key: HomeSystemTabBarHeightKey.self, value: isTabBarHidden ? nil : containerTabBarHeight)
        } else {
            overlayTabWebSurface
        }
    }

    private var overlayTabWebSurface: some View {
        WebViewContainer(webView: holder.webView)
            .webSurfaceLayout()
            .accessibilityLabel("KLAS+")
            .accessibilityHidden(isWebAccessibilityHidden)
    }

    private func updateScrollBounce(for tab: String) {
        guard !holder.isDisposed else { return }
        holder.webView.scrollView.bounces = tab != "feed"
    }
}

private struct HomeReloadOverlay: View {
    var body: some View {
        ZStack {
            KlasTheme.background.opacity(0.35)
                .ignoresSafeArea()
            VStack(spacing: 12) {
                ProgressView()
                    .controlSize(.large)
                    .tint(KlasTheme.primary)
                Text("새로고침 중")
                    .foregroundStyle(KlasTheme.onBackground)
            }
            .padding(24)
            .klasFloatingSurface(cornerRadius: 20)
            .accessibilityElement(children: .combine)
        }
        .accessibilityIdentifier("home_reload_overlay")
    }
}

extension View {
    func homeOverlays(_ coordinator: HomeCoordinator) -> some View {
        modifier(HomeOverlayModifier(coordinator: coordinator))
    }
}
