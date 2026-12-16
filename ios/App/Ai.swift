import Foundation
import UIKit

/// Writes practice questions from an assignment with the parent's own API key.
enum Ai {
    static let providers: [(id: String, label: String)] = [("gemini", "Google Gemini"), ("claude", "Anthropic Claude"), ("openai", "OpenAI")]
    // Defaults can be changed in settings if a provider renames its models.
    static let defaultModel = ["gemini": "gemini-flash-latest", "claude": "claude-haiku-5-5", "openai": "gpt-5.4-mini"]

    struct AiError: LocalizedError { let errorDescription: String? }

    static func prompt(title: String, subject: String, grade: String, text: String, count: Int, hasImage: Bool) -> String {
        let who = (grade.isEmpty || grade.uppercased() == "FTCE")
            ? "an adult preparing for the Florida Teacher Certification Exam (FTCE)" : "a student in grade \(grade)"
        return """
        You write practice questions for \(who).
        Assignment: "\(title)" (subject: \(subject)).
        \(hasImage ? "The attached image shows the assignment or worksheet." : "")
        \(text.isEmpty ? "" : "Assignment material:\n\(text)")

        Write \(count) multiple-choice questions that practice exactly the skills and content in this assignment, \
        at the right level for \(who). Do not copy the assignment's own questions word for word; make new ones like them.
        Each question has exactly 4 choices and one correct answer, plus a one-sentence explanation a student understands.
        Return only JSON in this shape:
        {"questions":[{"q":"question text","choices":["A","B","C","D"],"answer":0,"explanation":"why"}]}
        "answer" is the index (0-3) of the correct choice.
        """
    }

    /// Shrinks a photo to at most 1600 px and returns base64 JPEG.
    static func photoBase64(_ image: UIImage) -> String? {
        let maxSide: CGFloat = 1600
        let s = min(1, maxSide / max(image.size.width, image.size.height))
        let size = CGSize(width: image.size.width * s, height: image.size.height * s)
        let img = UIGraphicsImageRenderer(size: size).image { _ in image.draw(in: CGRect(origin: .zero, size: size)) }
        return img.jpegData(compressionQuality: 0.85)?.base64EncodedString()
    }

    static func generate(title: String, subject: String, grade: String, text: String, imageB64: String?, count: Int) async throws -> [Q] {
        let provider = Prefs.aiProvider, key = Prefs.aiKey
        guard !key.isEmpty else { throw AiError(errorDescription: "Add an AI key in settings first") }
        let model = Prefs.aiModel.isEmpty ? (defaultModel[provider] ?? "") : Prefs.aiModel
        let p = prompt(title: title, subject: subject, grade: grade, text: text, count: count, hasImage: imageB64 != nil)
        let raw: String
        switch provider {
        case "claude": raw = try await claude(key, model, p, imageB64)
        case "openai": raw = try await openai(key, model, p, imageB64)
        default: raw = try await gemini(key, model, p, imageB64)
        }
        return try parse(raw, topic: title.isEmpty ? subject : title)
    }

    /// Plain prompt -> text with the saved provider and key. Used by the Study Time page.
    static func complete(_ prompt: String) async throws -> String {
        let provider = Prefs.aiProvider, key = Prefs.aiKey
        if key.isEmpty { return try await freeBeta(prompt) }
        let model = Prefs.aiModel.isEmpty ? (defaultModel[provider] ?? "") : Prefs.aiModel
        switch provider {
        case "claude": return try await claude(key, model, prompt, nil)
        case "openai": return try await openai(key, model, prompt, nil, json: false)
        default: return try await gemini(key, model, prompt, nil, json: false)
        }
    }

    /// No key of their own: FTCE Study uses the free beta AI through the beta relay (tools/report-relay),
    /// which asks Google Gemini with the developer's key, within daily limits.
    /// StudyLock never does: it is used by children, and the Gemini API terms don't allow apps for people under 18.
    private static func freeBeta(_ prompt: String) async throws -> String {
        let notOn = "The free AI isn't switched on yet. You can add your own AI key under AI question writer in Settings."
        guard !Flavor.family else { throw AiError(errorDescription: "Add an AI key under AI question writer in Settings first") }
        let j: [String: Any]
        do { j = try await Reporter.call(["action": "ai", "prompt": prompt, "device": Prefs.deviceId], timeout: 120) }
        catch Reporter.SendError.noRelay { throw AiError(errorDescription: notOn) }
        if j["ok"] as? Bool == true { return j["text"] as? String ?? "" }
        if j["noAi"] as? Bool == true { throw AiError(errorDescription: notOn) }
        throw AiError(errorDescription: (j["error"] as? String) ?? "The free AI didn't answer. Try again in a minute.")
    }

    private static func post(_ url: String, _ headers: [String: String], _ body: [String: Any]) async throws -> [String: Any] {
        guard let u = URL(string: url) else { throw AiError(errorDescription: "Bad URL") }
        var r = URLRequest(url: u, timeoutInterval: 120)
        r.httpMethod = "POST"
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        headers.forEach { r.setValue($0.value, forHTTPHeaderField: $0.key) }
        r.httpBody = try JSONSerialization.data(withJSONObject: body)
        let (data, resp) = try await URLSession.shared.data(for: r)
        let json = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(code) else {
            let msg = ((json["error"] as? [String: Any])?["message"] as? String) ?? String(data: data.prefix(200), encoding: .utf8) ?? ""
            throw AiError(errorDescription: "AI error \(code): \(msg)")
        }
        return json
    }

    private static func gemini(_ key: String, _ model: String, _ p: String, _ img: String?, json: Bool = true) async throws -> String {
        var parts: [[String: Any]] = [["text": p]]
        if let img { parts.append(["inline_data": ["mime_type": "image/jpeg", "data": img]]) }
        let config: [String: Any] = json ? ["responseMimeType": "application/json"] : [:]
        let body: [String: Any] = ["contents": [["parts": parts]], "generationConfig": config]
        let r = try await post("https://generativelanguage.googleapis.com/v1beta/models/\(model):generateContent", ["x-goog-api-key": key], body)
        guard let c = (r["candidates"] as? [[String: Any]])?.first, let content = c["content"] as? [String: Any],
              let t = (content["parts"] as? [[String: Any]])?.first?["text"] as? String else { throw AiError(errorDescription: "Empty AI reply") }
        return t
    }

    private static func claude(_ key: String, _ model: String, _ p: String, _ img: String?) async throws -> String {
        var content: [[String: Any]] = []
        if let img { content.append(["type": "image", "source": ["type": "base64", "media_type": "image/jpeg", "data": img]]) }
        content.append(["type": "text", "text": p])
        let body: [String: Any] = ["model": model, "max_tokens": 4096, "messages": [["role": "user", "content": content]]]
        let r = try await post("https://api.anthropic.com/v1/messages", ["x-api-key": key, "anthropic-version": "2023-06-01"], body)
        guard let t = (r["content"] as? [[String: Any]])?.first?["text"] as? String else { throw AiError(errorDescription: "Empty AI reply") }
        return t
    }

    private static func openai(_ key: String, _ model: String, _ p: String, _ img: String?, json: Bool = true) async throws -> String {
        var content: [[String: Any]] = [["type": "text", "text": p]]
        if let img { content.append(["type": "image_url", "image_url": ["url": "data:image/jpeg;base64,\(img)"]]) }
        var body: [String: Any] = ["model": model, "messages": [["role": "user", "content": content]]]
        if json { body["response_format"] = ["type": "json_object"] }
        let r = try await post("https://api.openai.com/v1/chat/completions", ["Authorization": "Bearer \(key)"], body)
        guard let m = (r["choices"] as? [[String: Any]])?.first?["message"] as? [String: Any], let t = m["content"] as? String
        else { throw AiError(errorDescription: "Empty AI reply") }
        return t
    }

    /// Pulls the JSON out of the reply (models sometimes wrap it in ``` fences) and checks every question.
    static func parse(_ raw: String, topic: String) throws -> [Q] {
        guard let start = raw.firstIndex(where: { $0 == "{" || $0 == "[" }),
              let end = raw.lastIndex(where: { $0 == "}" || $0 == "]" }), start < end,
              let data = String(raw[start...end]).data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) else { throw AiError(errorDescription: "The AI reply had no questions") }
        let arr = (obj as? [[String: Any]]) ?? ((obj as? [String: Any])?["questions"] as? [[String: Any]]) ?? []
        let stamp = String(Int(Date().timeIntervalSince1970), radix: 36)
        let qs: [Q] = arr.enumerated().compactMap { i, o in
            guard let q = o["q"] as? String, !q.isEmpty, let ch = o["choices"] as? [String], ch.count >= 2,
                  let a = o["answer"] as? Int, ch.indices.contains(a) else { return nil }
            return Q(id: "ai\(stamp)-\(i)", q: q, choices: ch, answer: a, explanation: o["explanation"] as? String, subtest: topic)
        }
        if qs.isEmpty { throw AiError(errorDescription: "The AI reply had no usable questions") }
        return qs
    }
}
