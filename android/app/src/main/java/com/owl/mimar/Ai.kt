// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/* ذكاء اصطناعي بجميع الطرق: مفتاح API سحابي، نموذج محلي (Ollama/LM Studio
   على الشبكة)، أي نقطة نهاية متوافقة مع OpenAI، Anthropic، Gemini، أو
   يدويًا نسخًا ولصقًا. المنطق النقي (بناء الطلب/تحليل الرد/الإجراءات)
   قابل لاختبارات الوحدة؛ الشبكة في aiChat فقط ولا تُستدعى إلا بأمر المستخدم. */

data class AiProvider(val id: String, val name: String, val kind: String,
                      val base: String, val model: String, val needsKey: Boolean)

val AI_PROVIDERS = listOf(
    AiProvider("openai", "OpenAI", "openai", "https://api.openai.com/v1", "gpt-4o-mini", true),
    AiProvider("anthropic", "Anthropic Claude", "anthropic", "https://api.anthropic.com/v1", "claude-sonnet-4-5", true),
    AiProvider("gemini", "Google Gemini", "gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", true),
    AiProvider("deepseek", "DeepSeek", "openai", "https://api.deepseek.com/v1", "deepseek-chat", true),
    AiProvider("groq", "Groq", "openai", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", true),
    AiProvider("openrouter", "OpenRouter", "openai", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini", true),
    AiProvider("mistral", "Mistral", "openai", "https://api.mistral.ai/v1", "mistral-small-latest", true),
    AiProvider("xai", "xAI Grok", "openai", "https://api.x.ai/v1", "grok-3-mini", true),
    AiProvider("ollama", "Ollama (محلي)", "ollama", "http://10.0.2.2:11434", "llama3.1", false),
    AiProvider("lmstudio", "LM Studio (محلي)", "openai", "http://10.0.2.2:1234/v1", "local-model", false),
    AiProvider("custom", "مخصص / Custom", "openai", "", "", false),
    AiProvider("manual", "يدوي: نسخ ولصق", "manual", "", "", false)
)
fun aiProvider(id: String): AiProvider = AI_PROVIDERS.firstOrNull { it.id == id } ?: AI_PROVIDERS[0]

data class AiConfig(val provider: String = "openai", val base: String = "",
                    val model: String = "", val key: String = "")

/* ---- بوابة النص الصريح (cleartext) ----
   البيان يسمح بـhttp لأن النماذج المحلية (Ollama/LM Studio) تعمل على
   الشبكة المحلية، وNetwork Security Config لا يستطيع التعبير عن
   نطاقات IP الخاصة. الإنفاذ هنا إذن: https لأي عنوان عام، وhttp
   للعناوين المحلية فقط، ولا يُرسل مفتاح API فوق http إلا إلى
   loopback (أو 10.0.2.2، مضيف المحاكي). */

private fun ipv4Parts(host: String): List<Int>? {
    val parts = host.split(".")
    if (parts.size != 4) return null
    val nums = parts.map { it.toIntOrNull() ?: return null }
    return if (nums.all { it in 0..255 }) nums else null
}

fun aiIsLoopbackHost(rawHost: String): Boolean {
    val host = rawHost.lowercase().trim('[', ']').trimEnd('.')
    if (host == "localhost" || host == "::1" || host == "10.0.2.2") return true
    val ip = ipv4Parts(host) ?: return false
    return ip[0] == 127 || ip == listOf(0, 0, 0, 0)
}

fun aiIsLocalHost(rawHost: String): Boolean {
    val host = rawHost.lowercase().trim('[', ']').trimEnd('.')
    if (aiIsLoopbackHost(host)) return true
    if (host.endsWith(".local")) return true
    // اسم مضيف محلي بلا نقطة (my-pc)؛ تُرفض الصيغ الرقمية/الست عشرية
    // المموّهة لعنوان عام (2130706433، 0x08080808) فليست أسماء.
    if (!host.contains('.') && !host.contains(':'))
        return host.any { it.isLetter() } && !host.startsWith("0x")
    if (host.contains(':')) // IPv6: fc00::/7 خاص، fe80::/10 رابط محلي
        return Regex("^f[cd][0-9a-f]{2}:").containsMatchIn(host) ||
            Regex("^fe[89ab][0-9a-f]:").containsMatchIn(host)
    val ip = ipv4Parts(host) ?: return false
    return ip[0] == 10 || (ip[0] == 172 && ip[1] in 16..31) ||
        (ip[0] == 192 && ip[1] == 168) || (ip[0] == 169 && ip[1] == 254)
}

/** Ollama لا يرسل المفتاح أصلًا، فمفتاح متبقٍّ في الحقل لا يحجب المحلي. */
fun aiKeyWillBeSent(cfg: AiConfig): Boolean =
    cfg.key.isNotBlank() && aiProvider(cfg.provider).kind != "ollama"

/** null إن كان العنوان مسموحًا، وإلا رمز خطأ يراه المستخدم. */
fun aiCheckBaseUrl(base: String, hasKey: Boolean): String? {
    val uri = runCatching { java.net.URI(base.trim()) }.getOrNull()
        ?: return "BAD_BASE_URL: $base"
    val host = uri.host ?: return "BAD_BASE_URL: $base"
    return when (uri.scheme?.lowercase()) {
        "https" -> null
        "http" -> when {
            !aiIsLocalHost(host) ->
                "CLEARTEXT_BLOCKED: http is allowed only for local addresses; use https for $host"
            hasKey && !aiIsLoopbackHost(host) ->
                "KEY_OVER_CLEARTEXT: refusing to send the API key over http to $host; use https"
            else -> null
        }
        else -> "BAD_BASE_URL: $base"
    }
}

data class AiRequest(val url: String, val headers: Map<String, String>, val body: String)

fun aiSystemPrompt(): String = listOf(
    "You are the assistant inside Mi'mar, a DWG/DXF CAD viewer/editor. Answer in the user's language.",
    "When asked to draw or modify geometry, reply with ONE JSON object only:",
    "{\"reply\":\"<short explanation>\",\"actions\":[ ... ]}",
    "Actions (drawing units, absolute coordinates):",
    "{\"type\":\"line\",\"from\":[x,y],\"to\":[x,y],\"layer\":\"NAME\"}",
    "{\"type\":\"polyline\",\"points\":[[x,y],...],\"closed\":true,\"layer\":\"NAME\"}",
    "{\"type\":\"rect\",\"from\":[x,y],\"to\":[x,y],\"layer\":\"NAME\"}",
    "{\"type\":\"circle\",\"center\":[x,y],\"radius\":r,\"layer\":\"NAME\"}",
    "{\"type\":\"point\",\"at\":[x,y],\"layer\":\"NAME\"}",
    "{\"type\":\"text\",\"at\":[x,y],\"text\":\"...\",\"height\":h,\"layer\":\"NAME\"}",
    "For questions with no drawing change, reply in plain text.",
    "The user reviews and confirms actions before anything is applied."
).joinToString("\n")

/** بناء طلب المحادثة؛ messages أزواج (role, content). */
fun aiBuildRequest(cfg: AiConfig, messages: List<Pair<String, String>>): AiRequest {
    val p = aiProvider(cfg.provider)
    require(p.kind != "manual") { "MANUAL" }
    val base = (cfg.base.ifBlank { p.base }).trimEnd('/')
    val model = cfg.model.ifBlank { p.model }
    require(base.isNotBlank()) { "NO_BASE_URL" }
    require(model.isNotBlank()) { "NO_MODEL" }
    aiCheckBaseUrl(base, aiKeyWillBeSent(cfg))?.let { throw IllegalArgumentException(it) }
    val sys = messages.filter { it.first == "system" }.joinToString("\n\n") { it.second }
    val rest = messages.filter { it.first != "system" }
    return when (p.kind) {
        "anthropic" -> AiRequest("$base/messages",
            mapOf("content-type" to "application/json", "x-api-key" to cfg.key,
                "anthropic-version" to "2023-06-01"),
            JSONObject().put("model", model).put("max_tokens", 4096)
                .put("system", sys)
                .put("messages", JSONArray(rest.map {
                    JSONObject().put("role", it.first).put("content", it.second) }))
                .toString())
        "gemini" -> AiRequest("$base/models/${java.net.URLEncoder.encode(model, "UTF-8").replace("+", "%20")}:generateContent",
            mapOf("content-type" to "application/json", "x-goog-api-key" to cfg.key),
            JSONObject()
                .put("systemInstruction", JSONObject().put("parts",
                    JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", JSONArray(rest.map {
                    JSONObject().put("role", if (it.first == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", it.second))) }))
                .toString())
        "ollama" -> AiRequest("$base/api/chat",
            mapOf("content-type" to "application/json"),
            JSONObject().put("model", model).put("stream", false)
                .put("messages", JSONArray(messages.map {
                    JSONObject().put("role", it.first).put("content", it.second) }))
                .toString())
        else -> AiRequest("$base/chat/completions",
            buildMap { put("content-type", "application/json")
                if (cfg.key.isNotBlank()) put("authorization", "Bearer ${cfg.key}") },
            JSONObject().put("model", model).put("temperature", 0.2).put("max_tokens", 4096)
                .put("messages", JSONArray(messages.map {
                    JSONObject().put("role", it.first).put("content", it.second) }))
                .toString())
    }
}

fun aiParseResponse(cfg: AiConfig, json: String): String {
    val o = JSONObject(json)
    if (o.has("error")) {
        val e = o.opt("error")
        throw IllegalStateException("API_ERROR: " +
            (if (e is JSONObject) e.optString("message", e.toString()) else e?.toString() ?: "").take(300))
    }
    val text = when (aiProvider(cfg.provider).kind) {
        "anthropic" -> {
            val arr = o.optJSONArray("content") ?: JSONArray()
            (0 until arr.length()).map { arr.optJSONObject(it) }
                .filter { it?.optString("type") == "text" }
                .joinToString("") { it?.optString("text") ?: "" }
        }
        "gemini" -> o.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
            ?.let { arr -> (0 until arr.length()).joinToString("") {
                arr.optJSONObject(it)?.optString("text") ?: "" } } ?: ""
        "ollama" -> o.optJSONObject("message")?.optString("content") ?: ""
        else -> o.optJSONArray("choices")?.optJSONObject(0)
            ?.optJSONObject("message")?.optString("content") ?: ""
    }
    require(text.isNotBlank()) { "EMPTY_RESPONSE" }
    return text
}

/** إجراء رسم مقترح بعد التحقق (قائمة بيضاء فقط). */
data class AiAction(val type: String, val pts: List<Pt> = emptyList(),
                    val radius: Double = 0.0, val text: String = "",
                    val height: Double = 0.0, val closed: Boolean = false,
                    val layer: String = "AI")

private fun aiPt(a: JSONArray?): Pt? {
    if (a == null || a.length() < 2) return null
    val x = a.optDouble(0, Double.NaN); val y = a.optDouble(1, Double.NaN)
    return if (x.isFinite() && y.isFinite() && abs(x) <= 1e9 && abs(y) <= 1e9) Pt(x, y) else null
}

fun aiValidateAction(o: JSONObject): AiAction? {
    val layer = o.optString("layer", "AI").take(64).ifBlank { "AI" }
    return when (o.optString("type")) {
        "line", "rect" -> {
            val f = aiPt(o.optJSONArray("from")); val t = aiPt(o.optJSONArray("to"))
            if (f != null && t != null) AiAction(o.optString("type"), listOf(f, t), layer = layer) else null
        }
        "polyline" -> {
            val arr = o.optJSONArray("points") ?: return null
            if (arr.length() < 2 || arr.length() > 2000) return null
            val pts = (0 until arr.length()).map { aiPt(arr.optJSONArray(it)) }
            if (pts.any { it == null }) null
            else AiAction("polyline", pts.filterNotNull(), closed = o.optBoolean("closed"), layer = layer)
        }
        "circle" -> {
            val c = aiPt(o.optJSONArray("center")); val r = o.optDouble("radius", 0.0)
            if (c != null && r > 0 && r.isFinite()) AiAction("circle", listOf(c), radius = r, layer = layer) else null
        }
        "point" -> aiPt(o.optJSONArray("at"))?.let { AiAction("point", listOf(it), layer = layer) }
        "text" -> {
            val at = aiPt(o.optJSONArray("at")); val s = o.optString("text").take(500)
            if (at != null && s.isNotBlank())
                AiAction("text", listOf(at), text = s,
                    height = o.optDouble("height", 0.0).takeIf { it > 0 } ?: 0.0, layer = layer)
            else null
        }
        else -> null
    }
}

/** استخراج {reply, actions} من رد النموذج؛ النص الحر رد بلا إجراءات. */
fun aiParseActions(text: String): Pair<String, List<AiAction>> {
    val candidates = mutableListOf<String>()
    Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)?.let { candidates.add(it.groupValues[1]) }
    val b = text.indexOf('{'); val l = text.lastIndexOf('}')
    if (b >= 0 && l > b) candidates.add(text.substring(b, l + 1))
    for (c in candidates) {
        try {
            val o = JSONObject(c)
            val arr = o.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until minOf(arr.length(), 200))
                .mapNotNull { arr.optJSONObject(it)?.let(::aiValidateAction) }
            val reply = o.optString("reply").ifBlank { text.trim() }
            return reply to actions
        } catch (e: Exception) { /* جرّب المرشح التالي */ }
    }
    return text.trim() to emptyList()
}

/** تحويل الإجراءات إلى علامات قابلة للرسم/التراجع في المحرر. */
fun aiActionsToOverlays(actions: List<AiAction>): List<Overlay> = actions.mapNotNull { a ->
    when (a.type) {
        "line" -> Overlay("line", a.pts, layer = a.layer)
        "rect" -> Overlay("rect", a.pts, layer = a.layer)
        "polyline" -> Overlay("free", if (a.closed && a.pts.size > 2) a.pts + a.pts.first() else a.pts,
            layer = a.layer)
        "circle" -> Overlay("circle", listOf(a.pts[0], Pt(a.pts[0].x + a.radius, a.pts[0].y)),
            layer = a.layer)
        "point" -> Overlay("line", listOf(a.pts[0], a.pts[0]), layer = a.layer)
        "text" -> Overlay("text", a.pts, text = a.text, value = a.height, layer = a.layer)
        else -> null
    }
}

private const val AI_MAX_RESPONSE_BYTES = 8 * 1024 * 1024

fun aiReadBounded(stream: java.io.InputStream, maxBytes: Int = AI_MAX_RESPONSE_BYTES): String {
    val buf = ByteArray(8192)
    val out = java.io.ByteArrayOutputStream()
    var total = 0
    while (true) {
        val n = stream.read(buf)
        if (n < 0) break
        total += n
        if (total > maxBytes) throw IllegalStateException("RESPONSE_TOO_LARGE")
        out.write(buf, 0, n)
    }
    return out.toString("UTF-8")
}

/** الشبكة: تُستدعى من خيط خلفي فقط وبأمر المستخدم الصريح. */
fun aiChat(cfg: AiConfig, messages: List<Pair<String, String>>): String {
    val req = aiBuildRequest(cfg, messages)
    val conn = URL(req.url).openConnection() as HttpURLConnection
    try {
        conn.requestMethod = "POST"
        conn.instanceFollowRedirects = false // لا إعادة توجيه تتجاوز بوابة cleartext
        conn.connectTimeout = 30_000; conn.readTimeout = 120_000
        conn.doOutput = true
        req.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.outputStream.use { it.write(req.body.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { aiReadBounded(it) } ?: ""
        if (code !in 200..299) throw IllegalStateException("HTTP_$code: ${text.take(300)}")
        return aiParseResponse(cfg, text)
    } finally {
        conn.disconnect()
    }
}
