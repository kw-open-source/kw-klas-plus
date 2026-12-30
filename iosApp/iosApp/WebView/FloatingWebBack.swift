import Shared
import SwiftUI
import WebKit

extension EnvironmentValues {
    var usesVerticalWebToolbar: Bool {
        #if compiler(>=6.4.1)
        if #available(iOS 27.1, *) { return toolbarVerticalEdge != nil }
        #endif
        return false
    }
}

extension View {
    func floatingWebBack(
        holder: WebViewHolder,
        enabled: Bool = true,
        initialURL: URL? = nil,
        onBack: @escaping () -> Void
    ) -> some View {
        modifier(FloatingWebBack(
            holder: holder, enabled: enabled, initialURL: initialURL,
            backButton: FloatingWebButton(systemImage: "chevron.left", action: onBack)
                .accessibilityLabel("뒤로")
                .accessibilityIdentifier("floating_web_back")
        ))
    }
}

struct FloatingWebBack<BackButton: View>: ViewModifier {
    @Environment(\.usesVerticalWebToolbar) private var verticalToolbar
    @ObservedObject var holder: WebViewHolder
    let enabled: Bool
    let initialURL: URL?
    let backButton: BackButton

    @State private var documentURL: URL?
    @State private var layout: Layout?

    private var readyURL: URL? {
        guard enabled, !holder.isDisposed, holder.shareableFileURL == nil,
              case let .ready(loadedURL) = holder.navigationState.loadPhase,
              let loaded = URL(string: loadedURL),
              let documentURL, loaded.path == documentURL.path,
              Self.matchesProductOrigin(documentURL) else { return nil }
        return documentURL
    }

    private var document: Document? {
        readyURL.map { Document(url: $0, generation: holder.navigationGeneration, verticalToolbar: verticalToolbar) }
    }

    private var containerWidth: CGFloat? {
        guard enabled, !holder.isDisposed, holder.shareableFileURL == nil else { return nil }
        if let layout, layout.document == document {
            return layout.maxWidth
        }

        // 웹 응답 전에도 지원 화면은 같은 버튼과 컨테이너 폭을 유지한다.
        let url: URL?
        switch holder.navigationState.loadPhase {
        case .idle:
            url = holder.initialRequestURL ?? initialURL
        case .loading(let target):
            url = target.isEmpty ? holder.initialRequestURL ?? initialURL : URL(string: target)
        case .ready(let target):
            url = documentURL == nil ? URL(string: target) : readyURL
        case .failed, .disposed:
            return nil
        }
        guard let url, Self.matchesProductOrigin(url) else { return nil }
        switch url.path {
        case "/lecturePlan": return 880
        case "/lectureHome", "/boardList", "/onlineLecture", "/searchLecturePlan", "/grade", "/janghak", "/ranking":
            return 1040
        default: return nil
        }
    }

    func body(content: Content) -> some View {
        let width = verticalToolbar ? nil : containerWidth

        if holder.isDisposed {
            content
        } else {
            GeometryReader { geometry in
                content
                    .overlay(alignment: .topLeading) {
                        if let width {
                            backButton
                                .padding(.leading, 16)
                                .padding(.top, 4)
                                .frame(maxWidth: width, alignment: .leading)
                                .frame(maxWidth: .infinity, alignment: .center)
                        }
                    }
                    .padding(.top, width == nil ? 0 : max(0, 16 - geometry.frame(in: .global).minY))
            }
            .background(KlasTheme.background.ignoresSafeArea(.container))
            .toolbar(width == nil ? .visible : .hidden, for: .navigationBar)
            .onReceive(holder.webView.publisher(for: \.url)) { documentURL = $0 }
            .task(id: document) {
                guard let document else {
                    layout = nil
                    return
                }
                let url = document.url
                let view = holder.webView
                let result = try? await view.callAsyncJavaScript(
                    document.verticalToolbar
                        ? """
                          if (location.href === expectedURL) {
                            delete document.documentElement.dataset.klasFloatingBack;
                          }
                          return null;
                          """
                        : "return window.klasEnableFloatingBack?.(expectedURL) ?? null",
                    arguments: ["expectedURL": url.absoluteString],
                    in: nil,
                    contentWorld: .page
                )
                guard !Task.isCancelled, holder.navigationGeneration == document.generation,
                      view.url == url, !holder.isDisposed else { return }
                let maxWidth = (result as? Double).flatMap { (320...2048).contains($0) ? CGFloat($0) : nil }
                layout = Layout(document: document, maxWidth: maxWidth)
            }
        }
    }

    private static func matchesProductOrigin(_ url: URL) -> Bool {
        guard let product = URL(string: KlasUrls.shared.KLAS_PLUS_BASE) else { return false }
        return url.scheme == product.scheme && url.host == product.host && url.port == product.port
            && url.user == nil && url.password == nil
    }

    private struct Document: Equatable {
        let url: URL
        let generation: Int
        let verticalToolbar: Bool
    }

    private struct Layout {
        let document: Document
        let maxWidth: CGFloat?
    }
}

struct FloatingWebButton: View {
    let systemImage: String
    let action: () -> Void

    var body: some View {
        let button = Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 19, weight: .semibold))
                .foregroundStyle(KlasTheme.primary)
        }

        return Group {
            if #available(iOS 26.0, *) {
                button
                    .buttonStyle(.glass)
                    .buttonBorderShape(.circle)
            } else {
                button
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.capsule)
            }
        }
        .tint(KlasTheme.primary)
        .controlSize(.large)
        .hoverEffect(.highlight)
        .frame(width: 44, height: 44)
    }
}
