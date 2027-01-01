package com.tgai.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Reads pages from links in a message (up to 3 links) and appends clean text for the model. */
object LinkReader {

    private val urlRegex = Regex("https?://[^\\s<>\"'`]+")
    private val scriptRegex = Regex("(?is)<script[^>]*>.*?</script>")
    private val styleRegex = Regex("(?is)<style[^>]*>.*?</style>")
    private val noscriptRegex = Regex("(?is)<noscript[^>]*>.*?</noscript>")
    private val tagRegex = Regex("(?s)<[^>]+>")
    private val spacesRegex = Regex("\\s+")

    fun extractUrls(text: String, max: Int = 3): List<String> =
        urlRegex.findAll(text).map { it.value.trimEnd('.', ',', ')', ']', '>') }.filter { it.length > 8 }.take(max).toList()

    fun htmlToText(html: String, maxChars: Int): String {
        var page = scriptRegex.replace(html, " ")
        page = styleRegex.replace(page, " ")
        page = noscriptRegex.replace(page, " ")
        page = tagRegex.replace(page, " ")
        page = page.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        page = spacesRegex.replace(page, " ").trim()
        if (maxChars > 0 && page.length > maxChars) page = page.take(maxChars) + "…"
        return page
    }

    fun buildLinkAttachment(url: String, pageText: String, ru: Boolean = true): String =
        (if (ru) "\n\n[Текст по ссылке " else "\n\n[Text from link ") + url + "]\n" + pageText

    suspend fun appendLinks(text: String, maxChars: Int, lang: String = "ru"): String =
        withContext(Dispatchers.IO) {
            val urls = extractUrls(text)
            if (urls.isEmpty()) return@withContext text
            val sb = StringBuilder(text)
            for (u in urls) {
                val page = fetchPageText(u, maxChars)
                if (page.isNotBlank()) {
                    sb.append(buildLinkAttachment(u, page, ru = lang != "en"))
                }
            }
            sb.toString()
        }

    private fun fetchPageText(rawUrl: String, maxChars: Int): String {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) TG-AI")
                setRequestProperty("Accept-Language", "ru,en;q=0.8")
            }
            if (conn.responseCode !in 200..299) return ""
            val ct = conn.contentType?.lowercase().orEmpty()
            if (ct.isNotEmpty() && !ct.contains("text/") && !ct.contains("html") && !ct.contains("xml") && !ct.contains("json")) {
                return ""
            }
            val bytes = conn.inputStream.use { input ->
                val buf = ByteArray(512 * 1024)
                var total = 0
                while (total < buf.size) {
                    val r = input.read(buf, total, buf.size - total)
                    if (r < 0) break
                    total += r
                }
                buf.copyOf(total)
            }
            htmlToText(String(bytes, Charsets.UTF_8), maxChars)
        } catch (_: IOException) {
            ""
        } catch (_: Exception) {
            ""
        } finally {
            runCatching { conn?.disconnect() }
        }
    }
}
