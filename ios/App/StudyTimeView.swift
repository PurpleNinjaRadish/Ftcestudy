#if !FAMILY
import SwiftUI
import WebKit

/// FTCE Study: the same Study Time web app that is published online (web/index.html), bundled offline.
/// Its "Copy deck" button hands the questions straight to Doomscroll mode through the "dsNative" message.
struct StudyTimeView: UIViewRepresentable {
    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.userContentController.add(context.coordinator, name: "dsNative")
        let web = WKWebView(frame: .zero, configuration: cfg)
        web.isOpaque = false
        web.backgroundColor = UIColor(red: 0.05, green: 0.23, blue: 0.27, alpha: 1)
        if let url = Bundle.main.url(forResource: "index", withExtension: "html") {
            web.loadFileURL(url, allowingReadAccessTo: url.deletingLastPathComponent())
        }
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKScriptMessageHandler {
        func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any], let action = body["action"] as? String else { return }
            if action == "importDeck", let json = body["deck"] as? String {
                let n = (try? Deck.shared.save(Data(json.utf8))) ?? 0
                message.webView?.evaluateJavaScript("window.dsNativeResult && window.dsNativeResult(\(n))")
            }
        }
    }
}
#endif
