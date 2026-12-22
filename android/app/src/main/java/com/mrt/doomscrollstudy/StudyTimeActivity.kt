package com.mrt.doomscrollstudy

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * FTCE Study's main screen: the same Study Time web app that is published online (web/index.html),
 * bundled offline. The bridge lets the page download official FTCE pages, ask AI with the saved key,
 * read aloud, and hand its questions to Doomscroll mode.
 */
class StudyTimeActivity : Activity() {
    private lateinit var web: WebView
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    /** The page's pending "Add files" request (Library), answered when the picker closes. */
    private var pickCallback: ValueCallback<Array<Uri>>? = null
    private val PICK_FILES = 4211

    companion object {
        // Only official FTCE / Florida DOE pages can be downloaded through the bridge.
        val ALLOWED_HOSTS = setOf("fl.nesinc.com", "www.fl.nesinc.com", "www.fldoe.org", "fldoe.org")
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Report.installCrashHandler(this)
        window.statusBarColor = Ui.BG
        window.navigationBarColor = Ui.BG
        val store = Store(this)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true      // progress lives in localStorage / IndexedDB
            settings.databaseEnabled = true
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            // Without this, the page's file buttons (Library > Add files, loading saved pages) do nothing on Android.
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    pickCallback?.onReceiveValue(null)
                    pickCallback = cb
                    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"   // the page checks the file type itself (PDF, Word, text, web pages, CSV)
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                    }
                    return try { startActivityForResult(i, PICK_FILES); true } catch (_: Exception) {
                        pickCallback = null; cb.onReceiveValue(null); false
                    }
                }
            }
            setBackgroundColor(Ui.BG)
            addJavascriptInterface(Bridge(store), "DSNative")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(web)
        tts = TextToSpeech(this) { ttsReady = it == TextToSpeech.SUCCESS }
    }

    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }

    @Deprecated("Activity result for the file picker")
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req != PICK_FILES) return
        val cb = pickCallback ?: return
        pickCallback = null
        if (res != RESULT_OK || data == null) { cb.onReceiveValue(null); return }
        val uris = ArrayList<Uri>()
        data.clipData?.let { clip -> for (k in 0 until clip.itemCount) uris.add(clip.getItemAt(k).uri) }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        cb.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
    }

    private fun reply(fn: String, id: String, ok: Boolean, text: String) = runOnUiThread {
        web.evaluateJavascript("window.$fn(${JSONObject.quote(id)},$ok,${JSONObject.quote(text)})", null)
    }

    inner class Bridge(private val store: Store) {
        /** Saves the page's questions as the Doomscroll deck. Returns the number saved. */
        @JavascriptInterface
        fun importDeck(json: String): Int {
            val qs = store.parseDeck(json)
            store.saveDeck(qs)
            return qs.size
        }

        @JavascriptInterface
        fun doomscrollOn(): Boolean = store.blockerOn

        /** Course handouts saved by the course browser, waiting to be added to the Library. */
        private fun inbox() = java.io.File(filesDir, "course-inbox")
        private fun inboxFile(name: String): java.io.File? {
            if (name.contains('/') || name.contains("..")) return null
            return java.io.File(inbox(), name).takeIf { it.isFile }
        }
        @JavascriptInterface
        fun inboxList(): String = org.json.JSONArray(inbox().listFiles()?.filter { it.isFile }?.map { it.name }?.sorted() ?: emptyList<String>()).toString()
        @JavascriptInterface
        fun inboxRead(name: String): String = inboxFile(name)?.let { android.util.Base64.encodeToString(it.readBytes(), android.util.Base64.NO_WRAP) } ?: ""
        @JavascriptInterface
        fun inboxDone(name: String) { inboxFile(name)?.delete() }

        /** Which app this is: "ftce", "family" or "rbt" (the RBT Study test app). */
        @JavascriptInterface
        fun flavor(): String = BuildConfig.FLAVOR

        /** Opens the APF 40-hour course in the course browser (CourseActivity). Only APF course pages. */
        @JavascriptInterface
        fun openCourse(url: String) {
            runOnUiThread {
                startActivity(Intent(this@StudyTimeActivity, CourseActivity::class.java)
                    .putExtra(CourseActivity.EXTRA_URL, if (CourseActivity.isCourseUrl(url)) url else CourseActivity.DEFAULT_URL))
            }
        }

        @JavascriptInterface
        fun openDoomscroll() { runOnUiThread { startActivity(Intent(this@StudyTimeActivity, MainActivity::class.java)) } }

        /** Downloads an official FTCE page; answers through window.dsNativeFetched(id, ok, text). */
        @JavascriptInterface
        fun fetchStart(id: String, url: String) {
            Thread {
                try {
                    val u = URL(url)
                    require(u.protocol == "https" && u.host.lowercase() in ALLOWED_HOSTS) { "Only official FTCE pages can be downloaded" }
                    val c = u.openConnection() as HttpURLConnection
                    c.connectTimeout = 20000; c.readTimeout = 40000
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) FTCEStudy/2.0")
                    val code = c.responseCode
                    if (code !in 200..299) throw RuntimeException("HTTP $code")
                    val text = c.inputStream.bufferedReader().use { it.readText() }
                    reply("dsNativeFetched", id, true, text)
                } catch (e: Exception) { reply("dsNativeFetched", id, false, e.message ?: "Download failed") }
            }.start()
        }

        /** Asks the AI provider saved in settings; answers through window.dsNativeAi(id, ok, text). */
        @JavascriptInterface
        fun aiStart(id: String, prompt: String) {
            Thread {
                try { reply("dsNativeAi", id, true, Ai.complete(store, prompt)) }
                catch (e: Exception) { reply("dsNativeAi", id, false, e.message ?: "AI request failed") }
            }.start()
        }

        @JavascriptInterface
        fun speak(text: String, rate: Double) {
            runOnUiThread {
                if (!ttsReady) return@runOnUiThread
                tts?.setSpeechRate(rate.toFloat())
                tts?.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, "ftce")
            }
        }

        @JavascriptInterface
        fun stopSpeak() { runOnUiThread { tts?.stop() } }

        // ---- beta problem reports (see Report.kt) ----
        @JavascriptInterface
        fun diag(): String = Report.diag(this@StudyTimeActivity, store).toString()

        @JavascriptInterface
        fun lastCrash(): String = Report.lastCrash(this@StudyTimeActivity)

        @JavascriptInterface
        fun clearCrash() = Report.clearCrash(this@StudyTimeActivity)

        /** Opens a GitHub page (the filled-in issue form or a filed report) in the browser. */
        @JavascriptInterface
        fun openUrl(url: String) { runOnUiThread { Report.open(this@StudyTimeActivity, url) } }

        /** Files a report through the relay; answers through window.dsNativeFetched(id, ok, json). */
        @JavascriptInterface
        fun reportStart(id: String, json: String) {
            Thread {
                try { reply("dsNativeFetched", id, true, Report.send(JSONObject(json)).toString()) }
                catch (e: Exception) { reply("dsNativeFetched", id, false, e.message ?: "Could not send the report") }
            }.start()
        }
    }

    @Deprecated("Back navigates inside Study Time first")
    override fun onBackPressed() { if (web.canGoBack()) web.goBack() else super.onBackPressed() }
}
