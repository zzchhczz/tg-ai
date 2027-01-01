package com.tgai.app.telegram

import com.tgai.app.data.AiConfig
import com.tgai.app.data.BotConfig
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_EN
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_RU
import java.util.Random
import kotlin.math.max
import kotlin.math.min

/** One message in a model conversation. */
data class ChatTurn(
    val role: String, // "user" | "assistant"
    val text: String,
    val imageDataUrl: String? = null,
)

/**
 * Pure bot rules: reply sanitizing, ping detection, prompt assembly, timing math.
 * Kept free of Android/TDLib imports so it is covered by JVM unit tests.
 */
object BotLogic {

    private val markdownTokens = listOf("**", "__", "```", "`", "*")
    private val whitespace = Regex("\\s+")

    /** Removes markdown noise and collapses whitespace so a reply reads like a human texting. */
    fun sanitizeReply(raw: String, maxChars: Int, humanClean: Boolean): String {
        var s = raw.trim()
        if (humanClean) {
            for (token in markdownTokens) s = s.replace(token, "")
            s = s.trim(' ', '\t', '\r', '\n', '"', '«', '»')
            s = whitespace.replace(s, " ")
        }
        if (maxChars > 0 && s.length > maxChars) {
            s = s.take(maxChars).trimEnd() + "…"
        }
        return s
    }

    fun isSkipKeyword(text: String, keywords: List<String>): Boolean {
        if (keywords.isEmpty()) return false
        val lower = text.lowercase()
        return keywords.any { it.isNotEmpty() && lower.contains(it) }
    }

    fun isMention(text: String, username: String): Boolean {
        if (username.isBlank()) return false
        return text.lowercase().contains("@" + username.lowercase())
    }

    fun randomDelayMs(minSec: Int, maxSec: Int, random: Random): Long {
        val lo = min(minSec, maxSec).coerceAtLeast(0)
        val hi = max(minSec, maxSec).coerceAtLeast(0)
        if (hi <= lo) return lo * 1000L
        return (lo + random.nextInt(hi - lo + 1)) * 1000L
    }

    fun typingDurationMs(chars: Int, cps: Float, maxTypingSec: Int): Long {
        val safeCps = cps.coerceAtLeast(0.3f)
        var dur = (chars / safeCps * 1000f).toLong().coerceAtLeast(3000L)
        if (maxTypingSec > 0) dur = min(dur, maxTypingSec * 1000L)
        return max(1000L, dur)
    }

    fun trimHistory(history: List<ChatTurn>, keep: Int): List<ChatTurn> {
        if (keep <= 0 || history.size <= keep) return history
        return history.subList(history.size - keep, history.size).toList()
    }

    fun learnedBlock(
        styleSamples: List<String>,
        othersSamples: List<String>,
        people: List<String>,
        learnPeople: Boolean,
        maxPeople: Int,
        maxStyle: Int,
        maxOthers: Int,
        lang: String,
    ): String {
        val ru = lang != "en"
        val style = if (maxStyle > 0) styleSamples.takeLast(maxStyle) else emptyList()
        val others = if (maxOthers > 0) othersSamples.takeLast(maxOthers) else emptyList()
        val b = StringBuilder()
        if (style.isNotEmpty()) {
            b.append(
                if (ru) "[Как я пишу — мои реальные сообщения (в группах «→ Кому:» — к кому я обращаюсь). Подражай стилю:]\n"
                else "[How I write — my real messages (in groups \"→ Name:\" shows who I address). Imitate this style:]\n",
            )
            for (raw in style) {
                val s = cleanSample(raw) ?: continue
                b.append("- «").append(s).append("»\n")
            }
        }
        if (others.isNotEmpty()) {
            b.append(
                if (ru) "\n[Что мне пишут другие — чтобы понимать, кто как со мной общается:]\n"
                else "\n[What other people write to me — to understand how they talk to me:]\n",
            )
            for (raw in others) {
                val s = cleanSample(raw) ?: continue
                b.append("- «").append(s).append("»\n")
            }
        }
        if (learnPeople && people.isNotEmpty()) {
            val limited = if (maxPeople > 0) people.sorted().take(maxPeople) else people.sorted()
            b.append(if (ru) "\n[Люди, с которыми я общаюсь:]\n" else "\n[People I talk to:]\n")
            for (p in limited) b.append("- ").append(p).append("\n")
        }
        return b.toString().trim()
    }

    private fun cleanSample(raw: String): String? {
        var s = raw.replace("\n", " ").trim()
        if (s.isEmpty()) return null
        if (s.length > 200) s = s.take(200) + "…"
        return s
    }

    fun buildSystemPrompt(
        basePrompt: String,
        learnedBlock: String,
        extraPrompt: String,
        replyLanguage: String,
        lang: String,
    ): String {
        val defaultPrompt = if (replyLanguage == "en" || lang == "en") DEFAULT_SYSTEM_PROMPT_EN else DEFAULT_SYSTEM_PROMPT_RU
        val base = basePrompt.trim().ifEmpty { defaultPrompt }
        val b = StringBuilder(base)
        if (learnedBlock.isNotBlank()) b.append("\n\n").append(learnedBlock.trim())
        if (extraPrompt.isNotBlank()) b.append("\n\n").append(extraPrompt.trim())
        when (replyLanguage) {
            "ru" -> b.append("\n\n[Отвечай по-русски.]")
            "en" -> b.append("\n\n[Reply in English.]")
        }
        return b.toString()
    }

    /** Cheap summary check whether the bot is ready to start, returns missing step keys. */
    fun missingSetup(ai: AiConfig, telegramReady: Boolean): List<String> {
        val out = ArrayList<String>()
        if (!telegramReady) out.add("telegram")
        if (!ai.isConfigured) out.add("ai")
        return out
    }

    /** A chat is live for replies when the user allowed it in private chats or groups. */
    fun allowedChatCount(bot: BotConfig): Int {
        val priv = if (bot.privateAll) 1 else bot.privateChats.size
        val grp = if (bot.groupsAll) 1 else bot.groups.size
        return priv + grp
    }
}
