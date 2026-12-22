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
            NativeTopScrim(webView: holder.webView)
                .opacity(opacity)
                .animation(
                    reduceMotion ? nil : .timingCurve(0.32, 0.72, 0, 1, duration: 0.5),
                    value: opacity
                )
                .ignoresSafeArea(.container, edges: .top)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }
}

private struct NativeTopScrim: UIViewRepresentable {
    let webView: WKWebView

    func makeUIView(context: Context) -> WebSheetTopScrimView {
        WebSheetTopScrimView(webView: webView)
    }

    func updateUIView(_ view: WebSheetTopScrimView, context: Context) {
        view.webView = webView
        view.setNeedsLayout()
    }
}

final class WebSheetTopScrimView: UIView {
    weak var webView: WKWebView?
    private let fillLayer = CALayer()

    init(webView: WKWebView) {
        self.webView = webView
        super.init(frame: .zero)
        isOpaque = false
        isUserInteractionEnabled = false
        fillLayer.backgroundColor = UIColor.black.cgColor
        layer.addSublayer(fillLayer)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { return nil }

    override func layoutSubviews() {
        super.layoutSubviews()

        CATransaction.begin()
        CATransaction.setDisableActions(true)
        defer { CATransaction.commit() }

        guard let window, let webView, webView.window === window else {
            fillLayer.frame = .zero
            return
        }

        let webTop = webView.convert(webView.bounds, to: self).minY
        let height = min(bounds.height, max(0, webTop - bounds.minY))
        fillLayer.frame = CGRect(x: bounds.minX, y: bounds.minY, width: bounds.width, height: height)
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        setNeedsLayout()
    }
}
