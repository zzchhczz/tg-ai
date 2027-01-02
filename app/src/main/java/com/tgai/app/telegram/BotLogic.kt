package com.tgai.app.telegram

import com.tgai.app.ai.AgentPlanner
import com.tgai.app.data.AiConfig
import com.tgai.app.data.BotConfig
import com.tgai.app.data.FeedbackNote
import com.tgai.app.data.PersonalRule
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
        if (maxTypingSec <= 0) return 0L
        val safeCps = cps.coerceAtLeast(0.3f)
        val dur = (chars / safeCps * 1000f).toLong().coerceAtLeast(1000L)
        return min(dur, maxTypingSec * 1000L).coerceAtLeast(0L)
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

    /** Rules that apply to the current chat / sender (by chat id or by fuzzy name match). */
    fun applicableRules(
        rules: List<PersonalRule>,
        chatId: Long,
        isGroup: Boolean,
        chatTitle: String,
        senderName: String,
        messageText: String,
    ): List<PersonalRule> {
        if (rules.isEmpty()) return emptyList()
        val scope = if (isGroup) "group" else "private"
        val haystack = listOf(chatTitle, senderName, messageText).joinToString(" ")
        return rules.filter { rule ->
            if (!rule.enabled) return@filter false
            if (rule.instruction.isBlank() && rule.systemPrompt.isBlank() && rule.extraPrompt.isBlank()) {
                return@filter false
            }
            if (rule.scope != "all" && rule.scope != scope) return@filter false
            if (rule.isNameMode) {
                AgentPlanner.textMentions(rule.name, haystack)
            } else {
                rule.chatId == chatId
            }
        }
    }

    /**
     * A per-person system prompt override. Returns the last non-blank custom system prompt
     * from the rules that apply to the current chat/sender, or null to use the global prompt.
     */
    fun systemPromptOverride(applicable: List<PersonalRule>): String? =
        applicable.lastOrNull { it.systemPrompt.isNotBlank() && it.enabled }?.systemPrompt?.trim()

    /**
     * Builds the per-chat persona block: personal instructions, per-person extra prompt and
     * corrections written from the chat thread ("don't reply like that, do it this way").
     */
    fun personalBlock(
        rules: List<PersonalRule>,
        feedback: List<FeedbackNote>,
        chatId: Long,
        isGroup: Boolean,
        chatTitle: String,
        senderName: String,
        messageText: String,
        lang: String,
    ): String {
        val applicable = applicableRules(rules, chatId, isGroup, chatTitle, senderName, messageText)
        return personalBlockFor(applicable, feedback, chatId, lang)
    }

    fun personalBlockFor(
        applicable: List<PersonalRule>,
        feedback: List<FeedbackNote>,
        chatId: Long,
        lang: String,
    ): String {
        val ru = lang != "en"
        val notes = feedback.filter { it.chatId == chatId && it.text.isNotBlank() }.takeLast(20)
        val instructions = applicable.map { it.instruction.trim() }.filter { it.isNotEmpty() }
        val extraPrompts = applicable.map { it.extraPrompt.trim() }.filter { it.isNotEmpty() }
        if (applicable.isEmpty() && notes.isEmpty()) return ""
        val b = StringBuilder()
        if (instructions.isNotEmpty()) {
            b.append(
                if (ru) "[Личные инструкции — как отвечать этому человеку:]\n"
                else "[Personal instructions — how to reply to this person:]\n",
            )
            instructions.forEach { b.append("- ").append(it).append("\n") }
        }
        if (extraPrompts.isNotEmpty()) {
            if (b.isNotEmpty()) b.append("\n")
            b.append(
                if (ru) "[Дополнительные правила для этого человека:]\n"
                else "[Additional rules for this person:]\n",
            )
            extraPrompts.forEach { b.append("- ").append(it).append("\n") }
        }
        if (notes.isNotEmpty()) {
            if (b.isNotEmpty()) b.append("\n")
            b.append(
                if (ru) "[Мои правки — так писать нельзя, учитывай и делай иначе:]\n"
                else "[My corrections — do not write like that, take them into account:]\n",
            )
            notes.forEach { b.append("- ").append(it.text.trim()).append("\n") }
        }
        return b.toString().trim()
    }

    fun imageGenInstruction(lang: String): String = if (lang == "en") {
        "[Image generation: if the user asks you to draw, generate or send a picture/photo/illustration, " +
            "reply with ONLY a single tag [IMAGE: detailed description in English] and nothing else. " +
            "The app will generate and send the picture automatically.]"
    } else {
        "[Генерация картинок: если пользователь просит нарисовать, сгенерировать или прислать картинку/фото/иллюстрацию, " +
            "ответь ТОЛЬКО одной меткой [IMAGE: подробное описание на английском] и больше ничем. " +
            "Приложение само сгенерирует и отправит картинку.]"
    }

    /** Finds the first [IMAGE: prompt] tag, returns the cleaned text and the prompt (null if absent). */
    fun extractImageTag(raw: String): Pair<String, String?> {
        val match = Regex("\\[\\s*IMAGE\\s*:\\s*([^\\]]+)]", RegexOption.IGNORE_CASE).find(raw) ?: return raw to null
        val prompt = match.groupValues.getOrNull(1)?.trim().orEmpty()
        if (prompt.isEmpty()) return raw to null
        val cleaned = raw.replace(match.value, "").trim()
        return cleaned to prompt
    }

    fun buildSystemPrompt(
        basePrompt: String,
        learnedBlock: String,
        extraPrompt: String,
        replyLanguage: String,
        lang: String,
        personalBlock: String = "",
        imageGen: Boolean = false,
    ): String {
        val defaultPrompt = if (replyLanguage == "en" || lang == "en") DEFAULT_SYSTEM_PROMPT_EN else DEFAULT_SYSTEM_PROMPT_RU
        val base = basePrompt.trim().ifEmpty { defaultPrompt }
        val b = StringBuilder(base)
        if (learnedBlock.isNotBlank()) b.append("\n\n").append(learnedBlock.trim())
        if (personalBlock.isNotBlank()) b.append("\n\n").append(personalBlock.trim())
        if (extraPrompt.isNotBlank()) b.append("\n\n").append(extraPrompt.trim())
        if (imageGen) b.append("\n\n").append(imageGenInstruction(lang))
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
