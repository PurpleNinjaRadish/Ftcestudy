package com.mrt.doomscrollstudy

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/**
 * Watches which app is on screen. While a blocked app is open it counts time;
 * when questions are owed it covers the app with the practice break.
 */
class BlockerService : AccessibilityService() {
    private lateinit var store: Store
    private val h = Handler(Looper.getMainLooper())
    private var fg: String? = null
    private var overlay: View? = null
    private var ui: QuizUi? = null
    private var ime: Set<String> = emptySet()
    private var focus: AudioFocusRequest? = null

    companion object {
        const val TICK_SEC = 5
        // View ids YouTube uses for the Shorts player. If YouTube changes them,
        // turn off "Shorts only" in settings to block the whole YouTube app.
        val SHORTS_IDS = listOf(
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/reel_player_page_container",
            "com.google.android.youtube:id/reel_watch_player",
            "com.google.android.youtube:id/reel_progress_bar"
        )
    }

    override fun onServiceConnected() {
        Report.installCrashHandler(this)
        store = Store(this)
        ime = try {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.map { it.packageName }.toSet()
        } catch (e: Exception) { emptySet() }
        h.post(tick)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null || e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg in ime) return
        if (pkg != fg) { fg = pkg; evaluate(false) }
    }

    override fun onInterrupt() {}

    override fun onDestroy() { h.removeCallbacksAndMessages(null); hide(); super.onDestroy() }

    private val tick = object : Runnable {
        override fun run() { evaluate(true); h.postDelayed(this, TICK_SEC * 1000L) }
    }

    private fun onTarget(): Boolean {
        val site = Store.siteFor(fg) ?: return false
        if (site !in store.sites) return false
        if (!(getSystemService(POWER_SERVICE) as PowerManager).isInteractive) return false
        if (site == "shorts" && store.ytShortsOnly && overlay == null) return inShorts()
        return true
    }

    private fun inShorts(): Boolean {
        val root = rootInActiveWindow ?: return false
        return try { SHORTS_IDS.any { root.findAccessibilityNodeInfosByViewId(it).isNotEmpty() } } catch (e: Exception) { false }
    }

    private fun evaluate(count: Boolean) {
        if (!::store.isInitialized) return
        if (!store.blockerOn || !onTarget()) { hide(); return }
        if (store.blocked()) { show(); return }
        if (count) {
            if (store.credits) {
                val before = store.bankSec
                store.spend(TICK_SEC)
                if (before > 60 && store.bankSec <= 60)
                    android.widget.Toast.makeText(this, "1 minute of screen time left", android.widget.Toast.LENGTH_LONG).show()
            } else store.addActive(TICK_SEC)
            if (store.blocked()) show()
        }
    }

    private fun show() {
        if (overlay != null) { if (ui?.finished == true) hide() else return }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val u = QuizUi(this, store, false) { hide() }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(u.root, lp)
            overlay = u.root; ui = u
            u.root.requestFocus()
            pauseMedia()
        } catch (e: Exception) { u.dispose() }
    }

    private fun hide() {
        val v = overlay ?: return
        try { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) } catch (e: Exception) {}
        ui?.dispose(); overlay = null; ui = null
        resumeMedia()
    }

    /** Taking audio focus makes Instagram/YouTube/TikTok pause the video under the break. */
    private fun pauseMedia() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
            .build()
        try { am.requestAudioFocus(req); focus = req } catch (e: Exception) {}
    }

    private fun resumeMedia() {
        val req = focus ?: return
        try { (getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(req) } catch (e: Exception) {}
        focus = null
    }
}
