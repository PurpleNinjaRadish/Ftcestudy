package com.mrt.doomscrollstudy

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var store: Store
    private var unlocked = false
    private var practicing: QuizUi? = null
    private val pickDeck = 7
    private val pickPhoto = 8
    private val family = BuildConfig.FAMILY

    /** New-assignment form, kept here so it survives screen refreshes and the photo picker. */
    private class Form { var title = ""; var subject = ""; var source = "Parent"; var text = ""; var count = 10; var photo: String? = null; var busy = false }
    private val form = Form()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Report.installCrashHandler(this)
        store = Store(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
    }

    override fun onResume() { super.onResume(); if (practicing == null) render() }

    @Deprecated("Back closes the practice screen")
    override fun onBackPressed() {
        if (practicing != null) closePractice() else super.onBackPressed()
    }

    private fun page(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val m = Ui.dp(this@MainActivity, 18); setPadding(m, m, m, m * 2)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        return col
    }

    private fun serviceOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith("$packageName/") }
    }

    private fun render() {
        val col = page()
        col.addView(Ui.text(this, if (family) "StudyLock" else "Doomscroll mode", 28f, true))
        col.addView(Ui.text(this, if (family) "Social apps stay locked until screen time is earned by practicing what's assigned."
            else "Practice breaks inside your feeds, using the questions from the exam you're studying. The AI key below also powers AI help in ${Report.APP_NAME}.", 15f, color = Ui.MUTE))
        col.addView(Ui.button(this, if (family) "How to use StudyLock" else "How Doomscroll mode works") {
            startActivity(Intent(this, HelpActivity::class.java).putExtra("page", if (family) "StudyLock-for-Parents" else "Doomscroll-Mode"))
        }, Ui.lp(this, 10))
        if (!family) {
            col.addView(Ui.button(this, "Back to ${Report.APP_NAME}", true) { startActivity(Intent(this, StudyTimeActivity::class.java)) }, Ui.lp(this, 12))
            val dc = Ui.card(this)
            val sw = CheckBox(this).apply {
                text = "Doomscroll mode"; textSize = 18f; setTextColor(Ui.INK); isChecked = store.blockerOn
                setOnCheckedChangeListener { _, on ->
                    if (store.pinHash.isNotEmpty() && !unlocked) { isChecked = !on; Toast.makeText(this@MainActivity, "Unlock settings with your PIN first", Toast.LENGTH_SHORT).show() }
                    else { store.blockerOn = on; render() }
                }
            }
            dc.addView(sw)
            dc.addView(Ui.text(this, "Practice breaks every few minutes in Instagram, X, YouTube Shorts and TikTok, using your Study Time questions.", 14f, color = Ui.MUTE))
            col.addView(dc, Ui.lp(this, 12))
        }
        if (store.blockerOn) statusCard(col)
        col.addView(Ui.button(this, "Practice now", true) { openPractice() }, Ui.lp(this, 12))
        val parentView = !(store.pinHash.isNotEmpty() && !unlocked)
        if (parentView || !family) crashCard(col)
        if (parentView) settings(col) else lockCard(col)
        if (parentView || !family) reportCard(col)
    }

    // ---- beta problem reports (see Report.kt) ----
    private fun crashCard(col: LinearLayout) {
        val t = Report.lastCrash(this)
        if (t.isEmpty()) return
        val c = Ui.card(this)
        c.addView(Ui.text(this, "The app closed unexpectedly", 20f, true, Ui.SUN))
        c.addView(Ui.text(this, "${Report.APP_NAME} closed by itself last time. Sending a report helps get it fixed. It includes the technical error only.", 14f, color = Ui.MUTE))
        c.addView(Ui.row(this,
            Ui.button(this, "Report it", true) { Report.clearCrash(this); startActivity(Intent(this, ReportActivity::class.java).putExtra("crash", t)) },
            Ui.button(this, "Not now") { Report.clearCrash(this); render() }), Ui.lp(this, 8))
        col.addView(c, Ui.lp(this, 12))
    }

    private fun reportCard(col: LinearLayout) {
        val c = Ui.card(this)
        c.addView(Ui.text(this, "Beta: report a problem", 20f, true))
        c.addView(Ui.text(this, "Something not working, a wrong answer, or an idea? Reports go to the app's issue list on GitHub.", 14f, color = Ui.MUTE))
        c.addView(Ui.button(this, "Report a problem") { startActivity(Intent(this, ReportActivity::class.java)) }, Ui.lp(this, 8))
        val h = Report.history(this)
        if (h.length() > 0) {
            c.addView(Ui.text(this, "Your reports", 15f, true), Ui.lp(this, 10))
            for (i in 0 until minOf(h.length(), 5)) {
                val r = h.getJSONObject(i)
                c.addView(Ui.text(this, "#${r.optInt("n")} ${r.optString("title").removePrefix("[Beta] ")}", 14f, color = Ui.SEA).apply {
                    setOnClickListener { Report.open(this@MainActivity, r.optString("url")) }
                })
            }
        }
        col.addView(c, Ui.lp(this, 14))
    }

    private fun statusCard(col: LinearLayout) {
        val c = Ui.card(this)
        c.addView(Ui.text(this, if (store.credits) { store.newDay(); "${store.bankMin()} min screen time   ·   ${store.points} points" }
            else "${store.debt} owed   ·   ${store.points} points", 22f, true, Ui.SUN))
        if (store.credits) c.addView(Ui.text(this, "Earned today: ${store.earnedTodaySec / 60} of ${store.maxEarnMin} min. Answer questions in Practice to earn more.", 14f, color = Ui.MUTE))
        val snooze = if (store.snoozing()) " Delayed right now." else ""
        c.addView(Ui.text(this, "Next break after about ${maxOf(1, store.nextInSec() / 60)} min in your feeds. ${store.correct} of ${store.answered} right.$snooze", 14f, color = Ui.MUTE))
        if (serviceOn()) {
            c.addView(Ui.text(this, "Blocker is on.", 15f, true, Ui.SEA))
        } else {
            c.addView(Ui.text(this, "Blocker is off. Turn on ${Report.APP_NAME} under Accessibility.", 15f, true, Ui.CORAL))
            c.addView(Ui.text(this, "If Android says the setting is restricted: open App info for ${Report.APP_NAME}, tap the ⋮ menu, choose \"Allow restricted settings\", then try again.", 13f, color = Ui.MUTE))
            c.addView(Ui.button(this, "Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, Ui.lp(this, 8))
            c.addView(Ui.button(this, "Open App info") {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }, Ui.lp(this, 8))
        }
        col.addView(c, Ui.lp(this, 14))
    }

    private fun lockCard(col: LinearLayout) {
        val c = Ui.card(this)
        c.addView(Ui.text(this, "Settings are locked", 20f, true))
        val pin = EditText(this).apply { hint = "PIN"; inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD; setTextColor(Ui.INK) }
        c.addView(pin)
        c.addView(Ui.button(this, "Unlock", true) {
            if (Store.sha(pin.text.toString()) == store.pinHash) { unlocked = true; render() }
            else Toast.makeText(this, "Wrong PIN", Toast.LENGTH_SHORT).show()
        }, Ui.lp(this, 8))
        col.addView(c, Ui.lp(this, 14))
    }

    private fun settings(col: LinearLayout) {
        // Mode
        val mc = Ui.card(this)
        mc.addView(Ui.text(this, "Mode", 20f, true))
        val rg = RadioGroup(this)
        val strict = RadioButton(this).apply { text = "Strict: blocked until you answer. No delays."; setTextColor(Ui.INK); id = 101 }
        val passive = RadioButton(this).apply { text = "Passive: delay once for 30 min, then everything owed must be done before you can scroll."; setTextColor(Ui.INK); id = 102 }
        val credit = RadioButton(this).apply { text = "Screen time credits: feeds stay locked until screen time is earned with correct answers."; setTextColor(Ui.INK); id = 103 }
        rg.addView(strict); rg.addView(passive); rg.addView(credit)
        rg.check(when (store.mode) { "strict" -> 101; "credits" -> 103; else -> 102 })
        mc.addView(rg)
        col.addView(mc, Ui.lp(this, 14))

        // Timing
        val tc = Ui.card(this)
        tc.addView(Ui.text(this, "Timing", 20f, true))
        val minMin = Ui.num(this, store.minMin); val maxMin = Ui.num(this, store.maxMin)
        val perMin = Ui.num(this, store.perMin); val perMax = Ui.num(this, store.perMax)
        val snooze = Ui.num(this, store.snoozeMin); val maxDebt = Ui.num(this, store.maxDebt)
        tc.addView(Ui.row(this, Ui.text(this, "Every"), minMin, Ui.text(this, "to"), maxMin, Ui.text(this, "min")))
        tc.addView(Ui.row(this, Ui.text(this, "ask"), perMin, Ui.text(this, "to"), perMax, Ui.text(this, "questions")))
        tc.addView(Ui.row(this, Ui.text(this, "Delay"), snooze, Ui.text(this, "min · most owed"), maxDebt))
        col.addView(tc, Ui.lp(this, 12))

        // Credits (parent-set)
        val cc = Ui.card(this)
        cc.addView(Ui.text(this, "Screen time credits", 20f, true))
        cc.addView(Ui.text(this, "Used in credits mode. Lock these with a PIN so only a parent can change them.", 14f, color = Ui.MUTE))
        val perCorrect = Ui.num(this, store.perCorrectMin); val dailyFree = Ui.num(this, store.dailyFreeMin); val maxEarn = Ui.num(this, store.maxEarnMin)
        cc.addView(Ui.row(this, Ui.text(this, "Each correct answer earns"), perCorrect, Ui.text(this, "min")))
        cc.addView(Ui.row(this, Ui.text(this, "Free minutes each day"), dailyFree))
        cc.addView(Ui.row(this, Ui.text(this, "Most earned per day"), maxEarn, Ui.text(this, "min")))
        val bonus = Ui.num(this, 15)
        cc.addView(Ui.row(this, Ui.text(this, "Parent bonus"), bonus, Ui.button(this, "Give") {
            store.grant((bonus.text.toString().toIntOrNull() ?: 0).coerceIn(0, 240)); Toast.makeText(this, "Added", Toast.LENGTH_SHORT).show(); render()
        }))
        col.addView(cc, Ui.lp(this, 12))

        // Apps
        val ac = Ui.card(this)
        ac.addView(Ui.text(this, "Apps to interrupt", 20f, true))
        val boxes = Store.SITES.map { (k, v) ->
            k to CheckBox(this).apply { text = v.first; setTextColor(Ui.INK); isChecked = k in store.sites }.also { ac.addView(it) }
        }
        val yt = CheckBox(this).apply { text = "YouTube: Shorts only (uncheck to block all of YouTube)"; setTextColor(Ui.INK); isChecked = store.ytShortsOnly }
        ac.addView(yt)
        col.addView(ac, Ui.lp(this, 12))

        // PIN
        val pc = Ui.card(this)
        pc.addView(Ui.text(this, "PIN lock", 20f, true))
        pc.addView(Ui.text(this, "Optional. With a PIN, settings, passive mode and clearing owed questions need the PIN. For students, also use Google Family Link to stop the app from being removed.", 14f, color = Ui.MUTE))
        val pin = EditText(this).apply {
            hint = if (store.pinHash.isEmpty()) "New PIN (blank = none)" else "PIN is set. Type a new one to change it"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD; setTextColor(Ui.INK); setHintTextColor(Ui.MUTE)
        }
        pc.addView(pin)
        col.addView(pc, Ui.lp(this, 12))

        col.addView(Ui.button(this, "Save settings", true) {
            fun n(e: EditText, a: Int, b: Int, d: Int) = (e.text.toString().toIntOrNull() ?: d).coerceIn(a, b)
            store.mode = when (rg.checkedRadioButtonId) { 101 -> "strict"; 103 -> "credits"; else -> "passive" }
            store.perCorrectMin = n(perCorrect, 1, 60, 3); store.dailyFreeMin = n(dailyFree, 0, 240, 0); store.maxEarnMin = n(maxEarn, 0, 600, 60)
            store.minMin = n(minMin, 1, 60, 5); store.maxMin = maxOf(store.minMin, n(maxMin, 1, 60, 10))
            store.perMin = n(perMin, 1, 5, 1); store.perMax = maxOf(store.perMin, n(perMax, 1, 5, 3))
            store.snoozeMin = n(snooze, 5, 120, 30); store.maxDebt = n(maxDebt, 3, 50, 15)
            store.sites = boxes.filter { it.second.isChecked }.map { it.first }.toSet()
            store.ytShortsOnly = yt.isChecked
            val np = pin.text.toString().trim(); if (np.isNotEmpty()) store.pinHash = Store.sha(np)
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            render()
        }, Ui.lp(this, 14))

        assignmentsCard(col)
        aiCard(col)

        // Deck
        val dc = Ui.card(this)
        dc.addView(Ui.text(this, "Question deck", 20f, true))
        dc.addView(Ui.text(this, "${store.deck().size} questions loaded. Import a deck exported from Study Time, a JSON file, or a CSV with question,A,B,C,D,answer,explanation,subtest.", 14f, color = Ui.MUTE))
        dc.addView(Ui.button(this, "Import deck file") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*" }, pickDeck)
        }, Ui.lp(this, 8))
        val paste = EditText(this).apply { hint = "…or paste deck JSON here"; setTextColor(Ui.INK); setHintTextColor(Ui.MUTE); minLines = 3 }
        dc.addView(paste)
        dc.addView(Ui.button(this, "Import pasted deck") { importText(paste.text.toString()) }, Ui.lp(this, 8))
        dc.addView(Ui.button(this, "Use starter deck") { store.resetDeck(); render() }, Ui.lp(this, 8))
        col.addView(dc, Ui.lp(this, 12))

        // Tools
        val xc = Ui.card(this)
        xc.addView(Ui.text(this, "Test and reset", 20f, true))
        xc.addView(Ui.button(this, "Test a break now") {
            store.checkNow(); Toast.makeText(this, "Open Instagram, X, Shorts or TikTok to see the break", Toast.LENGTH_LONG).show(); render()
        }, Ui.lp(this, 8))
        xc.addView(Ui.button(this, "Clear owed questions") { store.clear(); render() }, Ui.lp(this, 8))
        col.addView(xc, Ui.lp(this, 12))
    }

    private fun importText(t: String) {
        try { val qs = store.parseDeck(t); store.saveDeck(qs); Toast.makeText(this, "Imported ${qs.size} questions", Toast.LENGTH_SHORT).show(); render() }
        catch (e: Exception) { Toast.makeText(this, "Could not import: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    @Deprecated("Simple file picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode == pickPhoto && resultCode == RESULT_OK && uri != null) {
            try {
                form.photo = Ai.photoBase64(contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                Toast.makeText(this, "Photo attached", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { Toast.makeText(this, e.message ?: "Could not read that picture", Toast.LENGTH_LONG).show() }
            render(); return
        }
        if (requestCode == pickDeck && resultCode == RESULT_OK && uri != null) {
            try { importText(contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) }
            catch (e: Exception) { Toast.makeText(this, "Could not read that file", Toast.LENGTH_LONG).show() }
        }
    }

    private fun assignmentsCard(col: LinearLayout) {
        val c = Ui.card(this)
        c.addView(Ui.text(this, if (family) "Assignments" else "AI practice from your notes", 20f, true))
        c.addView(Ui.text(this, if (family) "Add what the school or you assigned. AI writes practice questions at the student's grade level. Practice uses the assignments that are turned on."
            else "Paste notes or snap a page, and AI writes exam-style questions from it.", 14f, color = Ui.MUTE))
        store.assignments().forEach { a ->
            val row = Ui.card(this).apply { background = Ui.round(this@MainActivity, Ui.DEEP, 14) }
            row.addView(Ui.text(this, "${a.title}  ·  ${a.questions.size} questions", 16f, true, if (a.active) Ui.INK else Ui.MUTE))
            row.addView(Ui.text(this, "${a.subject} · from ${a.source} · grade ${a.grade}${if (a.active) "" else " · off"}", 13f, color = Ui.MUTE))
            row.addView(Ui.row(this,
                Ui.button(this, if (a.active) "Turn off" else "Turn on") { store.toggleAssignment(a.id); render() },
                Ui.button(this, "Delete") { store.removeAssignment(a.id); render() }))
            c.addView(row, Ui.lp(this, 8))
        }
        // New assignment
        c.addView(Ui.text(this, "New assignment", 17f, true), Ui.lp(this, 14))
        fun field(hint: String, value: String, lines: Int = 1) = EditText(this).apply {
            this.hint = hint; setText(value); setTextColor(Ui.INK); setHintTextColor(Ui.MUTE); minLines = lines
        }
        val title = field("Title, e.g. Fractions homework week 12", form.title)
        val subject = field(if (family) "Subject, e.g. Math" else "Subtest, e.g. Math", form.subject)
        val text = field("Paste the assignment, reading passage or notes (optional if you add a photo)", form.text, 4)
        c.addView(title); c.addView(subject)
        val src = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("School", "Parent").forEachIndexed { i, s -> src.addView(RadioButton(this).apply { setText("From $s"); setTextColor(Ui.INK); id = 300 + i }) }
        src.check(if (form.source == "School") 300 else 301)
        if (family) c.addView(src)
        val grade = Ui.num(this, 0).apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; setText(store.grade) }
        val count = Ui.num(this, form.count)
        c.addView(Ui.row(this, Ui.text(this, if (family) "Grade" else "Level"), grade, Ui.text(this, "Questions"), count))
        c.addView(text)
        fun keep() {
            form.title = title.text.toString(); form.subject = subject.text.toString(); form.text = text.text.toString()
            form.source = if (src.checkedRadioButtonId == 300) "School" else "Parent"
            form.count = (count.text.toString().toIntOrNull() ?: 10).coerceIn(3, 25)
            store.grade = grade.text.toString().trim()
        }
        c.addView(Ui.button(this, if (form.photo == null) "Add a photo of the worksheet" else "Photo attached (tap to replace)") {
            keep(); startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "image/*" }, pickPhoto)
        }, Ui.lp(this, 8))
        c.addView(Ui.button(this, if (form.busy) "Writing questions…" else "Generate practice", true) {
            if (form.busy) return@button
            keep()
            if (form.text.isBlank() && form.photo == null) { Toast.makeText(this, "Paste the assignment or add a photo", Toast.LENGTH_SHORT).show(); return@button }
            form.busy = true; render()
            val f = form; val provider = store.aiProvider; val key = store.aiKey; val model = store.aiModel; val g = store.grade
            Thread {
                try {
                    val qs = Ai.generate(provider, key, model, f.title.ifBlank { f.subject.ifBlank { "Assignment" } }, f.subject, g, f.text, f.photo, f.count)
                    runOnUiThread {
                        store.addAssignment(Assignment(java.util.UUID.randomUUID().toString(), f.title.ifBlank { f.subject.ifBlank { "Assignment" } },
                            f.subject, f.source, g, true, qs))
                        f.title = ""; f.text = ""; f.photo = null; f.busy = false
                        Toast.makeText(this, "Added ${qs.size} questions", Toast.LENGTH_SHORT).show(); render()
                    }
                } catch (e: Exception) {
                    runOnUiThread { f.busy = false; Toast.makeText(this, e.message ?: "Something went wrong", Toast.LENGTH_LONG).show(); render() }
                }
            }.start()
        }, Ui.lp(this, 8))
        col.addView(c, Ui.lp(this, 12))
    }

    private fun aiCard(col: LinearLayout) {
        val c = Ui.card(this)
        c.addView(Ui.text(this, "AI question writer", 20f, true))
        c.addView(Ui.text(this, "Uses your own API key. Assignment text and photos are sent to the provider you pick to write the questions; nothing else leaves the phone. A free Gemini key comes from Google AI Studio.", 14f, color = Ui.MUTE))
        if (!BuildConfig.FAMILY) c.addView(Ui.text(this, "Optional in ${Report.APP_NAME}: without a key, the study app's AI uses the free beta AI (Google Gemini's free tier, a daily amount per phone). Google may review what is sent, so don't add files with personal information.", 14f, color = Ui.MUTE))
        val rg = RadioGroup(this)
        Ai.PROVIDERS.entries.forEachIndexed { i, (k, label) -> rg.addView(RadioButton(this).apply { text = label; setTextColor(Ui.INK); id = 400 + i; tag = k }) }
        rg.check(400 + Ai.PROVIDERS.keys.indexOf(store.aiProvider).coerceAtLeast(0))
        c.addView(rg)
        val key = EditText(this).apply {
            hint = if (store.aiKey.isEmpty()) "API key" else "Key saved. Paste a new one to replace it"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(Ui.INK); setHintTextColor(Ui.MUTE)
        }
        val model = EditText(this).apply { hint = "Model (blank = default)"; setText(store.aiModel); setTextColor(Ui.INK); setHintTextColor(Ui.MUTE) }
        c.addView(key); c.addView(model)
        c.addView(Ui.button(this, "Save AI settings") {
            store.aiProvider = (findViewById<RadioButton>(rg.checkedRadioButtonId)?.tag as? String) ?: "gemini"
            key.text.toString().trim().let { if (it.isNotEmpty()) store.aiKey = it }
            store.aiModel = model.text.toString().trim()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show(); render()
        }, Ui.lp(this, 8))
        col.addView(c, Ui.lp(this, 12))
    }

    private fun openPractice() {
        val q = QuizUi(this, store, true) { closePractice() }
        practicing = q
        setContentView(q.root)
    }

    private fun closePractice() { practicing?.dispose(); practicing = null; render() }
}
