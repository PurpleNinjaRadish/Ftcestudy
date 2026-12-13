package com.mrt.doomscrollstudy

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Toast
import org.json.JSONObject

/** Beta problem report: form → review (exactly what is posted) → sent. See [Report]. */
class ReportActivity : Activity() {
    private lateinit var store: Store
    private var kind = "bug"
    private var what = ""
    private var expected = ""
    private var include = true
    private var email = ""
    private var crash = ""
    private var step = "form"          // form, review, sending, done, github
    private var error = ""
    private var noRelay = false
    private var result: JSONObject? = null
    private var whatBox: EditText? = null
    private var expBox: EditText? = null
    private var mailBox: EditText? = null
    private var incBox: CheckBox? = null

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Report.installCrashHandler(this)
        store = Store(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        crash = intent.getStringExtra("crash") ?: ""
        if (crash.isNotEmpty()) kind = "crash"
        render()
    }

    private fun page(): LinearLayout {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val m = Ui.dp(this@ReportActivity, 18); setPadding(m, m, m, m * 2)
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Ui.BG)
            addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        return col
    }

    private fun box(hint: String, value: String, lines: Int, type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) = EditText(this).apply {
        this.hint = hint; setText(value); setTextColor(Ui.INK); setHintTextColor(Ui.MUTE); textSize = 16f
        if (lines > 1) { inputType = type or InputType.TYPE_TEXT_FLAG_MULTI_LINE; minLines = lines; gravity = Gravity.TOP or Gravity.START } else inputType = type
        background = Ui.round(this@ReportActivity, Ui.DEEP, 12, Ui.P2, 2)
        val p = Ui.dp(this@ReportActivity, 12); setPadding(p, p, p, p)
    }

    private fun keep() {
        whatBox?.let { what = it.text.toString().trim() }
        expBox?.let { expected = it.text.toString().trim() }
        mailBox?.let { email = it.text.toString().trim() }
        incBox?.let { include = it.isChecked }
    }

    private fun title() = Report.title(kind, what)
    private fun details() = Report.details(this, store, kind, include, crash)
    private fun body() = Report.body(what, expected, details())

    private fun render() {
        whatBox = null; expBox = null; mailBox = null; incBox = null
        when (step) { "form" -> form(); "done" -> done(); "github" -> github(); else -> review() }
    }

    private fun form() {
        val col = page()
        col.addView(Ui.text(this, "Report a problem", 28f, true))
        col.addView(Ui.text(this, "Beta · ${Report.APP_NAME}", 14f, true, Ui.SUN))
        col.addView(Ui.text(this, "Your report goes to the app's public issue list on GitHub so it can be fixed. Please leave out names and other personal information." +
            if (BuildConfig.FAMILY) " Students: ask a parent before sending." else "", 14f, color = Ui.MUTE))
        if (crash.isNotEmpty()) col.addView(Ui.text(this, "About: the app closing unexpectedly. The technical error will be included.", 14f, true), Ui.lp(this, 6))

        val c = Ui.card(this)
        c.addView(Ui.text(this, "What kind of problem?", 17f, true))
        val rg = RadioGroup(this)
        Report.KINDS.forEachIndexed { i, (k, label) ->
            rg.addView(RadioButton(this).apply {
                text = label; setTextColor(Ui.INK); textSize = 16f; id = 500 + i
                buttonTintList = ColorStateList.valueOf(Ui.SUN)
            })
            if (k == kind) rg.check(500 + i)
        }
        rg.setOnCheckedChangeListener { _, id -> kind = Report.KINDS.getOrNull(id - 500)?.first ?: "bug" }
        c.addView(rg)
        c.addView(Ui.text(this, "What happened?", 17f, true), Ui.lp(this, 12))
        whatBox = box(when (kind) { "question" -> "Which answer looks wrong, and why?"; "crash" -> "What were you doing right before it froze or closed?"; "idea" -> "What would make the app better for you?"; else -> "What were you doing, and what went wrong?" }, what, 4)
        c.addView(whatBox)
        c.addView(Ui.text(this, "What did you expect? (optional)", 17f, true), Ui.lp(this, 12))
        expBox = box("", expected, 2); c.addView(expBox)
        incBox = CheckBox(this).apply {
            text = "Include app and phone details (no personal information)"; setTextColor(Ui.INK); textSize = 15f; isChecked = include
            buttonTintList = ColorStateList.valueOf(Ui.SUN)
        }
        c.addView(incBox, Ui.lp(this, 12))
        c.addView(Ui.text(this, "Email for a follow-up (optional)", 17f, true), Ui.lp(this, 12))
        mailBox = box("you@example.com", email, 1, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS); c.addView(mailBox)
        c.addView(Ui.text(this, "Only the developer sees this. It is not posted on GitHub.", 13f, color = Ui.MUTE))
        col.addView(c, Ui.lp(this, 12))
        if (error.isNotEmpty()) col.addView(Ui.text(this, error, 15f, true, Ui.CORAL), Ui.lp(this, 8))
        col.addView(Ui.button(this, "Review my report", true) {
            keep()
            error = when {
                what.length < 8 -> "Tell us a little more about what happened."
                Report.EMAIL.containsMatchIn("$what $expected") -> "Please take the email address out of the report. Use the follow-up box instead; it stays private."
                else -> ""
            }
            if (error.isEmpty()) step = "review"
            render()
        }, Ui.lp(this, 12))
        col.addView(Ui.button(this, "Cancel") { finish() }, Ui.lp(this, 8))
    }

    private fun review() {
        val col = page()
        val busy = step == "sending"
        col.addView(Ui.text(this, "Review your report", 26f, true))
        col.addView(Ui.text(this, "This is exactly what will be posted publicly." + if (email.isNotEmpty()) " Your email is sent privately and is not shown here." else "", 14f, color = Ui.MUTE))
        val c = Ui.card(this)
        c.addView(Ui.text(this, title(), 16f, true))
        c.addView(Ui.text(this, body(), 12f).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true) })
        col.addView(c, Ui.lp(this, 10))
        if (error.isNotEmpty()) col.addView(Ui.text(this, error, 15f, true, Ui.CORAL), Ui.lp(this, 8))
        if (!noRelay) {
            col.addView(Ui.button(this, if (busy) "Sending…" else "Send report", true) { if (!busy) send() }.apply { alpha = if (busy) .5f else 1f }, Ui.lp(this, 12))
            col.addView(Ui.text(this, "No GitHub account needed.", 13f, color = Ui.MUTE))
        }
        col.addView(Ui.button(this, if (noRelay) "Open on GitHub to post it" else "Post it on GitHub instead", noRelay) {
            Report.open(this, Report.githubUrl(title(), what, expected, details())); step = "github"; render()
        }, Ui.lp(this, 10))
        col.addView(Ui.row(this,
            Ui.button(this, "Copy report") {
                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Report", title() + "\n\n" + body()))
                Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
            },
            Ui.button(this, "Edit") { step = "form"; error = ""; render() }
        ), Ui.lp(this, 10))
    }

    private fun send() {
        step = "sending"; error = ""; render()
        val payload = JSONObject().put("v", 1).put("kind", kind).put("title", title()).put("body", body()).put("contact", email)
        Thread {
            val r = try { Report.send(payload) } catch (e: Exception) { JSONObject().put("ok", false).put("error", e.message ?: "Could not send the report.") }
            runOnUiThread {
                when {
                    r.optBoolean("ok") -> {
                        result = r; step = "done"
                        Report.remember(this, r.optInt("number"), r.optString("url"), title())
                    }
                    r.optBoolean("noRelay") -> {
                        noRelay = true; step = "review"
                        error = "Sending without an account isn't set up yet. Post it on GitHub instead (a free account is needed), or copy it."
                    }
                    else -> { step = "review"; error = r.optString("error", "The report did not go through.") }
                }
                render()
            }
        }.start()
    }

    private fun done() {
        val col = page()
        val r = result ?: JSONObject()
        col.addView(Ui.text(this, "Thanks for the report!", 26f, true))
        col.addView(Ui.text(this, "Report #${r.optInt("number")} is filed. You can follow it on GitHub.", 16f))
        val url = r.optString("url")
        if (url.isNotEmpty()) col.addView(Ui.button(this, "View it on GitHub") { Report.open(this, url) }, Ui.lp(this, 12))
        col.addView(Ui.button(this, "Done", true) { finish() }, Ui.lp(this, 10))
    }

    private fun github() {
        val col = page()
        col.addView(Ui.text(this, "Finish on GitHub", 26f, true))
        col.addView(Ui.text(this, "GitHub opened with your report filled in. Sign in (or make a free account), check it, and tap Create.", 16f))
        col.addView(Ui.text(this, "If GitHub didn't open, use Copy report and send it to the developer another way.", 14f, color = Ui.MUTE))
        col.addView(Ui.button(this, "Back to my report") { step = "review"; render() }, Ui.lp(this, 12))
        col.addView(Ui.button(this, "Done", true) { finish() }, Ui.lp(this, 10))
    }
}
