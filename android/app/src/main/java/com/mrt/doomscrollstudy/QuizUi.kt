package com.mrt.doomscrollstudy

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** A FrameLayout that swallows the Back key, so the break can't be dismissed with Back. */
class BackBlockingFrame(c: Context) : FrameLayout(c) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.dispatchKeyEvent(event)
    }
}

/**
 * The practice break. Used full screen over a blocked app (inline = false)
 * and inside the app's own Practice screen (inline = true).
 */
class QuizUi(
    private val c: Context,
    private val store: Store,
    private val inline: Boolean,
    private val onClose: () -> Unit
) {
    private val h = Handler(Looper.getMainLooper())
    private val box = Ui.card(c).apply {
        background = Ui.round(c, Ui.PANEL, 22, Ui.SUN, 3)
        setPadding(Ui.dp(c, 22), Ui.dp(c, 20), Ui.dp(c, 22), Ui.dp(c, 20))
    }
    val root: View
    private val credits = store.credits
    private val voluntary = store.debt == 0 || credits
    private var total = maxOf(store.debt, 1)
    private var done = 0
    var finished = false
        private set

    init {
        val frame = FrameLayout(c)
        frame.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
            .apply { val m = Ui.dp(c, 16); setMargins(m, m, m, m) })
        val scroll = ScrollView(c).apply { isFillViewport = true; addView(frame, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        root = if (inline) scroll.apply { setBackgroundColor(Ui.BG) } else BackBlockingFrame(c).apply {
            setBackgroundColor(0xF20D3B45.toInt())
            isFocusable = true; isFocusableInTouchMode = true
            addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        when {
            credits && !inline -> creditIntro()
            !voluntary && !inline -> intro()
            else -> ask()
        }
    }

    private fun creditIntro() {
        box.removeAllViews()
        add(Ui.text(c, "Out of screen time", 26f, true), 0)
        add(Ui.text(c, "Each correct answer earns ${store.perCorrectMin} min. Earned today: ${store.earnedTodaySec / 60} of ${store.maxEarnMin} min."))
        add(Ui.text(c, "Your parent sets these limits.", 14f, color = Ui.MUTE))
        add(Ui.button(c, "Earn screen time", true) { ask() }, 14)
    }

    private fun add(v: View, top: Int = 8) = box.addView(v, Ui.lp(c, top))

    private fun intro() {
        box.removeAllViews()
        add(Ui.text(c, "Practice break", 26f, true), 0)
        add(Ui.text(c, "Answer ${store.debt} question${if (store.debt > 1) "s" else ""} to keep scrolling."))
        val note = when {
            store.mode == "strict" -> "Strict mode: no delays."
            store.canSnooze() -> "You can delay once. When the ${store.snoozeMin} minutes are up, every question you owe has to be done before you can scroll again."
            else -> "Your delay is used up. Clear what you owe to get back in."
        }
        add(Ui.text(c, note, 14f, color = Ui.MUTE))
        add(Ui.button(c, "Start", true) { ask() }, 14)
        if (store.canSnooze()) add(Ui.button(c, "Delay ${store.snoozeMin} min (one time)") { store.snooze(); onClose() })
    }

    private fun ask() {
        box.removeAllViews()
        val q = store.pick()
        if (q == null) {
            add(Ui.text(c, "No questions loaded", 22f, true), 0)
            add(Ui.text(c, "Import a deck in ${Report.APP_NAME} settings.", color = Ui.MUTE))
            add(Ui.button(c, "Close") { onClose() }, 14)
            return
        }
        val top = when {
            credits -> "Screen time: ${store.bankMin()} min · earned today ${store.earnedTodaySec / 60}/${store.maxEarnMin}"
            voluntary -> "$done answered · ${store.points} pts"
            else -> "${done + 1} of $total"
        }
        add(Ui.text(c, "${q.subtest.ifBlank { "Practice" }}   ·   $top", 14f, color = Ui.MUTE), 0)
        add(Ui.text(c, q.q, 18f, true))
        val buttons = mutableListOf<TextView>()
        q.choices.forEachIndexed { i, ch ->
            val b = Ui.choice(c, "${"ABCD".getOrElse(i) { '?' }}. $ch") { answer(q, i, buttons) }
            buttons.add(b); add(b)
        }
        if (inline) add(Ui.button(c, if (voluntary) "Done" else "Close") { onClose() }, 14)
        else if (credits && store.bankSec > 0) add(Ui.button(c, "Back to the app (${store.bankMin()} min)") { onClose() }, 14)
    }

    private fun answer(q: Q, i: Int, buttons: List<TextView>) {
        if (buttons.any { !it.isClickable }) return
        val ok = i == q.answer
        buttons.forEachIndexed { j, b ->
            b.isClickable = false
            if (j == q.answer) b.background = Ui.round(c, Ui.RIGHT, 14, Ui.SEA, 2)
            else if (j == i) b.background = Ui.round(c, Ui.WRONG, 14, Ui.CORAL, 2)
        }
        store.markMissed(q.id, !ok)
        if (ok && credits) {
            val m = store.earn()
            add(Ui.text(c, if (m > 0) "Correct! +$m min screen time" else "Correct! Daily earning limit reached.", 17f, true, Ui.SUN))
            h.postDelayed({ next(true) }, 1100)
        } else if (ok) {
            add(Ui.text(c, "Correct! +2", 17f, true, Ui.SUN))
            h.postDelayed({ next(true) }, 900)
        } else {
            // Wrong answers still count, after 5 seconds with the explanation on screen.
            val exp = Ui.card(c).apply { background = Ui.round(c, Ui.BG, 12) }
            exp.addView(Ui.text(c, "Answer: ${q.choices[q.answer]}", 16f, true))
            if (q.explanation.isNotBlank()) exp.addView(Ui.text(c, q.explanation, 14f))
            add(exp, 10)
            val btn = Ui.button(c, "Read it… 5", true) {}
            btn.isClickable = false; btn.alpha = 0.5f
            add(btn, 12)
            var n = 5
            val tick = object : Runnable {
                override fun run() {
                    n--
                    if (n > 0) { btn.text = "Read it… $n"; h.postDelayed(this, 1000) }
                    else { btn.text = "Continue"; btn.alpha = 1f; btn.isClickable = true; btn.setOnClickListener { next(false) } }
                }
            }
            h.postDelayed(tick, 1000)
        }
    }

    private fun next(ok: Boolean) {
        store.answer(ok)
        done++
        if (voluntary) return ask()
        if (store.debt > 0) {
            if (done >= total) total = done + store.debt
            return ask()
        }
        finished = true
        box.removeAllViews()
        add(Ui.text(c, "All clear!", 26f, true), 0)
        add(Ui.text(c, "+5 bonus · ${store.points} points total", 16f, true, Ui.SUN))
        add(Ui.text(c, "Next practice break in about ${maxOf(1, store.nextInSec() / 60)} minutes in your feeds.", 15f, color = Ui.MUTE))
        add(Ui.button(c, if (inline) "Done" else "Back to scrolling", true) { onClose() }, 14)
    }

    fun dispose() = h.removeCallbacksAndMessages(null)
}
