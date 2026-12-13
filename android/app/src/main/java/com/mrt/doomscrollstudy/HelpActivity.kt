package com.mrt.doomscrollstudy

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * How to use the app: help.html, built from docs/wiki (the same pages as the GitHub wiki), bundled so it works offline.
 * Pass "page" (a wiki page name such as StudyLock-for-Parents) to open a page.
 */
class HelpActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Report.installCrashHandler(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        val page = (intent.getStringExtra("page") ?: "Home").filter { it.isLetterOrDigit() || it == '-' }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            setBackgroundColor(Ui.BG)
            webViewClient = object : WebViewClient() {
                // Links to websites open in the browser; help links stay here.
                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    val u = req.url
                    if (u.scheme == "http" || u.scheme == "https") {
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.toString()))) } catch (_: Exception) {}
                        return true
                    }
                    return false
                }
            }
            loadUrl("file:///android_asset/help.html#$page")
        }
        setContentView(web)
    }

    @Deprecated("Back goes to the previous help page first")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
