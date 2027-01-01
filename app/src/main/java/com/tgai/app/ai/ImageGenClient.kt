package com.tgai.app.ai

import android.util.Base64
import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiDefaults
import com.tgai.app.data.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GeneratedImage(
    val bytes: ByteArray,
    val mime: String,
)

/**
 * Image generation for the three provider families:
 *  - OpenAI-compatible: POST /images/generations (gpt-image-1, dall-e-3…),
 *  - Gemini: generateContent with responseModalities ["TEXT","IMAGE"] (gemini-2.5-flash-image),
 *  - OpenRouter: chat/completions with modalities ["image","text"] returning message.images.
 */
object ImageGenClient {

    private const val MAX_IMAGE_BYTES = 12 * 1024 * 1024

    fun effectiveModel(config: AiConfig): String =
        config.imageModel.trim().ifBlank { AiDefaults.imageModel(config.provider) }

    fun imagesEndpoint(config: AiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/').ifBlank { AiDefaults.baseUrl(config.provider) }
        return if (base.endsWith("/images/generations")) base else "$base/images/generations"
    }

    fun geminiEndpoint(config: AiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/').ifBlank { AiDefaults.baseUrl(AiProvider.GEMINI) }
        val model = effectiveModel(config).removePrefix("models/")
        var url = if (base.contains(":generateContent")) base else "$base/models/$model:generateContent"
        val key = java.net.URLEncoder.encode(config.apiKey.trim(), "UTF-8")
        url += if (url.contains("?")) "&key=$key" else "?key=$key"
        return url
    }

    fun buildOpenAiRequest(model: String, prompt: String, includeResponseFormat: Boolean = true): String {
        val root = JSONObject()
            .put("model", model)
            .put("prompt", prompt)
            .put("n", 1)
            .put("size", "1024x1024")
        if (includeResponseFormat) root.put("response_format", "b64_json")
        return root.toString()
    }

    fun buildGeminiRequest(prompt: String): String {
        val contents = JSONArray().put(
            JSONObject()
                .put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt))),
        )
        val gen = JSONObject().put(
            "responseModalities",
            JSONArray().put("TEXT").put("IMAGE"),
        )
        return JSONObject().put("contents", contents).put("generationConfig", gen).toString()
    }

    fun buildOpenRouterRequest(model: String, prompt: String): String {
        val messages = JSONArray().put(
            JSONObject().put("role", "user").put("content", prompt),
        )
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("modalities", JSONArray().put("image").put("text"))
            .toString()
    }

    /** Returns base64 image data (or an http URL) from an OpenAI images response. */
    fun parseOpenAiResponse(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw AiException("Invalid JSON from images API") }
        root.optJSONObject("error")?.let { throw AiException(it.optString("message", it.toString())) }
        val data = root.optJSONArray("data")
        val first = data?.optJSONObject(0) ?: throw AiException("No image in the response")
        val b64 = first.optString("b64_json", "")
        if (b64.isNotBlank()) return "b64:$b64"
        val url = first.optString("url", "")
        if (url.isNotBlank()) return "url:$url"
        throw AiException("No image data in the response")
    }

    /** Returns Pair(base64, mime) from a Gemini generateContent response containing an inline image. */
    fun parseGeminiResponse(raw: String): Pair<String, String> {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw AiException("Invalid JSON from Gemini") }
        root.optJSONObject("error")?.let { throw AiException(it.optString("message", it.toString())) }
        val candidates = root.optJSONArray("candidates")
        val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val inline = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                if (inline != null) {
                    val data = inline.optString("data", "")
                    if (data.isNotBlank()) {
                        val mime = inline.optString("mimeType", inline.optString("mime_type", "image/png"))
                        return data to mime
                    }
                }
            }
        }
        val blocked = root.optJSONObject("promptFeedback")?.optString("blockReason", "")
        throw AiException(
            when {
                !blocked.isNullOrBlank() -> "Gemini blocked the image: $blocked"
                else -> "Gemini returned no image (check the image model name)"
            },
        )
    }

    /** Returns base64 data from an OpenRouter chat response containing an image. */
    fun parseOpenRouterResponse(raw: String): String {
        val root = runCatching { JSONObject(raw) }.getOrElse { throw AiException("Invalid JSON from OpenRouter") }
        root.optJSONObject("error")?.let { throw AiException(it.optString("message", it.toString())) }
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw AiException("Empty response from OpenRouter")
        val images = message.optJSONArray("images")
        if (images != null) {
            for (i in 0 until images.length()) {
                val img = images.optJSONObject(i) ?: continue
                val url = img.optJSONObject("image_url")?.optString("url", "")
                    ?: img.optJSONObject("imageUrl")?.optString("url", "")
                    ?: img.optString("url", "")
                extractDataUrl(url)?.let { return it }
                extractDataUrl(img.optString("b64_json", ""))?.let { return it }
            }
        }
        val content = message.opt("content")
        if (content is JSONArray) {
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                val url = part.optJSONObject("image_url")?.optString("url", "")
                    ?: part.optJSONObject("inline_data")?.optString("data", "")
                    ?: part.optString("url", "")
                extractDataUrl(url)?.let { return it }
            }
        }
        throw AiException("OpenRouter returned no image — use an image-capable model")
    }

    private fun extractDataUrl(value: String?): String? {
        if (value.isNullOrBlank()) return null
        if (value.startsWith("data:")) {
            val b64 = value.substringAfter(",", "")
            if (b64.isNotBlank()) return b64
        }
        // Some providers return raw base64 in b64_json.
        if (value.length > 200 && !value.startsWith("http")) return value
        if (value.startsWith("http")) return "url:$value"
        return null
    }

    private fun decodePayload(payload: String): GeneratedImage {
        if (payload.startsWith("url:")) {
            val url = payload.removePrefix("url:")
            val resp = AiClient.getJson(url, emptyMap(), 60_000)
            if (resp.code !in 200..299) throw AiException("Image download failed: HTTP ${resp.code}")
            // HttpResponse.body is a String; binary downloads need a dedicated byte fetch.
            throw AiException("URL image download is not supported directly; expected base64")
        }
        val b64 = payload.removePrefix("b64:")
        val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrElse { throw AiException("Bad image base64") }
        if (bytes.isEmpty()) throw AiException("Empty image")
        if (bytes.size > MAX_IMAGE_BYTES) throw AiException("Image is too large")
        val mime = if (bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) "image/jpeg" else "image/png"
        return GeneratedImage(bytes, mime)
    }

    private fun httpGetBytes(url: String): ByteArray {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 60_000
            }
            if (conn.responseCode !in 200..299) throw AiException("Image download failed: HTTP ${conn.responseCode}")
            val out = java.io.ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                var total = 0
                while (total < MAX_IMAGE_BYTES) {
                    val r = input.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    total += r
                }
            }
            return out.toByteArray()
        } catch (e: AiException) {
            throw e
        } catch (e: Exception) {
            throw AiException("Image download error: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun payloadToImage(payload: String): GeneratedImage {
        if (payload.startsWith("url:")) {
            val bytes = httpGetBytes(payload.removePrefix("url:"))
            if (bytes.isEmpty()) throw AiException("Empty image")
            val mime = if (bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) "image/jpeg" else "image/png"
            return GeneratedImage(bytes, mime)
        }
        return decodePayload(payload)
    }

    suspend fun generate(config: AiConfig, prompt: String): GeneratedImage = withContext(Dispatchers.IO) {
        val cfg = config.normalized()
        if (cfg.apiKey.isBlank()) throw AiException("API key is empty")
        val model = effectiveModel(cfg)
        when (cfg.provider) {
            AiProvider.GEMINI -> {
                val resp = AiClient.postJson(geminiEndpoint(cfg), AiClient.headersFor(cfg), buildGeminiRequest(prompt), 120_000)
                if (resp.code !in 200..299) throw AiException(AiClient.errorMessage(resp.code, resp.body))
                val (b64, mime) = parseGeminiResponse(resp.body)
                val bytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrElse { throw AiException("Bad image base64") }
                if (bytes.isEmpty()) throw AiException("Empty image")
                GeneratedImage(bytes, mime.ifBlank { "image/png" })
            }
            AiProvider.OPENAI -> {
                val url = imagesEndpoint(cfg)
                var resp = AiClient.postJson(url, AiClient.headersFor(cfg), buildOpenAiRequest(model, prompt, true), 180_000)
                if (resp.code == 400 || resp.code == 422) {
                    // Some servers / gpt-image-1 reject response_format — retry without it.
                    resp = AiClient.postJson(url, AiClient.headersFor(cfg), buildOpenAiRequest(model, prompt, false), 180_000)
                }
                if (resp.code !in 200..299) throw AiException(AiClient.errorMessage(resp.code, resp.body))
                payloadToImage(parseOpenAiResponse(resp.body))
            }
            AiProvider.OPENROUTER -> {
                // OpenRouter image generation goes through chat/completions with image modality.
                val base = cfg.baseUrl.trim().trimEnd('/').ifBlank { AiDefaults.baseUrl(AiProvider.OPENROUTER) }
                val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
                val resp = AiClient.postJson(url, AiClient.headersFor(cfg), buildOpenRouterRequest(model, prompt), 180_000)
                if (resp.code !in 200..299) throw AiException(AiClient.errorMessage(resp.code, resp.body))
                payloadToImage(parseOpenRouterResponse(resp.body))
            }
        }
    }
}
