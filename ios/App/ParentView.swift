import SwiftUI
import FamilyControls
import UniformTypeIdentifiers
import PhotosUI

struct ParentView: View {
    @EnvironmentObject var st: AppState
    @State private var unlocked = Prefs.pinHash.isEmpty
    @State private var pinTry = ""
    @State private var childPhone = true
    @State private var showPicker = false
    @State private var selection = Shield.selection
    @State private var mode = Prefs.mode
    @State private var perCorrect = Prefs.minutesPerCorrect
    @State private var dailyFree = Prefs.dailyFree
    @State private var maxEarn = Prefs.maxEarnPerDay
    @State private var breakEvery = Prefs.breakEvery
    @State private var breakQ = Prefs.breakQuestions
    @State private var bonus = 15
    @State private var newPin = ""
    @State private var showImporter = false
    @State private var paste = ""
    @State private var note = ""
    // new assignment
    @State private var aTitle = ""
    @State private var aSubject = ""
    @State private var aSchool = true
    @State private var aGrade = Prefs.grade
    @State private var aCount = 10
    @State private var aText = ""
    @State private var photoItem: PhotosPickerItem?
    @State private var photoB64: String?
    @State private var busy = false
    @State private var asgVersion = 0
    // AI settings
    @State private var provider = Prefs.aiProvider
    @State private var aiKey = ""
    @State private var aiModel = Prefs.aiModel
    @State private var showReport = false
    @State private var showHelp = false

    var body: some View {
        NavigationView {
            Form {
                if !unlocked {
                    Section("Parent PIN") {
                        SecureField("PIN", text: $pinTry).keyboardType(.numberPad)
                        Button("Unlock") {
                            if Prefs.sha(pinTry) == Prefs.pinHash { unlocked = true; note = "" } else { note = "Wrong PIN." }
                        }
                    }
                } else {
                    Section(header: Text("1. Screen Time permission"),
                            footer: Text("On a child's iPhone, the parent approves with their Apple ID, and the app can't be deleted without parent approval.")) {
                        Picker("This iPhone belongs to", selection: $childPhone) {
                            Text("My child (Family Sharing)").tag(true)
                            Text("Me").tag(false)
                        }
                        Button(st.authorized ? "Screen Time access is on" : "Allow Screen Time access") { authorize() }
                    }

                    Section("2. Apps to lock") {
                        Button("Choose apps (\(selection.applicationTokens.count) apps, \(selection.categoryTokens.count) categories)") { showPicker = true }
                    }

                    Section(header: Text("3. Rules"), footer: Text(mode == .credits
                            ? "Apps stay locked until screen time is earned. Earned minutes are unlocked from the Today tab."
                            : "Every few minutes of use, the apps lock until the questions are answered.")) {
                        Picker("Mode", selection: $mode) { ForEach(Mode.allCases) { Text($0.label).tag($0) } }
                        if mode == .credits {
                            Stepper("Each correct answer: \(perCorrect) min", value: $perCorrect, in: 1...30)
                            Stepper("Free minutes each day: \(dailyFree)", value: $dailyFree, in: 0...240, step: 5)
                            Stepper("Most earned per day: \(maxEarn) min", value: $maxEarn, in: 0...600, step: 5)
                        } else {
                            Stepper("Break every \(breakEvery) min", value: $breakEvery, in: 1...60)
                            Stepper("\(breakQ) question\(breakQ == 1 ? "" : "s") per break", value: $breakQ, in: 1...5)
                        }
                    }

                    Section(header: Text("Parent PIN"), footer: Text("Locks this tab so a student can't change the rules.")) {
                        SecureField(Prefs.pinHash.isEmpty ? "New PIN (blank = none)" : "PIN is set. Type a new one to change it", text: $newPin)
                            .keyboardType(.numberPad)
                    }

                    Section { Button("Save and start") { save() }.bold() }

                    if mode == .credits {
                        Section("Bonus screen time") {
                            Stepper("\(bonus) min", value: $bonus, in: 5...120, step: 5)
                            Button("Give \(bonus) min") { Prefs.bank += bonus; st.refresh(); note = "Added \(bonus) min." }
                        }
                    }

                    assignmentSections

                    Section(header: Text("AI question writer"),
                            footer: Text("Uses your own API key. Assignment text and photos go to the provider you pick to write the questions. A free Gemini key comes from Google AI Studio." + (Flavor.family ? "" : " Optional in FTCE Study: without a key, the study app's AI uses the free beta AI (Google Gemini's free tier, a daily amount per phone). Google may review what is sent, so don't add files with personal information."))) {
                        Picker("Provider", selection: $provider) { ForEach(Ai.providers, id: \.id) { Text($0.label).tag($0.id) } }
                        SecureField(Prefs.aiKey.isEmpty ? "API key" : "Key saved. Paste a new one to replace it", text: $aiKey)
                        TextField("Model (blank = default)", text: $aiModel).autocorrectionDisabled().textInputAutocapitalization(.never)
                        Button("Save AI settings") {
                            Prefs.aiProvider = provider; Prefs.aiModel = aiModel.trimmingCharacters(in: .whitespaces)
                            let k = aiKey.trimmingCharacters(in: .whitespaces); if !k.isEmpty { Prefs.aiKey = k; aiKey = "" }
                            note = "AI settings saved."
                        }
                    }

                    Section(header: Text("Question deck"), footer: Text("In FTCE Study Time, use Library → Export deck for blockers, then paste it here.")) {
                        Text("\(Deck.shared.qs.count) questions loaded")
                        Button("Import deck file") { showImporter = true }
                        TextEditor(text: $paste).frame(height: 80)
                        Button("Import pasted deck") { importData(Data(paste.utf8)); paste = "" }
                        Button("Use starter deck") { Deck.shared.reset(); note = "Starter deck restored." }
                    }

                    Section("Testing") {
                        Button("Lock apps now") { Shield.lock(); st.refresh() }
                        Button("Unlock and clear") {
                            Prefs.owed = 0; Prefs.unlocked = 0; Shield.unlock(); Monitor.stopAll()
                            if Prefs.mode == .credits { Monitor.startDaily() }
                            st.refresh()
                        }
                    }
                }
                if !note.isEmpty { Section { Text(note).foregroundColor(.dsSun) } }
                Section {
                    Button(Flavor.family ? "How to use StudyLock" : "How Doomscroll mode works") { showHelp = true }
                }
                if unlocked || !Flavor.family {
                    Section(header: Text("Beta"), footer: Text("Something not working, a wrong answer, or an idea? Reports go to the app's issue list on GitHub.")) {
                        Button("Report a problem") { showReport = true }
                    }
                }
            }
            .sheet(isPresented: $showReport) { ReportView() }
            .sheet(isPresented: $showHelp) { HelpView(page: Flavor.family ? "StudyLock-for-Parents" : "Doomscroll-Mode") }
            .navigationTitle(Flavor.family ? "Parent settings" : "Settings")
            .onChange(of: photoItem) { item in
                guard let item else { return }
                Task {
                    if let d = try? await item.loadTransferable(type: Data.self), let img = UIImage(data: d) {
                        await MainActor.run { photoB64 = Ai.photoBase64(img); note = "Photo attached." }
                    }
                }
            }
            .familyActivityPicker(isPresented: $showPicker, selection: $selection)
            .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json, .plainText]) { result in
                guard case .success(let url) = result else { return }
                let ok = url.startAccessingSecurityScopedResource()
                defer { if ok { url.stopAccessingSecurityScopedResource() } }
                if let d = try? Data(contentsOf: url) { importData(d) } else { note = "Could not read that file." }
            }
        }
    }

    @ViewBuilder private var assignmentSections: some View {
        Section(header: Text(Flavor.family ? "Assignments" : "AI practice from your notes"),
                footer: Text(Flavor.family ? "Practice uses the assignments that are turned on. Turn off old ones when the class moves on." : "")) {
            let _ = asgVersion
            if Assignments.shared.list.isEmpty { Text("No assignments yet.").foregroundColor(.secondary) }
            ForEach(Assignments.shared.list) { a in
                HStack {
                    VStack(alignment: .leading) {
                        Text(a.title).bold().foregroundColor(a.active ? .primary : .secondary)
                        Text("\(a.subject) · from \(a.source) · grade \(a.grade) · \(a.questions.count) questions").font(.caption).foregroundColor(.secondary)
                    }
                    Spacer()
                    Button(a.active ? "On" : "Off") { Assignments.shared.toggle(a.id); asgVersion += 1 }.buttonStyle(.bordered)
                }
                .swipeActions { Button("Delete", role: .destructive) { Assignments.shared.remove(a.id); asgVersion += 1 } }
            }
        }
        Section("New assignment") {
            TextField("Title, e.g. Fractions homework week 12", text: $aTitle)
            TextField(Flavor.family ? "Subject, e.g. Math" : "Subtest, e.g. Math", text: $aSubject)
            if Flavor.family {
                Picker("Assigned by", selection: $aSchool) { Text("School").tag(true); Text("Parent").tag(false) }.pickerStyle(.segmented)
            }
            TextField(Flavor.family ? "Grade" : "Level (FTCE)", text: $aGrade)
            Stepper("\(aCount) questions", value: $aCount, in: 3...25)
            TextEditor(text: $aText).frame(minHeight: 90)
                .overlay(alignment: .topLeading) { if aText.isEmpty { Text("Paste the assignment or notes (optional with a photo)").foregroundColor(.secondary).padding(6).allowsHitTesting(false) } }
            PhotosPicker(selection: $photoItem, matching: .images) {
                Label(photoB64 == nil ? "Add a photo of the worksheet" : "Photo attached (tap to replace)", systemImage: "camera")
            }
            Button(busy ? "Writing questions…" : "Generate practice") { generate() }.bold().disabled(busy)
        }
    }

    private func generate() {
        guard !aText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || photoB64 != nil else { note = "Paste the assignment or add a photo."; return }
        busy = true; Prefs.grade = aGrade
        let title = aTitle.isEmpty ? (aSubject.isEmpty ? "Assignment" : aSubject) : aTitle
        Task { @MainActor in
            do {
                let qs = try await Ai.generate(title: title, subject: aSubject, grade: aGrade, text: aText, imageB64: photoB64, count: aCount)
                Assignments.shared.add(Assignment(title: title, subject: aSubject, source: aSchool ? "School" : "Parent", grade: aGrade, questions: qs))
                aTitle = ""; aText = ""; photoB64 = nil; photoItem = nil; asgVersion += 1
                note = "Added \(qs.count) questions."
            } catch {
                note = error.localizedDescription
            }
            busy = false
        }
    }

    private func authorize() {
        Task { @MainActor in
            do {
                try await AuthorizationCenter.shared.requestAuthorization(for: childPhone ? .child : .individual)
                st.requestNotifications()
                note = "Screen Time access is on."
            } catch {
                note = "Couldn't get access: \(error.localizedDescription)"
            }
            st.refresh()
        }
    }

    private func save() {
        Prefs.mode = mode
        Prefs.minutesPerCorrect = perCorrect; Prefs.dailyFree = dailyFree; Prefs.maxEarnPerDay = maxEarn
        Prefs.breakEvery = breakEvery; Prefs.breakQuestions = breakQ
        let p = newPin.trimmingCharacters(in: .whitespaces)
        if !p.isEmpty { Prefs.pinHash = Prefs.sha(p); newPin = "" }
        Shield.selection = selection
        Monitor.stopAll()
        if !Prefs.blockerOn {
            Shield.unlock()
            note = "Saved. Turn on Doomscroll mode to start."
            st.refresh(); return
        }
        if mode == .credits {
            Monitor.startDaily()
            Prefs.newDayIfNeeded()
            Prefs.unlocked = 0
            Shield.lock()
        } else {
            Prefs.owed = 0; Prefs.simUsed = 0
            Shield.unlock()
            Monitor.startWindow(minutes: breakEvery, kind: "break")
        }
        note = selection.applicationTokens.isEmpty && selection.categoryTokens.isEmpty
            ? "Saved, but no apps are chosen yet." : "Saved and started."
        st.refresh()
    }

    private func importData(_ d: Data) {
        do { note = "Imported \(try Deck.shared.save(d)) questions." }
        catch { note = "Could not import: \(error.localizedDescription)" }
    }
}
