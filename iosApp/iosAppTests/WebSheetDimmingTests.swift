import Combine
import Shared
import SwiftUI
import WebKit
import XCTest
@testable import kw_klas_plus

@MainActor
final class WebSheetDimmingTests: XCTestCase {
    func testFloatingBackKeepsFrameWhileLoadingAndNegotiatingHeader() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        #if compiler(>=6.4.1)
        if #available(iOS 27.1, *), scene.traitCollection.verticalBarEdge != .unspecified {
            throw XCTSkip("측면 툴바 전환은 Duo UI 테스트에서 검증")
        }
        #endif
        let oldWindow = scene.keyWindow
        let window = UIWindow(windowScene: scene)
        let holder = WebViewHolder()
        defer {
            window.isHidden = true
            oldWindow?.makeKey()
            holder.dispose()
        }
        let url = try XCTUnwrap(URL(string: KlasUrls.shared.LECTURE_HOME))
        var frames: [CGRect] = []
        var disappearances = 0
        let button = FloatingWebButton(systemImage: "chevron.left", action: {})
            .background(GeometryReader { geometry in
                Color.clear
                    .onAppear {
                        frames.append(geometry.frame(in: .global))
                    }
                    .onChange(of: geometry.frame(in: .global)) { frames.append($0) }
                    .onDisappear { disappearances += 1 }
            })
        window.rootViewController = UIHostingController(rootView: NavigationStack {
            WebViewContainer(webView: holder.webView)
                .modifier(FloatingWebBack(holder: holder, enabled: true, initialURL: url, backButton: button))
        })
        window.makeKeyAndVisible()
        try await Task.sleep(for: .milliseconds(400))
        let initial = try XCTUnwrap(frames.last)
        XCTAssertEqual(initial.size, CGSize(width: 44, height: 44))
        XCTAssertGreaterThanOrEqual(initial.minY, 16)
        frames = [initial]
        holder.navigationDidStart(url: url.absoluteString)
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertEqual(disappearances, 0)
        holder.loadHTML("""
            <script>
            window.klasEnableFloatingBack = () => new Promise(resolve => {
                window.finishHeader = () => resolve(1040);
            });
            </script>
            """, baseURL: url)
        for _ in 0..<50 {
            if try await holder.webView.evaluateJavaScript("typeof window.finishHeader === 'function'") as? Bool == true { break }
            try await Task.sleep(for: .milliseconds(100))
        }
        XCTAssertEqual(disappearances, 0)
        _ = try await holder.webView.evaluateJavaScript("window.finishHeader(); true")
        try await Task.sleep(for: .milliseconds(300))
        XCTAssertEqual(disappearances, 0)
        XCTAssertTrue(frames.allSatisfy { $0 == initial }, "버튼 위치 변화 \(frames)")
        holder.loadHTML("<body>legacy</body>", baseURL: url)
        for _ in 0..<50 where disappearances == 0 { try await Task.sleep(for: .milliseconds(100)) }
        XCTAssertEqual(disappearances, 1)
    }

    func testNestedSheetsMatchOverlayOpacityAndNavigationClearsDimming() async throws {
        continueAfterFailure = false
        let host = LinkHostAdapter()
        let holder = WebViewHolder.withLegacyBridge(
            surface: .linkView,
            handler: IosLinkLegacyBridgeCommandHandler(host: host)
        )
        defer { holder.dispose() }

        let origin = try XCTUnwrap(URL(string: KlasUrls.shared.KLAS_PLUS_BASE))
        let ready = expectation(description: "웹 문서 로드")
        let navigation = holder.$navigationState.first { state in
            if case .ready = state.loadPhase { return true }
            return false
        }.sink { _ in ready.fulfill() }
        defer { navigation.cancel() }

        holder.loadHTML("""
            <style>.vaul-overlay { background-color: rgba(0, 0, 0, 0.4); }</style>
            <div id="first" class="vaul-overlay" data-vaul-overlay data-state="closed"></div>
            <div id="second" class="vaul-overlay" data-vaul-overlay data-state="closed"></div>
            """, baseURL: origin)
        await fulfillment(of: [ready], timeout: 10)

        try await changeOverlay(in: holder, script: """
            const modal = document.createElement('div');
            modal.id = 'modal';
            modal.style.cssText = 'position:fixed;inset:0;background:rgba(0,0,0,0.6);opacity:0.5';
            document.body.appendChild(modal)
            """, expected: 0.3)
        try await changeOverlay(in: holder, script: "document.getElementById('modal').style.opacity = '0'", expected: 0)
        let adjust = try await holder.webView.evaluateJavaScript("getComputedStyle(document.documentElement).webkitTextSizeAdjust")
        XCTAssertEqual(adjust as? String, "100%")
        try await changeOverlay(in: holder, script: "first.dataset.state = 'open'", expected: 0.4)
        try await changeOverlay(in: holder, script: "second.dataset.state = 'open'", expected: 0.64)
        try await changeOverlay(in: holder, script: "second.remove()", expected: 0.4)
        try await changeOverlay(in: holder, script: "first.dataset.state = 'closed'", expected: 0)
        try await changeOverlay(in: holder, script: "first.dataset.state = 'open'", expected: 0.4)

        holder.navigationDidStart(url: origin.absoluteString + "/grade")
        XCTAssertEqual(holder.webSheetDimOpacity, 0)
    }

    func testNativeDimStopsAtTheWebViewTop() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        let oldKeyWindow = scene.keyWindow
        let window = UIWindow(windowScene: scene)
        let holder = WebViewHolder()
        defer {
            window.isHidden = true
            oldKeyWindow?.makeKey()
            holder.dispose()
        }
        let root = UIHostingController(
            rootView: WebViewContainer(webView: holder.webView).webSurfaceTopBackground(dimmedBy: holder)
        )
        root.additionalSafeAreaInsets = UIEdgeInsets(top: 12, left: 0, bottom: 32, right: 72)
        window.rootViewController = root
        window.makeKeyAndVisible()
        holder.setWebSheetDimOpacity(0.4)
        try await Task.sleep(for: .milliseconds(500))

        func findScrim(in view: UIView) -> WebSheetTopScrimView? {
            if let scrim = view as? WebSheetTopScrimView { return scrim }
            return view.subviews.lazy.compactMap { findScrim(in: $0) }.first
        }

        let scrim = try XCTUnwrap(findScrim(in: root.view))
        scrim.layoutIfNeeded()
        let fill = try XCTUnwrap(scrim.layer.sublayers?.first)
        let trailing = try XCTUnwrap(scrim.layer.sublayers?.last)
        let side = scrim.convert(trailing.frame, to: window)
        XCTAssertEqual(side.maxX, window.bounds.maxX, accuracy: 0.5)
        XCTAssertEqual(side.maxY, window.bounds.maxY, accuracy: 0.5)
        XCTAssertEqual(side.minX, holder.webView.convert(holder.webView.bounds, to: window).maxX, accuracy: 0.5)
        XCTAssertGreaterThan(fill.frame.height, 0)
        XCTAssertEqual(fill.frame.maxY, holder.webView.convert(holder.webView.bounds, to: scrim).minY, accuracy: 0.5)
    }

    private func changeOverlay(in holder: WebViewHolder, script: String, expected: Double) async throws {
        let updated = expectation(description: "상단 dim \(expected)")
        let changes = holder.$webSheetDimOpacity.dropFirst().first {
            abs($0 - expected) < 0.001
        }.sink { _ in updated.fulfill() }
        defer { changes.cancel() }

        _ = try await holder.webView.evaluateJavaScript(script + "; void 0;")
        await fulfillment(of: [updated], timeout: 5)
    }
}
