import SwiftUI
import WebKit

struct WebSheetTopDimming: View {
    @ObservedObject var holder: WebViewHolder
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var minimumOpacity: Double = 0

    var body: some View {
        // Use the sheet bridge while the DOM observer catches up after an in-page tab transition.
        let opacity = max(minimumOpacity, holder.webSheetDimOpacity)
        if !holder.isDisposed {
            NativeTopScrim(webView: holder.webView, opacity: opacity)
                .opacity(opacity)
                .animation(
                    reduceMotion ? nil : .timingCurve(0.32, 0.72, 0, 1, duration: 0.5),
                    value: opacity
                )
                .ignoresSafeArea(.container)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }
}

private struct NativeTopScrim: UIViewRepresentable {
    let webView: WKWebView
    let opacity: Double

    func makeUIView(context: Context) -> WebSheetTopScrimView {
        WebSheetTopScrimView(webView: webView)
    }

    func updateUIView(_ view: WebSheetTopScrimView, context: Context) {
        view.webView = webView
        view.setNeedsLayout()
        // 탭 전환이나 탭 바 숨김 애니메이션 직후 WKWebView 프레임이 한 런루프 뒤에 확정될 수 있다.
        if opacity > 0 {
            DispatchQueue.main.async { [weak view] in
                view?.setNeedsLayout()
            }
        }
    }
}

final class WebSheetTopScrimView: UIView {
    weak var webView: WKWebView? {
        didSet {
            guard webView !== oldValue else { return }
            observeWebView()
            setNeedsLayout()
        }
    }

    private let fillLayer = CALayer()
    private let leadingFillLayer = CALayer()
    private let trailingFillLayer = CALayer()
    private var observations: [NSKeyValueObservation] = []

    init(webView: WKWebView) {
        self.webView = webView
        super.init(frame: .zero)
        isOpaque = false
        isUserInteractionEnabled = false
        for sublayer in [fillLayer, leadingFillLayer, trailingFillLayer] {
            sublayer.backgroundColor = UIColor.black.cgColor
            layer.addSublayer(sublayer)
        }
        observeWebView()
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { return nil }

    override func layoutSubviews() {
        super.layoutSubviews()

        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }

        guard let window, let webView, webView.window === window, !webView.bounds.isEmpty else {
            fillLayer.frame = .zero
            leadingFillLayer.frame = .zero
            trailingFillLayer.frame = .zero
            return
        }

        let webFrame = webView.convert(webView.bounds, to: self)
        let topHeight = min(bounds.height, max(0, webFrame.minY - bounds.minY))
        fillLayer.frame = CGRect(x: bounds.minX, y: bounds.minY, width: bounds.width, height: topHeight)

        // iPhone Duo 외부 화면이나 가로 안전영역처럼 WKWebView 좌우에 네이티브 영역이 있을 때도 함께 dim한다.
        let sideY = bounds.minY + topHeight
        let sideHeight = max(0, bounds.maxY - sideY)
        let leadingWidth = min(bounds.width, max(0, webFrame.minX - bounds.minX))
        leadingFillLayer.frame = CGRect(x: bounds.minX, y: sideY, width: leadingWidth, height: sideHeight)
        let trailingStart = max(bounds.minX, webFrame.maxX)
        let trailingWidth = max(0, bounds.maxX - trailingStart)
        trailingFillLayer.frame = CGRect(x: trailingStart, y: sideY, width: trailingWidth, height: sideHeight)
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        setNeedsLayout()
    }

    override func safeAreaInsetsDidChange() {
        super.safeAreaInsetsDidChange()
        setNeedsLayout()
    }

    private func observeWebView() {
        observations.removeAll()
        guard let webView else { return }
        let trigger: (WKWebView, Any) -> Void = { [weak self] _, _ in
            self?.setNeedsLayout()
        }
        observations = [
            webView.observe(\.frame, options: [.new], changeHandler: trigger),
            webView.observe(\.bounds, options: [.new], changeHandler: trigger),
            webView.observe(\.center, options: [.new], changeHandler: trigger)
        ]
    }
}
