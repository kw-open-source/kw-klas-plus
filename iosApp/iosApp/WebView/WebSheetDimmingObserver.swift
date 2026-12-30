import Foundation
import Shared
import WebKit

final class WebSheetDimmingObserver: NSObject, WKScriptMessageHandler {
    private static let name = "klasWebSheetDimming"
    private static let contentWorld = WKContentWorld.world(name: name)
    weak var owner: WebViewHolder?
    private var revision = 0

    func install(on controller: WKUserContentController) {
        guard let data = try? JSONEncoder().encode(KlasUrls.shared.KLAS_PLUS_BASE) else { return }
        let origin = String(decoding: data, as: UTF8.self)
        controller.add(self, contentWorld: Self.contentWorld, name: Self.name)
        controller.addUserScript(WKUserScript(
            source: Self.source(productOrigin: origin),
            injectionTime: .atDocumentEnd,
            forMainFrameOnly: true,
            in: Self.contentWorld
        ))
    }

    func remove(from controller: WKUserContentController) {
        controller.removeScriptMessageHandler(forName: Self.name, contentWorld: Self.contentWorld)
    }

    @MainActor
    func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
        guard message.name == Self.name,
              message.frameInfo.isMainFrame,
              IosBridgeMessageAdapter.originString(from: message.frameInfo.securityOrigin) == KlasUrls.shared.KLAS_PLUS_BASE,
              let view = message.webView else { return }
        // 늦게 도착한 메시지로 이전 문서의 dim을 재적용하지 않도록 현재 문서에서 다시 읽는다.
        refresh(from: view)
    }

    @MainActor
    func refresh(from view: WKWebView) {
        guard let owner, !owner.isDisposed,
              case .ready = owner.navigationState.loadPhase,
              let url = view.url,
              Self.matchesProductOrigin(url)
        else { return }

        revision += 1
        let request = revision
        let generation = owner.navigationGeneration
        view.evaluateJavaScript("globalThis.klasWebSheetOpacity?.() ?? 0", in: nil, in: Self.contentWorld) { [weak self, weak view] result in
            guard let self, let owner = self.owner, !owner.isDisposed,
                  owner.navigationGeneration == generation, self.revision == request,
                  let currentURL = view?.url, Self.matchesProductOrigin(currentURL),
                  case .ready = owner.navigationState.loadPhase,
                  case let .success(value) = result,
                  let opacity = value as? Double, opacity.isFinite, (0...1).contains(opacity)
            else { return }
            owner.setWebSheetDimOpacity(opacity)
        }
    }

    private static func matchesProductOrigin(_ url: URL) -> Bool {
        guard let origin = URL(string: KlasUrls.shared.KLAS_PLUS_BASE) else { return false }
        return url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port
            && url.user == nil && url.password == nil
    }

    private static func source(productOrigin: String) -> String {
        #"""
        (() => {
          if (window.top !== window || location.origin !== \#(productOrigin)) return;

          const vaulSelector = '.vaul-overlay[data-vaul-overlay]';
          function blackAlpha(color) {
            const match = color.match(/^rgba?\(\s*0\s*,\s*0\s*,\s*0(?:\s*,\s*([\d.]+))?\s*\)$/) ||
              color.match(/^rgb\(\s*0\s+0\s+0(?:\s*\/\s*([\d.]+)(%?))?\s*\)$/);
            if (!match) return 0;
            if (match[1] === undefined) return 1;
            const raw = Number(match[1]);
            const value = match[2] === '%' ? raw / 100 : raw;
            return Number.isFinite(value) && value >= 0 && value <= 1 ? value : 0;
          }

          function visibleAlpha(el) {
            const style = getComputedStyle(el);
            if (style.display === 'none' || style.visibility !== 'visible') return 0;
            return blackAlpha(style.backgroundColor) * Number(style.opacity);
          }

          function isFullscreenModalBackdrop(el) {
            if (!(el instanceof Element) || el.matches(vaulSelector) || el.id === '__next') return false;
            const style = getComputedStyle(el);
            if (style.position !== 'fixed' || style.display === 'none' || style.visibility === 'hidden') return false;
            const alpha = visibleAlpha(el);
            if (alpha <= 0 || alpha >= 1) return false;
            const rect = el.getBoundingClientRect();
            if (window.innerWidth > 0 && window.innerHeight > 0) {
              return rect.top <= 1 && rect.left <= 1 &&
                rect.width >= window.innerWidth - 1 && rect.height >= window.innerHeight - 1;
            }
            return style.top === '0px' && style.bottom === '0px' && style.left === '0px' && style.right === '0px';
          }

          function opacity() {
            let remaining = 1;
            const seen = new Set();
            for (const overlay of document.querySelectorAll(vaulSelector)) {
              if (overlay.dataset.state !== 'open' ||
                  (overlay.dataset.vaulSnapPoints === 'true' && overlay.dataset.vaulSnapPointsOverlay !== 'true')) continue;
              seen.add(overlay);
              remaining *= 1 - visibleAlpha(overlay);
            }
            if (document.body) {
              for (const child of document.body.children) {
                if (seen.has(child) || !isFullscreenModalBackdrop(child)) continue;
                remaining *= 1 - visibleAlpha(child);
              }
            }
            return 1 - remaining;
          }

          globalThis.klasWebSheetOpacity = opacity;
          let previous = 0;
          let pendingFrame = 0;
          function publish() {
            const current = opacity();
            if (current === previous) return;
            previous = current;
            window.webkit.messageHandlers.klasWebSheetDimming.postMessage(null);
          }

          function schedulePublish() {
            publish();
            if (pendingFrame) return;
            pendingFrame = requestAnimationFrame(() => {
              pendingFrame = 0;
              publish();
            });
          }

          function containsOverlay(node) {
            return node instanceof Element && (
              node.matches('[data-vaul-overlay]') ||
              node.querySelector('[data-vaul-overlay]') ||
              node.parentElement === document.body
            );
          }

          function start() {
            if (!document.body) return;
            const attributes = new MutationObserver(schedulePublish);
            function observeBackdrops() {
              attributes.disconnect();
              for (const el of document.querySelectorAll('body > *, [data-vaul-overlay]')) {
                attributes.observe(el, {
                  attributes: true,
                  attributeFilter: ['class', 'style', 'hidden', 'data-state', 'data-vaul-snap-points', 'data-vaul-snap-points-overlay']
                });
              }
              schedulePublish();
            }
            new MutationObserver(records => {
              if (records.some(record => record.type === 'attributes' || record.target === document.body ||
                  Array.from(record.addedNodes).some(containsOverlay) ||
                  Array.from(record.removedNodes).some(containsOverlay))) observeBackdrops();
            }).observe(document.body, {
              childList: true, subtree: true, attributes: true, attributeFilter: ['data-vaul-overlay']
            });
            for (const event of ['transitionend', 'transitioncancel', 'animationend', 'animationcancel']) {
              document.addEventListener(event, e => {
                if (e.target.parentElement === document.body || e.target.matches?.(vaulSelector)) schedulePublish();
              }, true);
            }
            observeBackdrops();
            window.addEventListener('load', () => publish());
            publish();
          }

          if (document.body) start();
          else document.addEventListener('DOMContentLoaded', start, { once: true });
        })();
        """#
    }
}
