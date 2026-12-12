package com.mrt.doomscrollstudy

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * FTCE Study: runs the same Study Time web app that is published online (web/index.html),
 * bundled offline. The page can hand its question deck straight to Doomscroll mode.
 */
class StudyTimeActivity : Activity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Ui.BG
        val store = Store(this)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true      // Study Time keeps progress in localStorage
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            setBackgroundColor(Ui.BG)
            addJavascriptInterface(Bridge(store), "DSNative")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(web)
    }

    inner class Bridge(private val store: Store) {
        /** Called by Study Time's "Export deck" button. Returns the number of questions saved. */
        @JavascriptInterface
        fun importDeck(json: String): Int {
            val qs = store.parseDeck(json)
            store.saveDeck(qs)
            return qs.size
        }

        @JavascriptInterface
        fun doomscrollOn(): Boolean = store.blockerOn

        @JavascriptInterface
        fun openDoomscroll() { runOnUiThread { finish() } }   // back to the Doomscroll settings screen
    }

    @Deprecated("Back navigates inside Study Time first")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
