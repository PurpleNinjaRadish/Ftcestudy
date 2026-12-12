import SwiftUI
import FamilyControls
import UserNotifications

extension Color {
    static let dsBg = Color(red: 0.05, green: 0.23, blue: 0.27)
    static let dsPanel = Color(red: 0.07, green: 0.31, blue: 0.35)
    static let dsDeep = Color(red: 0.06, green: 0.27, blue: 0.32)
    static let dsSun = Color(red: 1.0, green: 0.82, blue: 0.40)
    static let dsCoral = Color(red: 1.0, green: 0.42, blue: 0.29)
    static let dsSea = Color(red: 0.48, green: 0.83, blue: 0.77)
    static let dsMute = Color(red: 0.65, green: 0.83, blue: 0.80)
}

@main
struct DoomScrollStudyApp: App {
    @StateObject private var state = AppState()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(state)
                .preferredColorScheme(.dark)
                .onChange(of: phase) { p in if p == .active { state.refresh() } }
        }
    }
}

/// Mirrors Prefs for the UI and holds the actions that change it.
final class AppState: ObservableObject {
    @Published var mode = Prefs.mode
    @Published var bank = 0
    @Published var unlocked = 0
    @Published var owed = 0
    @Published var locked = false
    @Published var points = 0
    @Published var earnedToday = 0
    @Published var authorized = false
    @Published var blockerOn = Prefs.blockerOn

    init() { refresh() }

    func refresh() {
        Prefs.newDayIfNeeded()
        mode = Prefs.mode; bank = Prefs.bank; unlocked = Prefs.unlocked; owed = Prefs.owed
        locked = Prefs.locked; points = Prefs.points; earnedToday = Prefs.earnedToday
        authorized = AuthorizationCenter.shared.authorizationStatus == .approved
        blockerOn = Prefs.blockerOn
    }

    /// Credits mode: spend the whole bank as one unlock. iOS counts the minutes and relocks.
    func unlockBank() {
        let m = Prefs.bank
        guard m > 0 else { return }
        Prefs.unlocked += m
        Prefs.bank = 0
        Shield.unlock()
        Monitor.startWindow(minutes: Prefs.unlocked, kind: "credit")
        refresh()
    }

    /// FTCE Study's Doomscroll mode switch. StudyLock ignores this (always on).
    func setBlocker(_ on: Bool) {
        Prefs.blockerOn = on
        Monitor.stopAll()
        if Prefs.blockerOn {
            if Prefs.mode == .credits { Monitor.startDaily(); if Prefs.unlocked == 0 { Shield.lock() } }
            else { Prefs.owed = 0; Shield.unlock(); Monitor.startWindow(minutes: Prefs.breakEvery, kind: "break") }
        } else {
            Shield.unlock()
        }
        refresh()
    }

    /// Records an answer and returns a short message for the quiz screen.
    func record(correct: Bool) -> String {
        Prefs.answered += 1
        if correct { Prefs.correct += 1; Prefs.points += 2 }
        var msg = ""
        if Prefs.mode == .credits {
            if correct { let e = Prefs.earn(); msg = e > 0 ? "+\(e) min screen time" : "Daily earning limit reached" }
        } else if Prefs.owed > 0 {
            Prefs.owed -= 1
            if Prefs.owed == 0 {
                Prefs.points += 5
                Shield.unlock()
                Monitor.startWindow(minutes: Prefs.breakEvery, kind: "break")
                msg = "All clear! Your apps are unlocked."
            }
        }
        refresh()
        return msg
    }

    func requestNotifications() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in }
    }
}

struct ContentView: View {
    var body: some View {
        TabView {
            #if !FAMILY
            StudyTimeView().ignoresSafeArea(edges: .bottom).tabItem { Label("Study Time", systemImage: "book") }
            #endif
            HomeView().tabItem { Label(Flavor.family ? "Today" : "Doomscroll", systemImage: Flavor.family ? "clock" : "hand.raised") }
            StudyView().tabItem { Label("Study", systemImage: "play.fill") }
            ParentView().tabItem { Label(Flavor.family ? "Parent" : "Settings", systemImage: "lock.shield") }
        }
        .tint(.dsSun)
    }
}

struct Card<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 8) { content }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(Color.dsPanel)
            .clipShape(RoundedRectangle(cornerRadius: 18))
    }
}

struct BigButton: View {
    let title: String
    var primary = true
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(title).font(.headline).frame(maxWidth: .infinity, minHeight: 50)
                .background(primary ? Color.dsCoral : Color.dsDeep)
                .foregroundColor(.white)
                .clipShape(RoundedRectangle(cornerRadius: 16))
        }
    }
}
