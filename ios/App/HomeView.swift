import SwiftUI

struct HomeView: View {
    @EnvironmentObject var st: AppState

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text(Flavor.appName).font(.largeTitle.bold())
                #if !FAMILY
                Card {
                    Toggle(isOn: Binding(get: { st.blockerOn }, set: { st.setBlocker($0) })) {
                        Text("Doomscroll mode").font(.title3.bold())
                    }
                    .tint(.dsCoral)
                    Text("Practice breaks inside the apps you scroll, using your Study Time questions. Choose the apps in Settings.")
                        .font(.footnote).foregroundColor(.dsMute)
                }
                #endif
                Text(st.mode == .credits ? "Earn screen time by answering FTCE practice questions."
                                         : "Every few minutes in your feeds, answer questions to keep going.")
                    .foregroundColor(.dsMute)

                Card {
                    if st.mode == .credits {
                        Text("\(st.bank) min").font(.system(size: 52, weight: .heavy)).foregroundColor(.dsSun)
                        Text("banked screen time").foregroundColor(.dsMute)
                        if st.unlocked > 0 { Text("\(st.unlocked) min unlocked right now").bold() }
                        Text(st.locked ? "Your chosen apps are locked." : "Your chosen apps are open.")
                        BigButton(title: st.bank > 0 ? "Unlock \(st.bank) min" : "Study to earn time") {
                            if st.bank > 0 { st.unlockBank() }
                        }
                        .disabled(st.bank == 0)
                        Text("Earned today: \(st.earnedToday) of \(Prefs.maxEarnPerDay) min. Unused unlocked minutes expire after 12 hours.")
                            .font(.footnote).foregroundColor(.dsMute)
                    } else {
                        Text("\(st.owed)").font(.system(size: 52, weight: .heavy)).foregroundColor(.dsSun)
                        Text("questions owed").foregroundColor(.dsMute)
                        Text(st.owed > 0 ? "Answer them in Study to unlock your apps." : "All clear. A break comes every \(Prefs.breakEvery) min of use.")
                    }
                }

                Card {
                    Text("\(st.points) points").font(.title2.bold()).foregroundColor(.dsSun)
                    Text("\(Prefs.correct) of \(Prefs.answered) answers right").foregroundColor(.dsMute)
                }

                if !st.authorized {
                    Card {
                        Text("Not set up yet").font(.headline).foregroundColor(.dsCoral)
                        Text("A parent needs to open the Parent tab, allow Screen Time access and choose the apps to lock.")
                            .font(.footnote)
                    }
                }

                #if targetEnvironment(simulator)
                SimDemoView()
                #endif
            }
            .padding()
        }
        .background(Color.dsBg.ignoresSafeArea())
        .onAppear { st.refresh() }
    }
}

#if targetEnvironment(simulator)
/// Apple's Simulator can't apply real shields, so this pretends to be a feed app
/// and runs the same rules: 1 tap = 1 minute of scrolling.
struct SimDemoView: View {
    @EnvironmentObject var st: AppState
    @State private var log = "Tap to pretend you scrolled for a minute."

    var body: some View {
        Card {
            Text("Simulator demo").font(.headline)
            Text("Real app locking only works on an iPhone. This fake feed uses the same rules.")
                .font(.footnote).foregroundColor(.dsMute)
            Text(log).font(.callout)
            BigButton(title: "Scroll the fake feed for 1 min", primary: false) { scroll() }
            BigButton(title: "Simulate a new day", primary: false) {
                AppGroup.defaults.removeObject(forKey: "dayKey"); st.refresh(); log = "New day: free minutes added, earnings reset."
            }
        }
    }

    private func scroll() {
        if Prefs.locked { log = "Blocked. On a real iPhone the Study time shield would cover the app."; return }
        if Prefs.mode == .credits {
            if Prefs.unlocked == 0 { Shield.lock(); log = "No unlocked minutes, so the feed locks."; st.refresh(); return }
            Prefs.unlocked -= 1
            log = "Scrolled 1 min. \(Prefs.unlocked) min left."
            if Prefs.unlocked == 0 { Shield.lock(); log = "Time's up. The feed is locked again." }
        } else {
            Prefs.simUsed += 1
            log = "Scrolled \(Prefs.simUsed) of \(Prefs.breakEvery) min until the next break."
            if Prefs.simUsed >= Prefs.breakEvery {
                Prefs.simUsed = 0
                Prefs.owed = min(Prefs.maxOwed, Prefs.owed + Prefs.breakQuestions)
                Shield.lock()
                log = "Practice break! \(Prefs.owed) questions owed."
            }
        }
        st.refresh()
    }
}
#endif
