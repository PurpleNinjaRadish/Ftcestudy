import SwiftUI

struct StudyView: View {
    @EnvironmentObject var st: AppState
    @State private var q: Q? = Deck.shared.pick()
    @State private var picked: Int?
    @State private var msg = ""
    @State private var wait = 0
    private let timer = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text(st.mode == .credits ? "Screen time: \(st.bank) min banked · earned today \(st.earnedToday)/\(Prefs.maxEarnPerDay)"
                                         : (st.owed > 0 ? "\(st.owed) question\(st.owed == 1 ? "" : "s") to unlock your apps" : "Nothing owed. Extra practice earns points."))
                    .font(.footnote.bold()).foregroundColor(.dsSun)

                if let q = q {
                    Text(q.subtest?.isEmpty == false ? q.subtest! : "Practice")
                        .font(.caption.bold()).padding(.horizontal, 10).padding(.vertical, 3)
                        .background(Color.dsDeep).clipShape(Capsule())
                    Text(q.q).font(.title3.bold())
                    ForEach(q.choices.indices, id: \.self) { i in
                        Button { choose(i) } label: {
                            Text("\(letter(i)). \(q.choices[i])")
                                .frame(maxWidth: .infinity, minHeight: 50, alignment: .leading)
                                .padding(.horizontal, 14).padding(.vertical, 6)
                                .background(fill(i, q))
                                .foregroundColor(.white)
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                        }
                        .disabled(picked != nil)
                    }
                    if let p = picked {
                        if p == q.answer {
                            Text("Correct! \(msg)").bold().foregroundColor(.dsSun)
                        } else {
                            Card {
                                Text("Answer: \(q.choices[q.answer])").bold()
                                if let e = q.explanation, !e.isEmpty { Text(e).font(.callout) }
                            }
                            BigButton(title: wait > 0 ? "Read it… \(wait)" : "Continue") { advance() }
                                .disabled(wait > 0)
                        }
                    }
                } else {
                    Text("No questions loaded. A parent can import a deck in the Parent tab.")
                }
            }
            .padding()
        }
        .background(Color.dsBg.ignoresSafeArea())
        .onReceive(timer) { _ in if wait > 0 { wait -= 1 } }
        .onAppear { st.refresh(); if q == nil { q = Deck.shared.pick() } }
    }

    private func letter(_ i: Int) -> String { i < 4 ? ["A", "B", "C", "D"][i] : "\(i + 1)" }

    private func fill(_ i: Int, _ q: Q) -> Color {
        guard let p = picked else { return .dsDeep }
        if i == q.answer { return Color(red: 0.11, green: 0.43, blue: 0.40) }
        if i == p { return Color(red: 0.42, green: 0.23, blue: 0.20) }
        return .dsDeep
    }

    private func choose(_ i: Int) {
        guard let q = q, picked == nil else { return }
        picked = i
        if i == q.answer {
            msg = st.record(correct: true)
            let id = q.id
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { if self.q?.id == id { self.nextQuestion() } }
        } else {
            msg = ""
            wait = 5   // wrong answers count after 5 seconds with the explanation
        }
    }

    private func advance() {
        _ = st.record(correct: false)
        nextQuestion()
    }

    private func nextQuestion() {
        picked = nil
        q = Deck.shared.pick()
    }
}
