// Shared by the app and its three Screen Time extensions.
import Foundation
import CryptoKit
import FamilyControls
import ManagedSettings
import DeviceActivity

/// Compiled twice: FTCE Study (no flag) and StudyLock (FAMILY flag). Everything else is shared.
enum Flavor {
    #if FAMILY
    static let family = true
    static let appName = "StudyLock"
    #else
    static let family = false
    static let appName = "FTCE Study"
    #endif
}

enum AppGroup {
    #if FAMILY
    static let id = "group.com.mrt.studylock"
    #else
    static let id = "group.com.mrt.ftcestudy"
    #endif
    static let defaults = UserDefaults(suiteName: id) ?? .standard
    static var container: URL {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: id) ?? FileManager.default.temporaryDirectory
    }
}

enum Mode: String, CaseIterable, Identifiable {
    case credits, breaks
    var id: String { rawValue }
    var label: String { self == .credits ? "Earn screen time" : "Practice breaks" }
}

/// Settings and state, stored in the App Group so the extensions see the same values.
enum Prefs {
    private static var d: UserDefaults { AppGroup.defaults }
    private static func int(_ k: String, _ def: Int) -> Int { d.object(forKey: k) == nil ? def : d.integer(forKey: k) }

    static var mode: Mode {
        get { Mode(rawValue: d.string(forKey: "mode") ?? "") ?? (Flavor.family ? .credits : .breaks) }
        set { d.set(newValue.rawValue, forKey: "mode") }
    }
    // Parent rules: credits mode
    static var minutesPerCorrect: Int { get { int("mpc", 3) } set { d.set(newValue, forKey: "mpc") } }
    static var dailyFree: Int { get { int("free", 0) } set { d.set(newValue, forKey: "free") } }
    static var maxEarnPerDay: Int { get { int("maxEarn", 60) } set { d.set(newValue, forKey: "maxEarn") } }
    // Parent rules: breaks mode
    static var breakEvery: Int { get { int("breakEvery", 10) } set { d.set(newValue, forKey: "breakEvery") } }
    static var breakQuestions: Int { get { int("breakQ", 3) } set { d.set(newValue, forKey: "breakQ") } }
    static var maxOwed: Int { get { int("maxOwed", 15) } set { d.set(newValue, forKey: "maxOwed") } }
    static var pinHash: String { get { d.string(forKey: "pin") ?? "" } set { d.set(newValue, forKey: "pin") } }
    /// FTCE Study: "Doomscroll mode" is optional. StudyLock: always on.
    static var blockerOn: Bool { get { Flavor.family || d.bool(forKey: "blockerOn") } set { d.set(newValue, forKey: "blockerOn") } }
    // AI question writer
    static var aiProvider: String { get { d.string(forKey: "aiProvider") ?? "gemini" } set { d.set(newValue, forKey: "aiProvider") } }
    static var aiKey: String { get { d.string(forKey: "aiKey") ?? "" } set { d.set(newValue, forKey: "aiKey") } }
    static var aiModel: String { get { d.string(forKey: "aiModel") ?? "" } set { d.set(newValue, forKey: "aiModel") } }
    /// A random id for this install, used only to count the free beta AI's daily amount per device.
    static var deviceId: String {
        if let v = d.string(forKey: "deviceId") { return v }
        let v = UUID().uuidString
        d.set(v, forKey: "deviceId")
        return v
    }
    static var grade: String { get { d.string(forKey: "grade") ?? (Flavor.family ? "5" : "FTCE") } set { d.set(newValue, forKey: "grade") } }

    // State
    static var bank: Int { get { int("bank", 0) } set { d.set(max(0, newValue), forKey: "bank") } }        // banked minutes
    static var unlocked: Int { get { int("unlocked", 0) } set { d.set(max(0, newValue), forKey: "unlocked") } } // minutes in the current unlock
    static var earnedToday: Int { get { int("earnedToday", 0) } set { d.set(newValue, forKey: "earnedToday") } }
    static var owed: Int { get { int("owed", 0) } set { d.set(max(0, newValue), forKey: "owed") } }
    static var locked: Bool { get { d.bool(forKey: "locked") } set { d.set(newValue, forKey: "locked") } }
    static var points: Int { get { int("points", 0) } set { d.set(newValue, forKey: "points") } }
    static var answered: Int { get { int("answered", 0) } set { d.set(newValue, forKey: "answered") } }
    static var correct: Int { get { int("correct", 0) } set { d.set(newValue, forKey: "correct") } }
    static var windowStart: Double { get { d.double(forKey: "windowStart") } set { d.set(newValue, forKey: "windowStart") } }
    static var simUsed: Int { get { int("simUsed", 0) } set { d.set(newValue, forKey: "simUsed") } }
    static var selectionData: Data? { get { d.data(forKey: "selection") } set { d.set(newValue, forKey: "selection") } }
    private static var dayKey: String { get { d.string(forKey: "dayKey") ?? "" } set { d.set(newValue, forKey: "dayKey") } }

    static func today() -> String {
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }
    /// First check of a new day: reset today's earnings and add the parent's free minutes.
    static func newDayIfNeeded() {
        let k = today()
        if dayKey != k { dayKey = k; earnedToday = 0; bank += dailyFree }
    }
    /// Minutes earned for one correct answer, within the daily cap.
    @discardableResult static func earn() -> Int {
        newDayIfNeeded()
        let add = max(0, min(minutesPerCorrect, maxEarnPerDay - earnedToday))
        bank += add; earnedToday += add
        return add
    }
    static func sha(_ s: String) -> String {
        SHA256.hash(data: Data(("dss:" + s).utf8)).map { String(format: "%02x", $0) }.joined()
    }
}

/// Applies or removes Apple's shield on the chosen apps.
enum Shield {
    static let store = ManagedSettingsStore()

    static var selection: FamilyActivitySelection {
        get {
            guard let data = Prefs.selectionData,
                  let s = try? JSONDecoder().decode(FamilyActivitySelection.self, from: data) else { return FamilyActivitySelection() }
            return s
        }
        set { Prefs.selectionData = try? JSONEncoder().encode(newValue) }
    }

    static func lock() {
        let s = selection
        store.shield.applications = s.applicationTokens.isEmpty ? nil : s.applicationTokens
        store.shield.applicationCategories = s.categoryTokens.isEmpty ? nil : .specific(s.categoryTokens)
        store.shield.webDomains = s.webDomainTokens.isEmpty ? nil : s.webDomainTokens
        Prefs.locked = true
    }

    static func unlock() {
        store.shield.applications = nil
        store.shield.applicationCategories = nil
        store.shield.webDomains = nil
        Prefs.locked = false
    }
}

/// Schedules the usage timers. iOS measures the time; the monitor extension reacts.
enum Monitor {
    static let center = DeviceActivityCenter()
    static let daily = DeviceActivityName("daily")

    static func stopAll() { center.stopMonitoring() }

    /// Runs every day so the monitor can reset daily earnings and relock in credits mode.
    static func startDaily() {
        let s = DeviceActivitySchedule(intervalStart: DateComponents(hour: 0, minute: 0),
                                       intervalEnd: DateComponents(hour: 23, minute: 59), repeats: true)
        try? center.startMonitoring(daily, during: s)
    }

    /// Fires event `kind` ("credit" or "break") after `minutes` of use of the chosen apps, starting now.
    /// Unused credit minutes expire when the 12-hour window ends.
    static func startWindow(minutes: Int, kind: String) {
        center.stopMonitoring(center.activities.filter { $0 != daily })
        let sel = Shield.selection
        let cal = Calendar.current, now = Date()
        let end = cal.date(byAdding: .hour, value: 12, to: now) ?? now.addingTimeInterval(43200)
        let comps: Set<Calendar.Component> = [.year, .month, .day, .hour, .minute, .second]
        let sched = DeviceActivitySchedule(intervalStart: cal.dateComponents(comps, from: now),
                                           intervalEnd: cal.dateComponents(comps, from: end), repeats: false)
        let ev = DeviceActivityEvent(applications: sel.applicationTokens, categories: sel.categoryTokens,
                                     webDomains: sel.webDomainTokens, threshold: DateComponents(minute: max(1, minutes)))
        Prefs.windowStart = now.timeIntervalSince1970
        try? center.startMonitoring(DeviceActivityName("\(kind)-\(Int(now.timeIntervalSince1970))"),
                                    during: sched, events: [DeviceActivityEvent.Name(kind): ev])
    }
}

// MARK: - Questions

struct Q: Codable, Identifiable, Hashable {
    var id: String
    var q: String
    var choices: [String]
    var answer: Int
    var explanation: String?
    var subtest: String?
}

private struct DeckFile: Codable { var questions: [Q] }

final class Deck {
    static let shared = Deck()
    private(set) var qs: [Q] = []
    private var recent: [String] = []
    private var url: URL { AppGroup.container.appendingPathComponent("deck.json") }

    init() { load() }

    func load() {
        if let d = try? Data(contentsOf: url), let q = Deck.parse(d) { qs = q; return }
        if let u = Bundle.main.url(forResource: "deck", withExtension: "json"),
           let d = try? Data(contentsOf: u), let q = Deck.parse(d) { qs = q }
    }

    /// Accepts the Study Time export ({"questions":[...]}) or a bare JSON array.
    static func parse(_ data: Data) -> [Q]? {
        let dec = JSONDecoder()
        let arr = (try? dec.decode(DeckFile.self, from: data).questions) ?? (try? dec.decode([Q].self, from: data))
        let good = (arr ?? []).filter { !$0.q.isEmpty && $0.choices.count >= 2 && $0.choices.indices.contains($0.answer) }
        return good.isEmpty ? nil : good
    }

    func save(_ data: Data) throws -> Int {
        guard let q = Deck.parse(data) else {
            throw NSError(domain: "deck", code: 1, userInfo: [NSLocalizedDescriptionKey: "No usable questions found"])
        }
        try data.write(to: url)
        qs = q
        return q.count
    }

    func reset() { try? FileManager.default.removeItem(at: url); qs = []; load() }

    /// Practice uses active assignments when there are any, otherwise the imported/starter deck.
    var pool: [Q] {
        let a = Assignments.shared.list.filter { $0.active }.flatMap { $0.questions }
        return a.isEmpty ? qs : a
    }

    func pick() -> Q? {
        let all = pool
        guard !all.isEmpty else { return nil }
        let fresh = all.filter { !recent.contains($0.id) }
        guard let q = (fresh.isEmpty ? all : fresh).randomElement() else { return nil }
        recent.append(q.id); if recent.count > 20 { recent.removeFirst() }
        return q
    }
}


// MARK: - Assignments (AI-generated practice from school or parent work)

struct Assignment: Codable, Identifiable {
    var id: String = UUID().uuidString
    var title: String
    var subject: String
    var source: String      // "School" or "Parent"
    var grade: String
    var active: Bool = true
    var questions: [Q]
}

final class Assignments {
    static let shared = Assignments()
    private(set) var list: [Assignment] = []
    private var url: URL { AppGroup.container.appendingPathComponent("assignments.json") }

    init() {
        if let d = try? Data(contentsOf: url), let l = try? JSONDecoder().decode([Assignment].self, from: d) { list = l }
    }
    private func save() { if let d = try? JSONEncoder().encode(list) { try? d.write(to: url) } }
    func add(_ a: Assignment) { list.append(a); save() }
    func remove(_ id: String) { list.removeAll { $0.id == id }; save() }
    func toggle(_ id: String) { if let i = list.firstIndex(where: { $0.id == id }) { list[i].active.toggle(); save() } }
}
