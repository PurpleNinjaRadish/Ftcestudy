import SwiftUI
import WebKit

/// How to use the app: help.html, built from docs/wiki (the same pages as the GitHub wiki), bundled so it works offline.
struct HelpView: View {
    @Environment(\.dismiss) private var dismiss
    var page: String = "Home"

    var body: some View {
        NavigationView {
            HelpWeb(page: page)
                .ignoresSafeArea(edges: .bottom)
                .navigationTitle("Help")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .preferredColorScheme(.dark)
    }
}

private struct HelpWeb: UIViewRepresentable {
    let page: String
    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let web = WKWebView()
        web.isOpaque = false
        web.backgroundColor = UIColor(red: 0.05, green: 0.23, blue: 0.27, alpha: 1)
        web.navigationDelegate = context.coordinator
        if let file = Bundle.main.url(forResource: "help", withExtension: "html"),
           var c = URLComponents(url: file, resolvingAgainstBaseURL: false) {
            c.fragment = page.filter { $0.isLetter || $0.isNumber || $0 == "-" }
            web.loadFileURL(c.url ?? file, allowingReadAccessTo: file.deletingLastPathComponent())
        }
        return web
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKNavigationDelegate {
        /// Links to websites open in Safari; help links stay here.
        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if let u = action.request.url, u.scheme == "http" || u.scheme == "https" {
                UIApplication.shared.open(u)
                decisionHandler(.cancel)
            } else {
                decisionHandler(.allow)
            }
        }
    }
}
