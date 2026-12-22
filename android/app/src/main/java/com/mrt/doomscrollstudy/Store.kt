package com.mrt.doomscrollstudy

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random

data class Assignment(
    val id: String,
    val title: String,
    val subject: String,
    val source: String,        // "School" or "Parent"
    val grade: String,
    val active: Boolean,
    val questions: List<Q>
)

data class Q(
    val id: String,
    val q: String,
    val choices: List<String>,
    val answer: Int,
    val explanation: String,
    val subtest: String
)

/**
 * Settings, the owed-question ("debt") rules and the question deck.
 * Same rules as the Chrome extension:
 *  - every minMin..maxMin minutes in a blocked app, perMin..perMax questions are owed
 *  - while anything is owed the blocked apps are covered
 *  - passive mode allows ONE delay (snoozeMin) per debt cycle; strict allows none
 */
class Store(ctx: Context) {
    private val app = ctx.applicationContext
    private val p = app.getSharedPreferences("dss", Context.MODE_PRIVATE)

    companion object {
        /** site key -> (label, package names) */
        val SITES: LinkedHashMap<String, Pair<String, List<String>>> = linkedMapOf(
            "instagram" to ("Instagram" to listOf("com.instagram.android")),
            "x" to ("X (Twitter)" to listOf("com.twitter.android")),
            "shorts" to ("YouTube Shorts" to listOf("com.google.android.youtube")),
            "tiktok" to ("TikTok" to listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill")),
            "facebook" to ("Facebook" to listOf("com.facebook.katana")),
            "reddit" to ("Reddit" to listOf("com.reddit.frontpage"))
        )
        val DEFAULT_SITES = setOf("instagram", "x", "shorts", "tiktok")
        fun siteFor(pkg: String?): String? =
            if (pkg == null) null else SITES.entries.firstOrNull { pkg in it.value.second }?.key

        fun sha(s: String): String =
            MessageDigest.getInstance("SHA-256").digest(("dss:" + s).toByteArray())
                .joinToString("") { "%02x".format(it) }
    }

    // ---------- settings ----------
    var mode: String
        get() = p.getString("mode", if (BuildConfig.FAMILY) "credits" else "passive") ?: "passive"
        set(v) = p.edit().putString("mode", v).apply()
    var minMin: Int
        get() = p.getInt("minMin", 5)
        set(v) = p.edit().putInt("minMin", v).apply()
    var maxMin: Int
        get() = p.getInt("maxMin", 10)
        set(v) = p.edit().putInt("maxMin", v).apply()
    var perMin: Int
        get() = p.getInt("perMin", 1)
        set(v) = p.edit().putInt("perMin", v).apply()
    var perMax: Int
        get() = p.getInt("perMax", 3)
        set(v) = p.edit().putInt("perMax", v).apply()
    var snoozeMin: Int
        get() = p.getInt("snoozeMin", 30)
        set(v) = p.edit().putInt("snoozeMin", v).apply()
    var maxDebt: Int
        get() = p.getInt("maxDebt", 15)
        set(v) = p.edit().putInt("maxDebt", v).apply()
    var sites: Set<String>
        get() = p.getStringSet("sites", DEFAULT_SITES)?.toSet() ?: DEFAULT_SITES
        set(v) = p.edit().putStringSet("sites", v).apply()
    var ytShortsOnly: Boolean
        get() = p.getBoolean("ytShortsOnly", true)
        set(v) = p.edit().putBoolean("ytShortsOnly", v).apply()
    // credits mode (parent-set screen time)
    var perCorrectMin: Int
        get() = p.getInt("perCorrectMin", 3)
        set(v) = p.edit().putInt("perCorrectMin", v).apply()
    var dailyFreeMin: Int
        get() = p.getInt("dailyFreeMin", 0)
        set(v) = p.edit().putInt("dailyFreeMin", v).apply()
    var maxEarnMin: Int
        get() = p.getInt("maxEarnMin", 60)
        set(v) = p.edit().putInt("maxEarnMin", v).apply()
    /** FTCE Study: "Doomscroll mode" is an option (off until turned on). StudyLock: always on. */
    var blockerOn: Boolean
        get() = BuildConfig.FAMILY || p.getBoolean("blockerOn", false)
        set(v) = p.edit().putBoolean("blockerOn", v).apply()

    // AI question writer (parent-set)
    var aiProvider: String
        get() = p.getString("aiProvider", "gemini") ?: "gemini"
        set(v) = p.edit().putString("aiProvider", v).apply()
    var aiKey: String
        get() = p.getString("aiKey", "") ?: ""
        set(v) = p.edit().putString("aiKey", v).apply()

    /** A random id for this install, used only to count the free beta AI's daily amount per device. */
    val deviceId: String
        get() = p.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("deviceId", it).apply() }
    var aiModel: String
        get() = p.getString("aiModel", "") ?: ""
        set(v) = p.edit().putString("aiModel", v).apply()
    var grade: String
        get() = p.getString("grade", if (BuildConfig.FAMILY) "5" else if (BuildConfig.FLAVOR == "rbt") "RBT" else "FTCE") ?: ""
        set(v) = p.edit().putString("grade", v).apply()

    var pinHash: String
        get() = p.getString("pin", "") ?: ""
        set(v) = p.edit().putString("pin", v).apply()

    // ---------- state ----------
    var active: Int
        get() = p.getInt("active", 0)
        set(v) = p.edit().putInt("active", v).apply()
    var next: Int
        get() = p.getInt("next", 0)
        set(v) = p.edit().putInt("next", v).apply()
    var debt: Int
        get() = p.getInt("debt", 0)
        set(v) = p.edit().putInt("debt", v).apply()
    var snoozeUntil: Long
        get() = p.getLong("snoozeUntil", 0L)
        set(v) = p.edit().putLong("snoozeUntil", v).apply()
    var snoozeUsed: Boolean
        get() = p.getBoolean("snoozeUsed", false)
        set(v) = p.edit().putBoolean("snoozeUsed", v).apply()
    var points: Int
        get() = p.getInt("points", 0)
        set(v) = p.edit().putInt("points", v).apply()
    var answered: Int
        get() = p.getInt("answered", 0)
        set(v) = p.edit().putInt("answered", v).apply()
    var correct: Int
        get() = p.getInt("correct", 0)
        set(v) = p.edit().putInt("correct", v).apply()
    var bankSec: Int
        get() = p.getInt("bankSec", 0)
        set(v) = p.edit().putInt("bankSec", v).apply()
    var earnedTodaySec: Int
        get() = p.getInt("earnedTodaySec", 0)
        set(v) = p.edit().putInt("earnedTodaySec", v).apply()
    private var dayKey: String
        get() = p.getString("dayKey", "") ?: ""
        set(v) = p.edit().putString("dayKey", v).apply()
    private var missed: Set<String>
        get() = p.getStringSet("missed", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("missed", v).apply()

    private fun now() = System.currentTimeMillis()
    private fun rnd(a: Int, b: Int) = if (b <= a) a else Random.nextInt(a, b + 1)

    val credits get() = mode == "credits"

    /** Credits mode: feeds are locked whenever banked screen time is used up. */
    fun blocked(): Boolean = if (credits) { newDay(); bankSec <= 0 } else debt > 0 && now() >= snoozeUntil

    /** First check of a new day: reset today's earnings and add the parent's free minutes. */
    fun newDay() {
        val k = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        if (dayKey != k) { dayKey = k; earnedTodaySec = 0; bankSec += dailyFreeMin * 60 }
    }

    /** Screen time earned for one correct answer, within the parent's daily cap. Returns minutes added. */
    fun earn(): Int {
        newDay()
        val add = maxOf(0, minOf(perCorrectMin * 60, maxEarnMin * 60 - earnedTodaySec))
        bankSec += add; earnedTodaySec += add
        return add / 60
    }

    fun spend(sec: Int) { bankSec = maxOf(0, bankSec - sec) }
    fun bankMin() = (bankSec + 59) / 60
    fun snoozing() = now() < snoozeUntil
    fun canSnooze() = mode == "passive" && !snoozeUsed && debt > 0 && now() >= snoozeUntil
    fun nextInSec(): Int { ensureNext(); return maxOf(0, next - active) }
    private fun ensureNext() { if (next <= 0) next = rnd(minMin, maxMin) * 60 }

    /** Called every few seconds while a blocked app is on screen and nothing is owed (or during a delay). */
    fun addActive(sec: Int) {
        ensureNext()
        active += sec
        if (active >= next) {
            debt = minOf(maxDebt, debt + rnd(perMin, perMax))
            active = 0
            next = rnd(minMin, maxMin) * 60
        }
    }

    fun answer(ok: Boolean) {
        val had = debt
        answered += 1
        if (ok) { correct += 1; points += 2 }
        debt = maxOf(0, debt - 1)
        if (had > 0 && debt == 0) { snoozeUsed = false; snoozeUntil = 0L; points += 5 }
    }

    fun snooze() {
        if (canSnooze()) { snoozeUsed = true; snoozeUntil = now() + snoozeMin * 60_000L }
    }

    fun checkNow() {
        debt = minOf(maxDebt, debt + rnd(perMin, perMax)); active = 0; next = rnd(minMin, maxMin) * 60
    }

    fun clear() { debt = 0; snoozeUsed = false; snoozeUntil = 0L }
    fun grant(min: Int) { bankSec += min * 60 }

    // ---------- deck ----------
    private val deckFile = File(app.filesDir, "deck.json")
    private var cache: List<Q>? = null
    private val recent = ArrayDeque<String>()

    fun deck(): List<Q> {
        cache?.let { return it }
        val text = if (deckFile.exists()) deckFile.readText()
                   else app.assets.open("deck.json").bufferedReader().use { it.readText() }
        val d = try { parseDeck(text) } catch (e: Exception) { emptyList() }
        cache = d
        return d
    }

    fun saveDeck(qs: List<Q>) {
        val arr = JSONArray()
        qs.forEach { q ->
            arr.put(JSONObject().put("id", q.id).put("q", q.q).put("choices", JSONArray(q.choices))
                .put("answer", q.answer).put("explanation", q.explanation).put("subtest", q.subtest))
        }
        deckFile.writeText(JSONObject().put("format", "doomscroll-deck-v1").put("questions", arr).toString())
        cache = qs
        missed = emptySet()
    }

    fun resetDeck() { deckFile.delete(); cache = null; missed = emptySet() }

    /** Accepts {"questions":[...]}, a bare JSON array, or CSV: question,A,B,C,D,answer,explanation,subtest */
    fun parseDeck(text: String): List<Q> {
        val t = text.trim()
        val out = if (t.startsWith("{") || t.startsWith("[")) {
            val arr = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).getJSONArray("questions")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val ch = o.optJSONArray("choices") ?: return@mapNotNull null
                Q(
                    id = o.optString("id", "imp$i"),
                    q = o.optString("q", o.optString("question", "")),
                    choices = (0 until ch.length()).map { ch.getString(it) },
                    answer = o.optInt("answer", o.optInt("ans", 0)),
                    explanation = o.optString("explanation", o.optString("exp", "")),
                    subtest = o.optString("subtest", o.optString("sub", ""))
                )
            }
        } else parseCsv(t)
        val good = out.filter { it.q.isNotBlank() && it.choices.size >= 2 && it.answer in it.choices.indices }
        if (good.isEmpty()) throw IllegalArgumentException("No usable questions found")
        return good
    }

    private fun parseCsv(t: String): List<Q> {
        val rows = mutableListOf<MutableList<String>>()
        var row = mutableListOf<String>(); val f = StringBuilder(); var q = false; var i = 0
        while (i < t.length) {
            val c = t[i]
            if (q) {
                if (c == '"') { if (i + 1 < t.length && t[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row.add(f.toString()); f.clear() }
                '\n' -> { row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf() }
                '\r' -> {}
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        if (rows.isEmpty()) return emptyList()
        val h = rows.removeAt(0).map { it.trim().lowercase() }
        fun ix(k: String) = h.indexOf(k)
        fun cell(r: List<String>, k: String) = ix(k).let { if (it >= 0 && it < r.size) r[it].trim() else "" }
        if (ix("question") < 0) throw IllegalArgumentException("CSV needs a question column")
        return rows.mapIndexedNotNull { n, r ->
            val qq = cell(r, "question"); if (qq.isEmpty()) return@mapIndexedNotNull null
            val letter = cell(r, "answer").uppercase().firstOrNull() ?: 'A'
            Q("csv$n-${qq.length}", qq, listOf("a", "b", "c", "d").map { cell(r, it) }.filter { it.isNotEmpty() },
                maxOf(0, "ABCD".indexOf(letter)), cell(r, "explanation"), cell(r, "subtest"))
        }
    }

    // ---------- assignments (AI-generated practice) ----------
    private val asgFile = File(app.filesDir, "assignments.json")
    private var asgCache: List<Assignment>? = null

    fun assignments(): List<Assignment> {
        asgCache?.let { return it }
        val list = try {
            if (!asgFile.exists()) emptyList() else {
                val arr = JSONArray(asgFile.readText())
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    Assignment(o.getString("id"), o.optString("title"), o.optString("subject"), o.optString("source", "Parent"),
                        o.optString("grade"), o.optBoolean("active", true), parseDeck(o.getJSONArray("questions").toString()))
                }
            }
        } catch (e: Exception) { emptyList() }
        asgCache = list
        return list
    }

    private fun qJson(q: Q) = JSONObject().put("id", q.id).put("q", q.q).put("choices", JSONArray(q.choices))
        .put("answer", q.answer).put("explanation", q.explanation).put("subtest", q.subtest)

    fun saveAssignments(list: List<Assignment>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(JSONObject().put("id", a.id).put("title", a.title).put("subject", a.subject).put("source", a.source)
                .put("grade", a.grade).put("active", a.active).put("questions", JSONArray().apply { a.questions.forEach { put(qJson(it)) } }))
        }
        asgFile.writeText(arr.toString())
        asgCache = list
    }

    fun addAssignment(a: Assignment) = saveAssignments(assignments() + a)
    fun removeAssignment(id: String) = saveAssignments(assignments().filter { it.id != id })
    fun toggleAssignment(id: String) = saveAssignments(assignments().map { if (it.id == id) it.copy(active = !it.active) else it })

    /** Practice comes from active assignments when there are any, otherwise from the imported/starter deck. */
    fun practicePool(): List<Q> = assignments().filter { it.active }.flatMap { it.questions }.ifEmpty { deck() }

    fun pick(): Q? {
        val d = practicePool(); if (d.isEmpty()) return null
        val miss = missed
        var pool = d
        val missedQs = d.filter { it.id in miss }
        if (missedQs.isNotEmpty() && Random.nextDouble() < 0.4) pool = missedQs
        val fresh = pool.filter { it.id !in recent }.ifEmpty { pool }
        val q = fresh.random()
        recent.addLast(q.id); if (recent.size > 20) recent.removeFirst()
        return q
    }

    fun markMissed(id: String, wrong: Boolean) {
        val s = missed.toMutableSet(); if (wrong) s.add(id) else s.remove(id); missed = s
    }
}
