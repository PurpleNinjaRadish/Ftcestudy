#if !FAMILY
import SwiftUI
import WebKit

/// FTCE Study: the same Study Time web app that is published online (web/index.html), bundled offline.
/// Messages from the page ("dsNative"): importDeck, fetch (official FTCE pages only), ai, and report / diag / openUrl for beta problem reports.
struct StudyTimeView: UIViewRepresentable {
    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let cfg = WKWebViewConfiguration()
        cfg.userContentController.add(context.coordinator, name: "dsNative")
        cfg.allowsInlineMediaPlayback = true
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
        static let allowedHosts: Set<String> = ["fl.nesinc.com", "www.fl.nesinc.com", "www.fldoe.org", "fldoe.org"]

        private func jsString(_ s: String) -> String {
            guard let d = try? JSONSerialization.data(withJSONObject: s, options: [.fragmentsAllowed]),
                  let t = String(data: d, encoding: .utf8) else { return "\"\"" }
            return t
        }

        private func reply(_ web: WKWebView?, _ fn: String, _ id: String, _ ok: Bool, _ text: String) {
            let js = "window.\(fn)(\(jsString(id)),\(ok ? "true" : "false"),\(jsString(text)))"
            DispatchQueue.main.async { web?.evaluateJavaScript(js) }
        }

        func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let body = message.body as? [String: Any], let action = body["action"] as? String else { return }
            let web = message.webView
            let id = body["id"] as? String ?? ""
            let payload = body["payload"] as? String ?? ""
            switch action {
            case "importDeck":
                let json = (body["deck"] as? String) ?? payload
                let n = (try? Deck.shared.save(Data(json.utf8))) ?? 0
                DispatchQueue.main.async { web?.evaluateJavaScript("window.dsNativeResult && window.dsNativeResult(\(n))") }
            case "fetch":
                guard let u = URL(string: payload), u.scheme == "https", let host = u.host?.lowercased(), Self.allowedHosts.contains(host) else {
                    reply(web, "dsNativeFetched", id, false, "Only official FTCE pages can be downloaded"); return
                }
                var req = URLRequest(url: u, timeoutInterval: 40)
                req.setValue("Mozilla/5.0 (iPhone) FTCEStudy/2.0", forHTTPHeaderField: "User-Agent")
                URLSession.shared.dataTask(with: req) { [weak self] data, resp, err in
                    let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
                    if let data, (200..<300).contains(code) {
                        let text = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
                        self?.reply(web, "dsNativeFetched", id, true, text)
                    } else {
                        self?.reply(web, "dsNativeFetched", id, false, err?.localizedDescription ?? "HTTP \(code)")
                    }
                }.resume()
            case "ai":
                Task { [weak self] in
                    do { let t = try await Ai.complete(payload); self?.reply(web, "dsNativeAi", id, true, t) }
                    catch { self?.reply(web, "dsNativeAi", id, false, error.localizedDescription) }
                }
            // beta problem reports (see Report.swift)
            case "report":
                Task { [weak self] in
                    let answer = await Reporter.sendJSON(payload)
                    self?.reply(web, "dsNativeFetched", id, true, answer)
                }
            case "diag":
                reply(web, "dsNativeFetched", id, true, Reporter.diagJSON())
            case "openUrl":
                if let u = URL(string: payload) { Reporter.open(u) }
            default: break
            }
        }
    }
}
#endif
