import SwiftUI
import UIKit
import WebKit
import XCTest
@testable import kw_klas_plus

@available(iOS 18.0, *)
@MainActor
final class HomeTabControllerTests: XCTestCase {
    private var window: UIWindow?
    private var holders: [WebViewHolder] = []

    override func tearDown() {
        window?.isHidden = true
        window?.rootViewController = nil
        window = nil
        holders.forEach { $0.dispose() }
        holders.removeAll()
        super.tearDown()
    }

    func testSelectingEachTabMovesSameWebViewIntoSelectedContent() throws {
        let holder = WebViewHolder()
        let creationID = holder.creationID
        let webView = holder.webView
        let controller = try makeHostedController(holder: holder, initialTab: "feed")

        for tab in HomeTabController.tabIDs + ["feed"] {
            controller.select(tab)
            waitUntil {
                controller.selectedTab?.identifier == tab &&
                    webView.superview === controller.selectedViewController?.view &&
                    webView.window != nil
            }
            let content = try XCTUnwrap(controller.selectedViewController)
            XCTAssertEqual(controller.selectedTab?.identifier, tab)
            XCTAssertTrue(controller.webView === webView)
            XCTAssertTrue(webView.superview === content.view, "탭 \(tab)")
            XCTAssertNotNil(webView.window)
            XCTAssertTrue(content.contentScrollView(for: .bottom) === webView.scrollView)
        }
        XCTAssertEqual(holder.creationID, creationID)
        XCTAssertEqual(countWebViews(in: controller.view), 1)
    }

    func testProgrammaticSelectionDoesNotReportNativeSelection() throws {
        var selected: [String] = []
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed") { selected.append($0) }

        controller.select("notice")
        controller.select("unknown")
        pumpRunLoop()

        XCTAssertEqual(controller.selectedTab?.identifier, "notice")
        XCTAssertEqual(selected, [])
    }

    func testUserSelectionReportsTabIdentifier() throws {
        var selected: [String] = []
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed") { selected.append($0) }
        let menu = try XCTUnwrap(controller.tabs.first { $0.identifier == "menu" })

        controller.tabBarController(controller, didSelectTab: menu, previousTab: controller.tabs.first)

        XCTAssertEqual(selected, ["menu"])
    }

    func testEmptyInitialTabFallsBackToFirstTab() throws {
        let holder = WebViewHolder()
        let controller = try makeHostedController(holder: holder, initialTab: "")

        XCTAssertEqual(controller.selectedTab?.identifier, "feed")
        waitUntil { holder.webView.superview === controller.selectedViewController?.view }
        XCTAssertTrue(holder.webView.superview === controller.selectedViewController?.view)
    }

    func testDetachOnlyRemovesWebViewOwnedByController() throws {
        let holder = WebViewHolder()
        let old = try makeHostedController(holder: holder, initialTab: "feed")
        let replacement = HomeTabController(webView: holder.webView, initialTab: "timetable", onSelect: { _ in })
        window?.rootViewController = replacement
        waitUntil { holder.webView.isDescendant(of: replacement.view) }

        old.detachWebViewIfOwned()

        XCTAssertTrue(holder.webView.isDescendant(of: replacement.view))
        replacement.detachWebViewIfOwned()
        XCTAssertNil(holder.webView.superview)
    }

    private func hasSideBar(_ traits: UITraitCollection) -> Bool {
        #if compiler(>=6.4.1)
        if #available(iOS 27.1, *) { return traits.verticalBarEdge != .unspecified }
        #endif
        return false
    }

    func testExtraHomeInsetOnlyForWideSideBarLayout() {
        let wide = CGSize(width: 951, height: 669)
        let narrow = CGSize(width: 466, height: 678)
        XCTAssertEqual(HomeTabController.extraHomeInset(size: wide, safeTop: 0, hasSideBar: true), 16)
        XCTAssertEqual(HomeTabController.extraHomeInset(size: wide, safeTop: 24, hasSideBar: true), 0)
        XCTAssertEqual(HomeTabController.extraHomeInset(size: narrow, safeTop: 0, hasSideBar: true), 0)
        XCTAssertEqual(HomeTabController.extraHomeInset(size: wide, safeTop: 0, hasSideBar: false), 0)
    }

    private func expectedTop(in controller: HomeTabController) -> CGFloat {
        let inset = controller.view.safeAreaInsets.top
        if hasSideBar(controller.traitCollection), controller.view.bounds.width > controller.view.bounds.height {
            return max(16, inset)
        }
        return inset
    }

    func testWebViewStartsBelowStatusBarAndExtendsBehindTabBars() throws {
        let holder = WebViewHolder()
        let controller = try makeHostedController(holder: holder, initialTab: "feed")
        let content = try XCTUnwrap(controller.selectedViewController)
        controller.view.layoutIfNeeded()

        let statusBarInset = controller.view.safeAreaInsets.top
        let sideInsets = content.view.safeAreaInsets
        XCTAssertGreaterThan(max(statusBarInset, sideInsets.left, sideInsets.right), 0)
        XCTAssertEqual(holder.webView.frame.minY, expectedTop(in: controller), accuracy: 0.5)
        XCTAssertEqual(holder.webView.frame.maxY, content.view.bounds.maxY, accuracy: 0.5)
        XCTAssertEqual(holder.webView.frame.width, content.view.bounds.width - sideInsets.left - sideInsets.right, accuracy: 0.5)
    }

    func testWebViewTopStaysBelowStatusBarAcrossTabSwitches() throws {
        let holder = WebViewHolder()
        let controller = try makeHostedController(holder: holder, initialTab: "feed")

        for tab in HomeTabController.tabIDs {
            controller.select(tab)
            pumpRunLoop()
            controller.view.layoutIfNeeded()
            let frame = holder.webView.convert(holder.webView.bounds, to: controller.view)
            XCTAssertEqual(frame.minY, expectedTop(in: controller), accuracy: 0.5, "탭 \(tab)")
        }
    }

    func testTabsCannotBeRemovedOrReorderedByUser() throws {
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed")

        XCTAssertEqual(controller.tabs.map(\.identifier), HomeTabController.tabIDs)
        for tab in controller.tabs {
            XCTAssertEqual(tab.preferredPlacement, .fixed, tab.identifier)
            XCTAssertFalse(tab.allowsHiding, tab.identifier)
            XCTAssertFalse(tab.isHidden, tab.identifier)
        }
    }

    func testUsesTabBarModeWithoutSidebar() throws {
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed")

        XCTAssertEqual(controller.mode, .tabBar)
    }

    func testTabBarDoesNotMinimizeOnScroll() throws {
        guard #available(iOS 26.0, *) else { throw XCTSkip("iOS 26 이상에서만 탭 바 축소를 지원한다") }
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed")

        XCTAssertEqual(controller.tabBarMinimizeBehavior, .never)
    }

    func testReportsTabBarHeightAboveBottomSafeArea() throws {
        var heights: [CGFloat?] = []
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed", onHeightChange: { heights.append($0) })
        let content = try XCTUnwrap(controller.selectedViewController)
        let expected = content.view.safeAreaInsets.bottom - controller.view.safeAreaInsets.bottom

        XCTAssertEqual(try XCTUnwrap(heights.last ?? nil), max(0, expected), accuracy: 0.5)
        if hasSideBar(controller.traitCollection) {
            XCTAssertEqual(expected, 0, accuracy: 0.5)
        } else if controller.traitCollection.horizontalSizeClass == .compact {
            XCTAssertGreaterThan(expected, 0)
        }
    }

    func testReportsNilWhileTabBarIsHiddenAndHeightAgainAfterItReappears() throws {
        var heights: [CGFloat?] = []
        let controller = try makeHostedController(holder: WebViewHolder(), initialTab: "feed", onHeightChange: { heights.append($0) })
        guard controller.traitCollection.horizontalSizeClass == .compact else { throw XCTSkip("하단 탭 바가 있는 폭에서만 검증한다") }
        let visibleHeight = try XCTUnwrap(heights.last ?? nil)

        controller.setTabBarHiddenIfNeeded(true)
        waitUntil { heights.last == .some(nil) }
        XCTAssertEqual(heights.last, .some(nil))

        controller.setTabBarHiddenIfNeeded(false)
        waitUntil { (heights.last ?? nil) != nil }
        XCTAssertEqual(try XCTUnwrap(heights.last ?? nil), visibleHeight, accuracy: 0.5)
    }

    func testSwiftUIHostedTabBarNeverPublishesHiddenHeightWhenItReappears() throws {
        let holder = WebViewHolder()
        let state = HostedTabBarState()
        let root = NavigationStack {
            HostedHomeTabSurface(state: state, webView: holder.webView)
                .toolbar(.hidden, for: .navigationBar)
        }
        .onPreferenceChange(HomeSystemTabBarHeightKey.self) { state.published.append($0) }
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let window = UIWindow(windowScene: scene)
        window.rootViewController = UIHostingController(rootView: root)
        window.makeKeyAndVisible()
        self.window = window
        waitUntil { !state.published.isEmpty }
        guard window.traitCollection.horizontalSizeClass == .compact else { throw XCTSkip("하단 탭 바가 있는 폭에서만 검증한다") }
        XCTAssertNil(state.published.last ?? nil)

        state.isTabBarHidden = false
        if hasSideBar(window.traitCollection) {
            waitUntil { state.published.last == .some(0) }
            XCTAssertEqual(state.published.last, .some(0))
            return
        }
        waitUntil { ((state.published.last ?? nil) ?? 0) > 0 }

        let visible = state.published.compactMap { $0 }
        XCTAssertFalse(visible.isEmpty)
        XCTAssertTrue(visible.allSatisfy { $0 > 0 }, "탭 바가 다시 보일 때 측정 전 높이를 내보냈다: \(state.published)")
    }

    func testBottomNavigationHeightFromTabBarFrame() {
        let bounds = CGRect(x: 0, y: 0, width: 402, height: 874)
        let bottomBar = CGRect(x: 0, y: 791, width: 402, height: 83)

        XCTAssertEqual(
            HomeTabController.bottomNavigationHeight(
                tabBarFrame: bottomBar, isTabBarAtTop: false, containerBounds: bounds, bottomSafeAreaInset: 34
            ),
            49
        )
        XCTAssertNil(
            HomeTabController.bottomNavigationHeight(
                tabBarFrame: nil, isTabBarAtTop: false, containerBounds: bounds, bottomSafeAreaInset: 34
            )
        )
        XCTAssertNil(
            HomeTabController.bottomNavigationHeight(
                tabBarFrame: bottomBar.offsetBy(dx: 0, dy: 83), isTabBarAtTop: false, containerBounds: bounds, bottomSafeAreaInset: 34
            ),
            "화면 밖으로 내려간 탭 바는 숨겨진 것으로 본다"
        )
        XCTAssertEqual(
            HomeTabController.bottomNavigationHeight(
                tabBarFrame: bottomBar, isTabBarAtTop: true, containerBounds: bounds, bottomSafeAreaInset: 34
            ),
            0,
            "iPad 상단 탭 바는 하단을 가리지 않는다"
        )
    }

    func testToastSitsAboveHomeTabBar() {
        XCTAssertEqual(ToastBanner.bottomOffset(homeBottomNavigationHeight: nil), 36)
        XCTAssertEqual(ToastBanner.bottomOffset(homeBottomNavigationHeight: 0), 36)
        XCTAssertEqual(ToastBanner.bottomOffset(homeBottomNavigationHeight: 49), 49 + HomeSystemTabBarMetrics.suggestionGap)
    }

    func testInjectsWindowControlsInsetAndRestoresItAfterDocumentReload() throws {
        let holder = WebViewHolder()
        var layout = HomeHeaderLayout(windowControlsInset: 72)
        let controller = try makeHostedController(holder: holder, initialTab: "feed", measureHeaderLayout: { _ in layout })
        controller.view.layoutIfNeeded()

        loadPage(in: holder)
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.windowControlsInsetProperty, in: holder.webView, toBe: "72px"), "72px")

        loadPage(in: holder)
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.windowControlsInsetProperty, in: holder.webView, toBe: "72px"), "72px")

        layout = HomeHeaderLayout()
        controller.view.setNeedsLayout()
        controller.view.layoutIfNeeded()
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.windowControlsInsetProperty, in: holder.webView, toBe: "0px"), "0px")
    }

    func testInjectsTopBarRowOnlyWhileSystemTopRowExists() throws {
        let holder = WebViewHolder()
        var layout = HomeHeaderLayout(topBarHeight: 44)
        let controller = try makeHostedController(holder: holder, initialTab: "feed", measureHeaderLayout: { _ in layout })
        controller.view.layoutIfNeeded()

        loadPage(in: holder)
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.topBarTopProperty, in: holder.webView, toBe: "0px"), "0px")
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.topBarHeightProperty, in: holder.webView, toBe: "44px"), "44px")

        layout = HomeHeaderLayout()
        controller.view.setNeedsLayout()
        controller.view.layoutIfNeeded()
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.topBarTopProperty, in: holder.webView, toBe: ""), "")
        XCTAssertEqual(waitForCSSVariable(HomeHeaderLayout.topBarHeightProperty, in: holder.webView, toBe: ""), "")
    }

    func testDoesNotInjectHeaderLayoutWithoutSystemControls() throws {
        let holder = WebViewHolder()
        let controller = try makeHostedController(holder: holder, initialTab: "feed", measureHeaderLayout: { _ in HomeHeaderLayout() })
        controller.view.layoutIfNeeded()

        loadPage(in: holder)

        for property in [HomeHeaderLayout.windowControlsInsetProperty, HomeHeaderLayout.topBarTopProperty, HomeHeaderLayout.topBarHeightProperty] {
            XCTAssertEqual(waitForCSSVariable(property, in: holder.webView, toBe: ""), "", property)
        }
    }

    func testWindowedLayoutKeepsWindowControlsInsetAndTopRow() {
        let layout = HomeTabController.resolvedHeaderLayout(
            cornerAdaptedLeftInset: 86.4,
            safeAreaInsets: UIEdgeInsets(top: 0, left: 0, bottom: 20, right: 0),
            statusBarBottom: 0,
            hasTopTabBar: false,
            isWindowed: true
        )

        XCTAssertEqual(layout, HomeHeaderLayout(windowControlsInset: 87, topBarHeight: 44))
    }

    func testFullScreenWithTopTabBarDropsCornerInset() {
        let layout = HomeTabController.resolvedHeaderLayout(
            cornerAdaptedLeftInset: 10,
            safeAreaInsets: UIEdgeInsets(top: 24, left: 0, bottom: 20, right: 0),
            statusBarBottom: 24,
            hasTopTabBar: true,
            isWindowed: false
        )

        XCTAssertEqual(layout, HomeHeaderLayout(windowControlsInset: 0, topBarHeight: 44))
    }

    func testStaleWindowedInsetsAfterSwitchingToFullScreenRestoreDefaultHeader() {
        let layout = HomeTabController.resolvedHeaderLayout(
            cornerAdaptedLeftInset: 86,
            safeAreaInsets: UIEdgeInsets(top: 0, left: 0, bottom: 20, right: 0),
            statusBarBottom: 24,
            hasTopTabBar: true,
            isWindowed: false
        )

        XCTAssertEqual(layout, HomeHeaderLayout())
    }

    private func makeHostedController(
        holder: WebViewHolder,
        initialTab: String,
        onHeightChange: @escaping (CGFloat?) -> Void = { _ in },
        measureHeaderLayout: @escaping (UIViewController) -> HomeHeaderLayout = HomeTabController.measuredHeaderLayout,
        onSelect: @escaping (String) -> Void = { _ in }
    ) throws -> HomeTabController {
        holders.append(holder)
        let controller = HomeTabController(
            webView: holder.webView,
            initialTab: initialTab,
            onSelect: onSelect,
            onBottomNavigationHeightChange: onHeightChange,
            measureHeaderLayout: measureHeaderLayout
        )
        let window = UIWindow(frame: UIScreen.main.bounds)
        window.rootViewController = controller
        window.makeKeyAndVisible()
        self.window = window
        pumpRunLoop()
        return controller
    }

    private func loadPage(in holder: WebViewHolder) {
        let loaded = expectation(description: "홈 문서 navigation 완료")
        let previous = holder.onNavigationStateChange
        var completed = false
        holder.onNavigationStateChange = { state in
            previous?(state)
            if case .ready = state.loadPhase, !completed {
                completed = true
                loaded.fulfill()
            }
        }
        defer { holder.onNavigationStateChange = previous }
        holder.loadHTML("<html><body>home</body></html>", baseURL: URL(string: "https://klasplus.yuntae.in/feed")!)
        wait(for: [loaded], timeout: 15)
    }

    private func waitForCSSVariable(_ property: String, in webView: WKWebView, toBe expected: String, timeout: TimeInterval = 5) -> String? {
        let script = "getComputedStyle(document.documentElement).getPropertyValue('\(property)').trim()"
        var value: String?
        let deadline = Date().addingTimeInterval(timeout)
        repeat {
            var finished = false
            webView.evaluateJavaScript(script) { result, _ in
                value = result as? String
                finished = true
            }
            while !finished && Date() < deadline { pumpRunLoop() }
        } while value != expected && Date() < deadline
        return value
    }

    private func countWebViews(in root: UIView) -> Int {
        (root is WKWebView ? 1 : 0) + root.subviews.reduce(0) { $0 + countWebViews(in: $1) }
    }

    private func waitUntil(timeout: TimeInterval = 2, _ condition: () -> Bool) {
        let deadline = Date().addingTimeInterval(timeout)
        repeat { pumpRunLoop() } while !condition() && Date() < deadline
    }

    private func pumpRunLoop() {
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))
    }
}

@MainActor
private final class HostedTabBarState: ObservableObject {
    @Published var isTabBarHidden = true
    var published: [CGFloat?] = []
}

// HomeView처럼 SwiftUI 상태가 탭 바 숨김을 바꾸고 측정값을 preference로 내보낸다
@available(iOS 18.0, *)
private struct HostedHomeTabSurface: View {
    @ObservedObject var state: HostedTabBarState
    let webView: WKWebView
    @State private var height: CGFloat?

    var body: some View {
        HomeTabContainer(
            webView: webView,
            selectedTab: "feed",
            isTabBarHidden: state.isTabBarHidden,
            isWebAccessibilityHidden: false,
            onSelect: { _ in },
            onBottomNavigationHeightChange: { height = $0 }
        )
        .ignoresSafeArea()
        .preference(key: HomeSystemTabBarHeightKey.self, value: state.isTabBarHidden ? nil : height)
    }
}
