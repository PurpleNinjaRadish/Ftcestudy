import SwiftUI
import UIKit
import FamilyControls

/// Beta problem reports that become GitHub issues.
/// With the report relay set up (report-config.json in the FTCE Study repo), the report is filed for the user,
/// no GitHub account needed. Otherwise the app opens GitHub's issue form, filled in.
/// Reports are public, so they never include names, AI keys, assignments or progress.
/// A follow-up email goes only to the relay, which passes it privately to the developer.
enum Reporter {
    static let configURL = URL(string: "https://raw.githubusercontent.com/PurpleNinjaRadish/Ftcestudy/main/report-config.json")!
    static var repo: String { Flavor.family ? "PurpleNinjaRadish/Doomscroll" : "PurpleNinjaRadish/Ftcestudy" }
    static var app: String { Flavor.family ? "studylock" : "ftce" }
    static let kinds: [(String, String)] = [
        ("bug", "Something isn't working"),
        ("question", "A question or answer is wrong"),
        ("crash", "The app froze or closed"),
        ("idea", "Idea or request")
    ]
    private static let short = ["bug": "Bug", "question": "Wrong answer", "content": "Material", "crash": "Crash", "idea": "Idea"]

    static var version: String {
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "?"
        let b = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "?"
        return "\(v) (\(b))"
    }

    static var deviceModel: String {
        var s = utsname(); uname(&s)
        let id = withUnsafePointer(to: &s.machine) { $0.withMemoryRebound(to: CChar.self, capacity: 1) { String(cString: $0) } }
        return "\(UIDevice.current.model) \(id)"
    }

    /// Details added to a report. Nothing personal.
    static func diag() -> [(String, String)] {
        var d: [(String, String)] = [
            ("App", "\(Flavor.appName) iPhone app \(version)"),
            ("iOS", UIDevice.current.systemVersion),
            ("Device", deviceModel),
            ("Screen Time permission", AuthorizationCenter.shared.authorizationStatus == .approved ? "approved" : "not approved"),
            ("Mode", Prefs.mode.label)
        ]
        if !Flavor.family { d.append(("Doomscroll mode", Prefs.blockerOn ? "on" : "off")) }
        d.append(("Question deck", "\(Deck.shared.qs.count) questions"))
        d.append(("Assignments", "\(Assignments.shared.list.count)"))
        d.append(("AI key", Prefs.aiKey.isEmpty ? "not set" : "set (\(Prefs.aiProvider))"))
        d.append(("PIN", Prefs.pinHash.isEmpty ? "not set" : "set"))
        return d
    }

    static func diagJSON() -> String {
        var o: [String: String] = ["app": Flavor.appName, "version": version, "build": Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? ""]
        for (k, v) in diag() where k != "App" { o[k] = v }
        let data = (try? JSONSerialization.data(withJSONObject: o)) ?? Data("{}".utf8)
        return String(decoding: data, as: UTF8.self)
    }

    static func title(_ kind: String, _ what: String) -> String {
        let s = what.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        return "[Beta] \(short[kind] ?? "Bug"): \(s.count > 72 ? String(s.prefix(72)) + "…" : s)"
    }

    static func details(_ kind: String, include: Bool) -> String {
        var s = "**Type:** \(kinds.first { $0.0 == kind }?.1 ?? kind)\n**From:** \(Flavor.appName) · iPhone app · iOS \(UIDevice.current.systemVersion)\n"
        if include { s += "\n### App and device\n" + diag().map { "- **\($0.0):** \($0.1)" }.joined(separator: "\n") + "\n" }
        return s
    }

    static func body(_ what: String, _ expected: String, _ details: String) -> String {
        "### What happened\n\(what)\n" + (expected.isEmpty ? "" : "\n### What they expected\n\(expected)\n") + "\n" + details
    }

    /// GitHub's issue form for this app, filled in (needs a GitHub account).
    static func githubURL(title: String, what: String, expected: String, details: String) -> URL {
        var det = details
        func make() -> URL {
            var c = URLComponents(string: "https://github.com/\(repo)/issues/new")!
            var q = [URLQueryItem(name: "template", value: "beta-report.yml"), URLQueryItem(name: "title", value: title), URLQueryItem(name: "what", value: what)]
            if !expected.isEmpty { q.append(URLQueryItem(name: "expected", value: expected)) }
            q.append(URLQueryItem(name: "details", value: det))
            c.queryItems = q
            return c.url!
        }
        var u = make()
        while u.absoluteString.count > 7000 && det.count > 200 { det = String(det.prefix(Int(Double(det.count) * 0.8))) + "\n…(shortened)"; u = make() }
        return u
    }

    static func open(_ url: URL) {
        guard url.scheme == "https", url.host == "github.com" else { return }
        DispatchQueue.main.async { UIApplication.shared.open(url) }
    }

    enum SendError: LocalizedError {
        case noRelay, failed(String)
        var errorDescription: String? {
            switch self {
            case .noRelay: return "Sending without an account isn't set up yet. Post it on GitHub instead (a free account is needed), or copy it."
            case .failed(let m): return m
            }
        }
    }

    /// Posts to the beta relay (reports, and the free beta AI) and returns its JSON answer.
    /// Throws SendError.noRelay when the relay isn't set up in report-config.json.
    static func call(_ payloadIn: [String: Any], timeout: TimeInterval = 40) async throws -> [String: Any] {
        var cfgReq = URLRequest(url: URL(string: configURL.absoluteString + "?t=\(Int(Date().timeIntervalSince1970))")!, timeoutInterval: 20)
        cfgReq.cachePolicy = .reloadIgnoringLocalCacheData
        guard let (cd, _) = try? await URLSession.shared.data(for: cfgReq),
              let cfg = try? JSONSerialization.jsonObject(with: cd) as? [String: Any] else {
            throw SendError.failed("Could not reach the FTCE Study beta service. Check your connection and try again.")
        }
        let relay = (cfg["relay"] as? String ?? "").trimmingCharacters(in: .whitespaces)
        if relay.isEmpty { throw SendError.noRelay }
        guard let u = URL(string: relay), u.scheme == "https", u.host == "script.google.com" else {
            throw SendError.failed("The beta service address isn't a Google Apps Script web app.")
        }
        var payload = payloadIn
        payload["app"] = app; payload["platform"] = "ios"; payload["hp"] = ""
        var req = URLRequest(url: u, timeoutInterval: timeout)
        req.httpMethod = "POST"
        req.setValue("text/plain;charset=utf-8", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: payload)
        let (data, resp) = try await URLSession.shared.data(for: req)   // follows Apps Script's redirect to the result
        guard let j = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            throw SendError.failed("The FTCE Study beta service answered \((resp as? HTTPURLResponse)?.statusCode ?? 0). Try again in a minute.")
        }
        return j
    }

    /// Files a report through the relay. Returns the issue number and link.
    static func send(_ payloadIn: [String: Any]) async throws -> (Int, String) {
        let j = try await call(payloadIn)
        if j["ok"] as? Bool == true { return ((j["number"] as? Int) ?? 0, j["url"] as? String ?? "") }
        throw SendError.failed(j["error"] as? String ?? "The report did not go through.")
    }

    /// For the bundled web app: posts the page's JSON payload and returns the relay's JSON answer as text.
    static func sendJSON(_ text: String) async -> String {
        guard let p = (try? JSONSerialization.jsonObject(with: Data(text.utf8))) as? [String: Any] else { return #"{"ok":false,"error":"Bad report"}"# }
        do {
            let (n, url) = try await send(p)
            return String(decoding: try JSONSerialization.data(withJSONObject: ["ok": true, "number": n, "url": url]), as: UTF8.self)
        } catch SendError.noRelay {
            return #"{"ok":false,"noRelay":true}"#
        } catch {
            let o: [String: Any] = ["ok": false, "error": error.localizedDescription]
            return String(decoding: (try? JSONSerialization.data(withJSONObject: o)) ?? Data(), as: UTF8.self)
        }
    }
}

/// Report a problem: form → review (exactly what is posted) → sent.
struct ReportView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var kind = "bug"
    @State private var what = ""
    @State private var expected = ""
    @State private var include = true
    @State private var email = ""
    @State private var reviewing = false
    @State private var sending = false
    @State private var noRelay = false
    @State private var error = ""
    @State private var filed: (Int, String)?
    @State private var openedGitHub = false

    private var title: String { Reporter.title(kind, what) }
    private var details: String { Reporter.details(kind, include: include) }
    private var body_: String { Reporter.body(what.trimmingCharacters(in: .whitespacesAndNewlines), expected.trimmingCharacters(in: .whitespacesAndNewlines), details) }

    var body: some View {
        NavigationView {
            Form {
                if let f = filed {
                    Section {
                        Text("Thanks for the report!").font(.title2.bold())
                        Text("Report #\(f.0) is filed. You can follow it on GitHub.")
                        if let u = URL(string: f.1), !f.1.isEmpty { Button("View it on GitHub") { Reporter.open(u) } }
                        Button("Done") { dismiss() }.bold()
                    }
                } else if openedGitHub {
                    Section {
                        Text("Finish on GitHub").font(.title2.bold())
                        Text("GitHub opened with your report filled in. Sign in (or make a free account), check it, and tap Create.")
                        Button("Back to my report") { openedGitHub = false }
                        Button("Done") { dismiss() }.bold()
                    }
                } else if !reviewing {
                    Section(footer: Text("Your report goes to the app's public issue list on GitHub so it can be fixed. Please leave out names and other personal information." + (Flavor.family ? " Students: ask a parent before sending." : ""))) {
                        Picker("What kind of problem?", selection: $kind) {
                            ForEach(Reporter.kinds, id: \.0) { Text($0.1).tag($0.0) }
                        }
                    }
                    Section("What happened?") { TextEditor(text: $what).frame(minHeight: 110) }
                    Section("What did you expect? (optional)") { TextEditor(text: $expected).frame(minHeight: 60) }
                    Section { Toggle("Include app and phone details (no personal information)", isOn: $include) }
                    Section(header: Text("Email for a follow-up (optional)"), footer: Text("Only the developer sees this. It is not posted on GitHub.")) {
                        TextField("you@example.com", text: $email).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                    }
                    if !error.isEmpty { Section { Text(error).foregroundColor(.dsCoral) } }
                    Section { Button("Review my report") { review() }.bold() }
                } else {
                    Section(header: Text("Exactly what will be posted publicly"), footer: Text(email.isEmpty ? "" : "Your email is sent privately and is not shown here.")) {
                        Text(title).bold()
                        Text(body_).font(.system(.footnote, design: .monospaced)).textSelection(.enabled)
                    }
                    if !error.isEmpty { Section { Text(error).foregroundColor(.dsCoral) } }
                    Section {
                        if !noRelay {
                            Button(sending ? "Sending…" : "Send report") { send() }.bold().disabled(sending)
                            Text("No GitHub account needed.").font(.footnote).foregroundColor(.secondary)
                        }
                        Button(noRelay ? "Open on GitHub to post it" : "Post it on GitHub instead") {
                            Reporter.open(Reporter.githubURL(title: title, what: what, expected: expected, details: details)); openedGitHub = true
                        }
                        Button("Copy report") { UIPasteboard.general.string = title + "\n\n" + body_ }
                        Button("Edit") { reviewing = false; error = "" }
                    }
                }
            }
            .navigationTitle("Report a problem")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .preferredColorScheme(.dark)
    }

    private func review() {
        let w = what.trimmingCharacters(in: .whitespacesAndNewlines)
        if w.count < 8 { error = "Tell us a little more about what happened."; return }
        if (w + " " + expected).range(of: #"[\w.+-]+@[\w-]+\.[\w.]+"#, options: .regularExpression) != nil {
            error = "Please take the email address out of the report. Use the follow-up box instead; it stays private."; return
        }
        error = ""; reviewing = true
    }

    private func send() {
        sending = true; error = ""
        let payload: [String: Any] = ["v": 1, "kind": kind, "title": title, "body": body_, "contact": email.trimmingCharacters(in: .whitespaces)]
        Task {
            do {
                let r = try await Reporter.send(payload)
                await MainActor.run { filed = r; sending = false }
            } catch Reporter.SendError.noRelay {
                await MainActor.run { noRelay = true; sending = false; error = Reporter.SendError.noRelay.localizedDescription }
            } catch {
                await MainActor.run { sending = false; self.error = error.localizedDescription }
            }
        }
    }
}
