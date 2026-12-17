package com.mrt.doomscrollstudy

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Beta problem reports that become GitHub issues.
 * With the report relay set up (report-config.json in the FTCE Study repo), the report is filed for the user,
 * no GitHub account needed. Otherwise the app opens GitHub's issue form, filled in.
 * Reports are public, so they never include names, AI keys, assignments or progress.
 * A follow-up email goes only to the relay, which passes it privately to the developer.
 */
object Report {
    const val CONFIG_URL = "https://raw.githubusercontent.com/PurpleNinjaRadish/Ftcestudy/main/report-config.json"
    val REPO get() = if (BuildConfig.FAMILY) "PurpleNinjaRadish/Doomscroll" else "PurpleNinjaRadish/Ftcestudy"
    val APP get() = if (BuildConfig.FAMILY) "studylock" else if (BuildConfig.FLAVOR == "rbt") "rbt" else "ftce"
    val APP_NAME get() = if (BuildConfig.FAMILY) "StudyLock" else if (BuildConfig.FLAVOR == "rbt") "RBT Study" else "FTCE Study"
    val KINDS = listOf(
        "bug" to "Something isn't working",
        "question" to "A question or answer is wrong",
        "crash" to "The app froze or closed",
        "idea" to "Idea or request"
    )
    private val SHORT = mapOf("bug" to "Bug", "question" to "Wrong answer", "content" to "Material", "crash" to "Crash", "idea" to "Idea")
    val EMAIL = Regex("[\\w.+-]+@[\\w-]+\\.[\\w.]+")

    // ---------- crashes: saved on the way down, offered as a report on the next launch ----------
    @Volatile private var installed = false

    fun installCrashHandler(ctx: Context) {
        if (installed) return
        installed = true
        val app = ctx.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                app.getSharedPreferences("report", Context.MODE_PRIVATE).edit()
                    .putString("crash", "$stamp · thread ${t.name} · $APP_NAME ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD})\n" + sw.toString().take(6000))
                    .commit()
            } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
    }

    fun lastCrash(ctx: Context): String = prefs(ctx).getString("crash", "") ?: ""
    fun clearCrash(ctx: Context) { prefs(ctx).edit().remove("crash").apply() }
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("report", Context.MODE_PRIVATE)

    // ---------- reports this phone has sent ----------
    fun remember(ctx: Context, number: Int, url: String, title: String) {
        val a = history(ctx)
        val next = JSONArray().put(JSONObject().put("n", number).put("url", url).put("title", title))
        for (i in 0 until minOf(a.length(), 19)) next.put(a.getJSONObject(i))
        prefs(ctx).edit().putString("sent", next.toString()).apply()
    }
    fun history(ctx: Context): JSONArray = try { JSONArray(prefs(ctx).getString("sent", "[]")) } catch (_: Exception) { JSONArray() }

    // ---------- details added to a report (nothing personal) ----------
    fun diag(ctx: Context, store: Store): JSONObject {
        val svc = (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(':').any { it.startsWith("${ctx.packageName}/") }
        val o = JSONObject()
            .put("app", APP_NAME).put("version", BuildConfig.VERSION_NAME).put("build", BuildConfig.BUILD)
            .put("Android", "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            .put("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
        if (!BuildConfig.FAMILY) o.put("Doomscroll mode", if (store.blockerOn) "on" else "off")
        return o.put("Mode", if (store.credits) "screen-time credits" else store.mode)
            .put("Blocker service", if (svc) "on" else "off")
            .put("Question deck", "${store.deck().size} questions")
            .put("Assignments", store.assignments().size.toString())
            .put("AI key", if (store.aiKey.isNotEmpty()) "set (${store.aiProvider})" else "not set")
            .put("PIN", if (store.pinHash.isNotEmpty()) "set" else "not set")
    }

    fun title(kind: String, what: String): String {
        val s = what.replace(Regex("\\s+"), " ").trim()
        return "[Beta] ${SHORT[kind] ?: "Bug"}: ${if (s.length > 72) s.take(72) + "…" else s}"
    }

    fun details(ctx: Context, store: Store, kind: String, include: Boolean, crash: String): String {
        val sb = StringBuilder()
        sb.append("**Type:** ${KINDS.firstOrNull { it.first == kind }?.second ?: kind}\n")
        sb.append("**From:** $APP_NAME · Android app · ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n")
        if (include) {
            if (crash.isNotEmpty()) sb.append("\n### Crash log\n```\n${crash.take(2500)}\n```\n")
            sb.append("\n### App and device\n")
            val d = diag(ctx, store)
            sb.append("- **App:** ${d.optString("app")} ${d.optString("version")} (${d.optString("build")})\n")
            d.keys().forEach { k -> if (k !in setOf("app", "version", "build")) sb.append("- **$k:** ${d.optString(k)}\n") }
        }
        return sb.toString()
    }

    fun body(what: String, expected: String, details: String) =
        "### What happened\n$what\n" + (if (expected.isNotBlank()) "\n### What they expected\n$expected\n" else "") + "\n" + details

    /** GitHub's issue form for this app, filled in (needs a GitHub account). */
    fun githubUrl(title: String, what: String, expected: String, details: String): String {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
        var det = details
        fun mk() = "https://github.com/$REPO/issues/new?template=beta-report.yml&title=${enc(title)}&what=${enc(what)}" +
            (if (expected.isNotBlank()) "&expected=${enc(expected)}" else "") + "&details=${enc(det)}"
        var u = mk()
        while (u.length > 7000 && det.length > 200) { det = det.take((det.length * 0.8).toInt()) + "\n…(shortened)"; u = mk() }
        return u
    }

    fun open(ctx: Context, url: String) {
        if (!url.startsWith("https://github.com/")) return
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
    }

    /**
     * Files a report through the relay. Call on a background thread.
     * Returns {ok, number, url}, {ok:false, noRelay:true} when the relay isn't set up, or {ok:false, error}.
     */
    fun send(payload: JSONObject, readTimeoutMs: Int = 40000): JSONObject {
        val cfg = try { JSONObject(get("$CONFIG_URL?t=${System.currentTimeMillis()}")) }
            catch (e: Exception) { return JSONObject().put("ok", false).put("error", "Could not reach the FTCE Study beta service. Check your connection and try again.") }
        val relay = cfg.optString("relay").trim()
        if (relay.isEmpty()) return JSONObject().put("ok", false).put("noRelay", true)
        val u = URL(relay)
        if (u.protocol != "https" || u.host != "script.google.com") return JSONObject().put("ok", false).put("error", "The report address isn't a Google Apps Script web app.")
        payload.put("app", APP).put("platform", "android").put("hp", "")
        // Apps Script answers a POST with a redirect to the result, which is then fetched with GET.
        var c = u.openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = readTimeoutMs
        c.setRequestProperty("Content-Type", "text/plain;charset=utf-8")
        c.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
        var code = c.responseCode
        var hops = 0
        while (code in 300..399 && hops++ < 4) {
            val loc = c.getHeaderField("Location") ?: break
            val next = URL(c.url, loc)
            if (next.protocol != "https") break
            c = next.openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false; c.connectTimeout = 20000; c.readTimeout = readTimeoutMs
            code = c.responseCode
        }
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return try { JSONObject(text) } catch (e: Exception) { JSONObject().put("ok", false).put("error", "The FTCE Study beta service answered $code. Try again in a minute.") }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
        return c.inputStream.bufferedReader().use { it.readText() }
    }
}
