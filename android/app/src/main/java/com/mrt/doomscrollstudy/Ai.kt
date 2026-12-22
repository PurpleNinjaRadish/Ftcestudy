package com.mrt.doomscrollstudy

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Writes practice questions from an assignment (pasted text and/or a photo of the worksheet)
 * with the parent's own API key. Call [generate] off the main thread.
 */
object Ai {
    val PROVIDERS = linkedMapOf("gemini" to "Google Gemini", "claude" to "Anthropic Claude", "openai" to "OpenAI")
    // Defaults can be changed in settings if a provider renames its models.
    val DEFAULT_MODEL = mapOf("gemini" to "gemini-flash-latest", "claude" to "claude-haiku-5-5", "openai" to "gpt-5.4-mini")

    fun prompt(title: String, subject: String, grade: String, text: String, count: Int, hasImage: Boolean): String {
        val who = when {
            grade.equals("RBT", true) || (grade.isBlank() && BuildConfig.FLAVOR == "rbt") ->
                "an adult preparing for the BACB Registered Behavior Technician (RBT) exam"
            grade.equals("FTCE", true) || grade.isBlank() -> "an adult preparing for the Florida Teacher Certification Exam (FTCE)"
            else -> "a student in grade $grade"
        }
        return """
            You write practice questions for $who.
            Assignment: "$title" (subject: $subject).
            ${if (hasImage) "The attached image shows the assignment or worksheet." else ""}
            ${if (text.isNotBlank()) "Assignment material:\n$text" else ""}

            Write $count multiple-choice questions that practice exactly the skills and content in this assignment,
            at the right level for $who. Do not copy the assignment's own questions word for word; make new ones like them.
            Each question has exactly 4 choices and one correct answer, plus a one-sentence explanation a student understands.
            Return only JSON in this shape:
            {"questions":[{"q":"question text","choices":["A","B","C","D"],"answer":0,"explanation":"why"}]}
            "answer" is the index (0-3) of the correct choice.
        """.trimIndent()
    }

    /** Shrinks a photo to at most 1600 px and returns base64 JPEG. */
    fun photoBase64(bytes: ByteArray): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalArgumentException("That file isn't a readable picture")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    fun generate(provider: String, key: String, model: String, title: String, subject: String, grade: String,
                 text: String, imageB64: String?, count: Int): List<Q> {
        require(key.isNotBlank()) { "Add an AI key in settings first" }
        val m = model.ifBlank { DEFAULT_MODEL[provider] ?: "" }
        val p = prompt(title, subject, grade, text, count, imageB64 != null)
        val raw = when (provider) {
            "claude" -> claude(key, m, p, imageB64)
            "openai" -> openai(key, m, p, imageB64)
            else -> gemini(key, m, p, imageB64)
        }
        return parse(raw, title.ifBlank { subject })
    }

    private fun post(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 20000; c.readTimeout = 120000
        c.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            val msg = try { JSONObject(text).getJSONObject("error").optString("message") } catch (e: Exception) { text.take(200) }
            throw RuntimeException("AI error $code: $msg")
        }
        return JSONObject(text)
    }

    /** Plain prompt -> text, with the parent's saved provider and key. Used by the Study Time page. */
    fun complete(store: Store, prompt: String): String {
        val key = store.aiKey
        if (key.isBlank()) return freeBeta(store, prompt)
        val provider = store.aiProvider
        val m = store.aiModel.ifBlank { DEFAULT_MODEL[provider] ?: "" }
        return when (provider) {
            "claude" -> claude(key, m, prompt, null)
            "openai" -> openai(key, m, prompt, null, json = false)
            else -> gemini(key, m, prompt, null, json = false)
        }
    }

    /**
     * No key of their own: FTCE Study uses the free beta AI through the beta relay (tools/report-relay),
     * which asks Google Gemini with the developer's key, within daily limits.
     * StudyLock never does: it is used by children, and the Gemini API terms don't allow apps for people under 18.
     */
    private fun freeBeta(store: Store, prompt: String): String {
        require(!BuildConfig.FAMILY) { "Add an AI key under AI question writer in Doomscroll settings first" }
        val r = Report.send(JSONObject().put("action", "ai").put("prompt", prompt).put("device", store.deviceId), readTimeoutMs = 120000)
        if (r.optBoolean("ok")) return r.optString("text")
        if (r.optBoolean("noRelay") || r.optBoolean("noAi"))
            throw IllegalStateException("The free AI isn't switched on yet. You can add your own AI key under AI question writer in Doomscroll settings.")
        throw IllegalStateException(r.optString("error").ifBlank { "The free AI didn't answer. Try again in a minute." })
    }

    private fun gemini(key: String, model: String, p: String, img: String?, json: Boolean = true): String {
        val parts = JSONArray().put(JSONObject().put("text", p))
        if (img != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", img)))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", if (json) JSONObject().put("responseMimeType", "application/json") else JSONObject())
        val r = post("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", mapOf("x-goog-api-key" to key), body)
        return r.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    }

    private fun claude(key: String, model: String, p: String, img: String?): String {
        val content = JSONArray()
        if (img != null) content.put(JSONObject().put("type", "image")
            .put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", img)))
        content.put(JSONObject().put("type", "text").put("text", p))
        val body = JSONObject().put("model", model).put("max_tokens", 4096)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        val r = post("https://api.anthropic.com/v1/messages", mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), body)
        return r.getJSONArray("content").getJSONObject(0).getString("text")
    }

    private fun openai(key: String, model: String, p: String, img: String?, json: Boolean = true): String {
        val content = JSONArray().put(JSONObject().put("type", "text").put("text", p))
        if (img != null) content.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$img")))
        val body = JSONObject().put("model", model)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        if (json) body.put("response_format", JSONObject().put("type", "json_object"))
        val r = post("https://api.openai.com/v1/chat/completions", mapOf("Authorization" to "Bearer $key"), body)
        return r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }

    /** Pulls the JSON out of the reply (models sometimes wrap it in ``` fences) and checks every question. */
    fun parse(raw: String, topic: String): List<Q> {
        val start = raw.indexOfFirst { it == '{' || it == '[' }
        val end = raw.indexOfLast { it == '}' || it == ']' }
        if (start < 0 || end <= start) throw RuntimeException("The AI reply had no questions")
        val json = raw.substring(start, end + 1)
        val arr = if (json.startsWith("[")) JSONArray(json) else JSONObject(json).getJSONArray("questions")
        val stamp = System.currentTimeMillis().toString(36)
        val qs = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val ch = o.optJSONArray("choices") ?: return@mapNotNull null
            val choices = (0 until ch.length()).map { ch.getString(it) }
            val ans = o.optInt("answer", -1)
            if (o.optString("q").isBlank() || choices.size < 2 || ans !in choices.indices) null
            else Q("ai$stamp-$i", o.getString("q"), choices, ans, o.optString("explanation"), topic)
        }
        if (qs.isEmpty()) throw RuntimeException("The AI reply had no usable questions")
        return qs
    }
}
