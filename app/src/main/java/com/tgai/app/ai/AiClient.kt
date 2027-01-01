package com.tgai.app.ai

import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiDefaults
import com.tgai.app.data.AiProvider
import com.tgai.app.telegram.ChatTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class AiUsage(
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val costUsd: Double = 0.0,
)

data class AiResult(
    val text: String,
    val usage: AiUsage = AiUsage(),
)

class AiException(message: String) : Exception(message)

/**
 * Chat client for three provider families:
 *  - OpenRouter (chat/completions + reasoning + usage + model catalog),
 *  - any OpenAI-compatible server (OpenAI, DeepSeek, Groq, Together, Mistral, Ollama/LM Studio…),
 *  - Google Gemini (generateContent + systemInstruction + inline images).
 */
object AiClient {

    private const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024

    // ------------------------------------------------------------- endpoints

    fun endpoint(config: AiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/').ifBlank { AiDefaults.baseUrl(config.provider) }
        return when (config.provider) {
            AiProvider.GEMINI -> {
                val model = config.model.trim().removePrefix("models/").ifBlank { AiDefaults.model(AiProvider.GEMINI) }
                var url = if (base.contains(":generateContent")) base else "$base/models/$model:generateContent"
                val key = URLEncoder.encode(config.apiKey.trim(), "UTF-8")
                url += if (url.contains("?")) "&key=$key" else "?key=$key"
                url
            }
            else -> if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        }
    }

    fun modelsEndpoint(config: AiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/').ifBlank { AiDefaults.baseUrl(config.provider) }
        return when (config.provider) {
            AiProvider.GEMINI -> {
                val key = URLEncoder.encode(config.apiKey.trim(), "UTF-8")
                "$base/models?key=$key"
            }
            else -> "$base/models"
        }
    }

    // ------------------------------------------------------------ request bodies

    fun buildOpenAiRequest(config: AiConfig, system: String, turns: List<ChatTurn>): String {
        val messages = JSONArray()
        if (system.isNotBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", system))
        }
        for (t in turns) {
            val msg = JSONObject().put("role", t.role)
            if (t.imageDataUrl != null && config.supportsImages) {
                val parts = JSONArray()
                parts.put(JSONObject().put("type", "text").put("text", t.text.ifBlank { "[photo]" }))
                parts.put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", t.imageDataUrl),
                    ),
                )
                msg.put("content", parts)
            } else {
                msg.put("content", t.text)
            }
            messages.put(msg)
        }
        val root = JSONObject()
            .put("model", config.model.trim().ifBlank { AiDefaults.model(config.provider) })
            .put("messages", messages)
        if (config.temperature > 0f) root.put("temperature", config.temperature.toDouble())
        if (config.topP > 0f) root.put("top_p", config.topP.toDouble())
        if (config.maxTokens > 0) root.put("max_tokens", config.maxTokens)
        if (config.presencePenalty != 0f) root.put("presence_penalty", config.presencePenalty.toDouble())
        if (config.frequencyPenalty != 0f) root.put("frequency_penalty", config.frequencyPenalty.toDouble())
        // Extra knobs are documented OpenRouter parameters; plain OpenAI-compatible servers
        // often reject unknown fields, so they are sent only to OpenRouter.
        if (config.provider == AiProvider.OPENROUTER) {
            root.put("usage", JSONObject().put("include", true))
            if (config.topK > 0) root.put("top_k", config.topK)
            if (config.minP > 0f) root.put("min_p", config.minP.toDouble())
            if (config.repetitionPenalty > 0f) root.put("repetition_penalty", config.repetitionPenalty.toDouble())
            if (config.reasoning != "off") {
                root.put("reasoning", JSONObject().put("effort", config.reasoning).put("exclude", true))
            }
        }
        return root.toString()
    }

    private fun dataUrlMime(dataUrl: String): String =
        dataUrl.substringAfter("data:", "image/jpeg").substringBefore(";", "image/jpeg")

    private fun dataUrlBase64(dataUrl: String): String =
        if (dataUrl.contains(",")) dataUrl.substringAfter(",") else dataUrl

    private fun isThinkingCapable(model: String): Boolean {
        val m = model.lowercase(Locale.US)
        return m.contains("2.5") || m.contains("gemini-3") || m.contains("thinking")
    }

    fun buildGeminiRequest(config: AiConfig, system: String, turns: List<ChatTurn>): String {
        val contents = JSONArray()
        var lastRole: String? = null
        var lastParts: JSONArray? = null
        for (t in turns) {
            val role = if (t.role == "assistant") "model" else "user"
            val parts = JSONArray()
            if (t.text.isNotBlank()) parts.put(JSONObject().put("text", t.text))
            if (t.imageDataUrl != null && config.supportsImages) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", dataUrlMime(t.imageDataUrl))
                            .put("data", dataUrlBase64(t.imageDataUrl)),
                    ),
                )
            }
            if (parts.length() == 0) continue
            if (role == lastRole && lastParts != null) {
                for (i in 0 until parts.length()) lastParts.put(parts.get(i))
            } else {
                val content = JSONObject().put("role", role).put("parts", parts)
                contents.put(content)
                lastRole = role
                lastParts = parts
            }
        }
        val root = JSONObject().put("contents", contents)
        if (system.isNotBlank() && !isGemmaModel(config.model)) {
            root.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))),
            )
        } else if (system.isNotBlank()) {
            // Gemma models do not support systemInstruction — prepend the prompt to the first user turn.
            val first = contents.optJSONObject(0)
            val firstParts = first?.optJSONArray("parts")
            if (firstParts != null) {
                val newParts = JSONArray().put(JSONObject().put("text", system))
                for (i in 0 until firstParts.length()) newParts.put(firstParts.get(i))
                first.put("parts", newParts)
            }
        }
        val gen = JSONObject()
        if (config.temperature > 0f) gen.put("temperature", config.temperature.toDouble())
        if (config.topP > 0f) gen.put("topP", config.topP.toDouble())
        if (config.topK > 0) gen.put("topK", config.topK)
        if (config.maxTokens > 0) gen.put("maxOutputTokens", config.maxTokens)
        if (config.presencePenalty != 0f) gen.put("presencePenalty", config.presencePenalty.toDouble())
        if (config.frequencyPenalty != 0f) gen.put("frequencyPenalty", config.frequencyPenalty.toDouble())
        if (config.reasoning != "off" && isThinkingCapable(config.model)) {
            val budget = when (config.reasoning) {
                "low" -> 1024
                "medium" -> 4096
                "high" -> 8192
                "max" -> 24576
                else -> 0
            }
            gen.put("thinkingConfig", JSONObject().put("thinkingBudget", budget).put("includeThoughts", false))
        }
        root.put("generationConfig", gen)
        return root.toString()
    }

    private fun isGemmaModel(model: String): Boolean = model.lowercase(Locale.US).contains("gemma")

    // ------------------------------------------------------------ response parsing

    fun parseOpenAiResponse(raw: String): AiResult {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw AiException("Invalid JSON from provider") }
        root.optJSONObject("error")?.let { err ->
            val msg = err.optString("message", err.toString())
            throw AiException(msg)
        }
        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) throw AiException("Empty response from the provider")
        val message = choices.optJSONObject(0)?.optJSONObject("message")
            ?: throw AiException("No message in the provider response")
        val content = message.opt("content")
        val text = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (i in 0 until content.length()) {
                    val part = content.optJSONObject(i) ?: continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
            else -> message.optString("refusal", "")
        }.trim()
        val usage = root.optJSONObject("usage")
        return AiResult(
            text = text,
            usage = AiUsage(
                promptTokens = usage?.optInt("prompt_tokens", 0) ?: 0,
                completionTokens = usage?.optInt("completion_tokens", 0) ?: 0,
                costUsd = usage?.optDouble("cost", 0.0) ?: 0.0,
            ),
        )
    }

    fun parseGeminiResponse(raw: String): AiResult {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw AiException("Invalid JSON from Gemini") }
        root.optJSONObject("error")?.let { err ->
            throw AiException(err.optString("message", err.toString()))
        }
        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) {
            val blocked = root.optJSONObject("promptFeedback")?.optString("blockReason", "")
            throw AiException(if (blocked.isNullOrBlank()) "Empty response from Gemini" else "Gemini blocked: $blocked")
        }
        val cand = candidates.optJSONObject(0)
        val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
        val text = buildString {
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
        }.trim()
        if (text.isEmpty()) {
            val reason = cand?.optString("finishReason", "") ?: ""
            throw AiException(if (reason.isBlank()) "No content in the Gemini response" else "Gemini returned no text ($reason)")
        }
        val usage = root.optJSONObject("usageMetadata")
        return AiResult(
            text = text,
            usage = AiUsage(
                promptTokens = usage?.optInt("promptTokenCount", 0) ?: 0,
                completionTokens = usage?.optInt("candidatesTokenCount", 0) ?: 0,
                costUsd = 0.0,
            ),
        )
    }

    fun parseModels(provider: AiProvider, raw: String): List<String> {
        val root = runCatching { JSONObject(raw) }.getOrElse { return emptyList() }
        val out = LinkedHashSet<String>()
        if (provider == AiProvider.GEMINI) {
            val arr = root.optJSONArray("models") ?: return emptyList()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name", "").removePrefix("models/")
                if (name.isBlank()) continue
                val methods = o.optJSONArray("supportedGenerationMethods")
                if (methods != null) {
                    var ok = false
                    for (j in 0 until methods.length()) {
                        if (methods.optString(j) == "generateContent") { ok = true; break }
                    }
                    if (!ok) continue
                }
                out.add(name)
            }
        } else {
            val arr = root.optJSONArray("data") ?: root.optJSONArray("models")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id", "").ifBlank { o.optString("name", "") }
                    if (id.isNotBlank()) out.add(id)
                }
            }
        }
        return out.toList().sorted()
    }

    // ------------------------------------------------------------ HTTP transport

    internal data class HttpResponse(val code: Int, val body: String)

    internal fun postJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Int = 120_000): HttpResponse {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.use { input ->
                val buf = StringBuilder()
                val reader = input.bufferedReader(Charsets.UTF_8)
                val chunk = CharArray(8192)
                var total = 0
                while (total < MAX_RESPONSE_BYTES) {
                    val r = reader.read(chunk)
                    if (r < 0) break
                    buf.append(chunk, 0, r)
                    total += r
                }
                buf.toString()
            } ?: ""
            return HttpResponse(code, text)
        } catch (e: IOException) {
            throw AiException("Network error: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    internal fun getJson(url: String, headers: Map<String, String>, timeoutMs: Int = 30_000): HttpResponse {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = timeoutMs
                for ((k, v) in headers) setRequestProperty(k, v)
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpResponse(code, text.take(MAX_RESPONSE_BYTES))
        } catch (e: IOException) {
            throw AiException("Network error: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    internal fun headersFor(config: AiConfig): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        if (config.provider != AiProvider.GEMINI) {
            h["Authorization"] = "Bearer ${config.apiKey.trim()}"
        }
        if (config.provider == AiProvider.OPENROUTER) {
            h["HTTP-Referer"] = "https://github.com/zzchhczz/tg-ai"
            h["X-Title"] = "TG AI"
        }
        return h
    }

    internal fun errorMessage(code: Int, body: String): String {
        val parsed = runCatching { JSONObject(body) }.getOrNull()
        val err = parsed?.optJSONObject("error")?.optString("message", "")
            ?: parsed?.optJSONArray("error")?.optString(0, "")
            ?: ""
        val pretty = err.ifBlank { body.trim().take(300) }
        return if (code == 401 || code == 403) {
            "HTTP $code: $pretty (check the API key)"
        } else {
            "HTTP $code: $pretty"
        }
    }

    // ------------------------------------------------------------- public calls

    suspend fun chat(config: AiConfig, system: String, turns: List<ChatTurn>, timeoutMs: Int = 120_000): AiResult =
        withContext(Dispatchers.IO) {
            val cfg = config.normalized()
            if (cfg.apiKey.isBlank()) throw AiException("API key is empty")
            if (cfg.provider == AiProvider.GEMINI) {
                val body = buildGeminiRequest(cfg, system, turns)
                val resp = postJson(endpoint(cfg), headersFor(cfg), body, timeoutMs)
                if (resp.code !in 200..299) throw AiException(errorMessage(resp.code, resp.body))
                parseGeminiResponse(resp.body)
            } else {
                val body = buildOpenAiRequest(cfg, system, turns)
                val resp = postJson(endpoint(cfg), headersFor(cfg), body, timeoutMs)
                if (resp.code !in 200..299) throw AiException(errorMessage(resp.code, resp.body))
                parseOpenAiResponse(resp.body)
            }
        }

    suspend fun listModels(config: AiConfig): List<String> = withContext(Dispatchers.IO) {
        val cfg = config.normalized()
        val resp = getJson(modelsEndpoint(cfg), headersFor(cfg))
        if (resp.code !in 200..299) throw AiException(errorMessage(resp.code, resp.body))
        parseModels(cfg.provider, resp.body)
    }

    /** Sends a tiny prompt to verify key/base URL/model before using the bot. */
    suspend fun testConnection(config: AiConfig): String {
        val result = chat(
            config = config,
            system = "You are a connectivity test. Reply with one short word.",
            turns = listOf(ChatTurn("user", "ping")),
            timeoutMs = 60_000,
        )
        return result.text.ifBlank { "ok" }
    }
}
