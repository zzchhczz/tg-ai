package com.tgai.app.data

import androidx.compose.runtime.Immutable

enum class StyleMode(val key: String) {
    MINIMAL("minimal"),
    LIQUID_GLASS("glass"),
    FROSTED_GLASS("frosted");

    companion object {
        fun fromKey(key: String?): StyleMode = entries.firstOrNull { it.key == key } ?: LIQUID_GLASS
    }
}

enum class PaletteId(val key: String) {
    GLASS_DARK("glass_dark"),
    CRIMSON("crimson"),
    BLUE("blue"),
    VIOLET("violet"),
    EMERALD("emerald"),
    ORANGE("orange"),
    SOLAR("solar"),
    TEAL("teal"),
    ROSE("rose"),
    CUSTOM("custom");

    companion object {
        fun fromKey(key: String?): PaletteId = entries.firstOrNull { it.key == key } ?: CRIMSON
    }
}

enum class FontChoice(val key: String) {
    SYSTEM("system"),
    SERIF("serif"),
    MONO("mono"),
    CUSTOM("custom");

    companion object {
        fun fromKey(key: String?): FontChoice = entries.firstOrNull { it.key == key } ?: SERIF
    }
}

enum class AiProvider(val key: String) {
    OPENROUTER("openrouter"),
    OPENAI("openai"),
    GEMINI("gemini");

    companion object {
        fun fromKey(key: String?): AiProvider = entries.firstOrNull { it.key == key } ?: OPENROUTER
    }
}

enum class ChatKind(val key: String) {
    PRIVATE("private"),
    GROUP("group"),
    SUPERGROUP("supergroup"),
    CHANNEL("channel"),
    UNKNOWN("unknown");

    val isGroup: Boolean get() = this == GROUP || this == SUPERGROUP

    companion object {
        fun fromKey(key: String?): ChatKind = entries.firstOrNull { it.key == key } ?: UNKNOWN
    }
}

object AiDefaults {
    val reasoningLevels: List<String> = listOf("off", "low", "medium", "high", "max")

    fun baseUrl(provider: AiProvider): String = when (provider) {
        AiProvider.OPENROUTER -> "https://openrouter.ai/api/v1"
        AiProvider.OPENAI -> "https://api.openai.com/v1"
        AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
    }

    fun model(provider: AiProvider): String = when (provider) {
        AiProvider.OPENROUTER -> "openai/gpt-4o-mini"
        AiProvider.OPENAI -> "gpt-4o-mini"
        AiProvider.GEMINI -> "gemini-2.5-flash"
    }

    fun displayName(provider: AiProvider): String = when (provider) {
        AiProvider.OPENROUTER -> "OpenRouter"
        AiProvider.OPENAI -> "OpenAI-совместимый"
        AiProvider.GEMINI -> "Google Gemini"
    }

    /** Fallback model suggestions shown before the live list is fetched. */
    fun modelPresets(provider: AiProvider): List<String> = when (provider) {
        AiProvider.OPENROUTER -> listOf(
            "openai/gpt-4o-mini",
            "openai/gpt-4o",
            "anthropic/claude-3.5-haiku",
            "google/gemini-2.0-flash-001",
            "deepseek/deepseek-chat",
            "meta-llama/llama-3.3-70b-instruct",
        )
        AiProvider.OPENAI -> listOf(
            "gpt-4o-mini",
            "gpt-4o",
            "gpt-4.1-mini",
            "gpt-4.1",
        )
        AiProvider.GEMINI -> listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.5-pro",
            "gemini-2.0-flash",
        )
    }

    /** Default model used for image generation (when enabled). */
    fun imageModel(provider: AiProvider): String = when (provider) {
        AiProvider.OPENROUTER -> "google/gemini-2.5-flash-image"
        AiProvider.OPENAI -> "gpt-image-1"
        AiProvider.GEMINI -> "gemini-2.5-flash-image"
    }

    fun imageModelPresets(provider: AiProvider): List<String> = when (provider) {
        AiProvider.OPENROUTER -> listOf(
            "google/gemini-2.5-flash-image",
            "google/gemini-2.5-flash-image-preview",
            "openai/gpt-image-1",
        )
        AiProvider.OPENAI -> listOf(
            "gpt-image-1",
            "dall-e-3",
            "dall-e-2",
        )
        AiProvider.GEMINI -> listOf(
            "gemini-2.5-flash-image",
            "gemini-2.5-flash-image-preview",
            "gemini-2.0-flash-preview-image-generation",
        )
    }

    /** One-tap base URL presets for the "OpenAI-compatible" provider. */
    val openAiCompatiblePresets: List<EndpointPreset> = listOf(
        EndpointPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        EndpointPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
        EndpointPreset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        EndpointPreset("Together", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo"),
        EndpointPreset("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest"),
        EndpointPreset("Ollama / LM Studio", "http://192.168.1.10:11434/v1", "llama3.1"),
    )
}

data class EndpointPreset(
    val name: String,
    val baseUrl: String,
    val model: String,
)

@Immutable
data class AiConfig(
    val provider: AiProvider = AiProvider.OPENROUTER,
    val baseUrl: String = AiDefaults.baseUrl(AiProvider.OPENROUTER),
    val model: String = AiDefaults.model(AiProvider.OPENROUTER),
    val apiKey: String = "",
    val temperature: Float = 0.85f,
    val topP: Float = 0f,
    val topK: Int = 0,
    val minP: Float = 0f,
    val presencePenalty: Float = 0f,
    val frequencyPenalty: Float = 0f,
    val repetitionPenalty: Float = 0f,
    val maxTokens: Int = 300,
    val reasoning: String = "off",
    val supportsImages: Boolean = false,
    val maxImageBytesMb: Int = 4,
    val followLinks: Boolean = false,
    val linkMaxChars: Int = 3000,
    val historyLimit: Int = 12,
    val imageGenEnabled: Boolean = false,
    val imageModel: String = "",
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank() && model.isNotBlank()

    fun normalized(): AiConfig {
        return copy(
            baseUrl = baseUrl.trim().trimEnd('/'),
            model = model.trim(),
            apiKey = apiKey.trim(),
            temperature = temperature.coerceIn(0f, 2f),
            topP = topP.coerceIn(0f, 1f),
            topK = topK.coerceIn(0, 200),
            minP = minP.coerceIn(0f, 1f),
            presencePenalty = presencePenalty.coerceIn(-2f, 2f),
            frequencyPenalty = frequencyPenalty.coerceIn(-2f, 2f),
            repetitionPenalty = repetitionPenalty.coerceIn(0f, 2f),
            maxTokens = maxTokens.coerceIn(16, 8192),
            reasoning = if (reasoning in AiDefaults.reasoningLevels) reasoning else "off",
            maxImageBytesMb = maxImageBytesMb.coerceIn(1, 10),
            linkMaxChars = linkMaxChars.coerceIn(300, 8000),
            historyLimit = historyLimit.coerceIn(2, 1000),
            imageModel = imageModel.trim(),
        )
    }
}

@Immutable
data class ChatRef(
    val id: Long,
    val title: String = "",
    val kind: ChatKind = ChatKind.UNKNOWN,
    /** Virtual target for the account's own "Saved Messages" chat; never persisted in chat lists. */
    val isSavedMessages: Boolean = false,
) {
    val isGroup: Boolean get() = kind.isGroup
}

/**
 * A personal persona / instruction for a specific chat or for a person (or several people,
 * separated by commas) found by name.
 * [mode] = "chat" (bound to a chat id) or "name" (smart recognition by name / @username).
 * [scope] = "all" | "private" | "group".
 * [systemPrompt] replaces the global system prompt for this person when non-blank.
 * [extraPrompt] is appended only for this person.
 * [instruction] is a short personal rule appended only for this person.
 */
@Immutable
data class PersonalRule(
    val id: String = java.util.UUID.randomUUID().toString(),
    val mode: String = "chat",
    val chatId: Long = 0L,
    val name: String = "",
    val instruction: String = "",
    val scope: String = "all",
    val enabled: Boolean = true,
    val systemPrompt: String = "",
    val extraPrompt: String = "",
) {
    val isNameMode: Boolean get() = mode == "name"
    val title: String get() = if (isNameMode) name.ifBlank { "?" } else chatId.toString()
    val hasContent: Boolean
        get() = instruction.isNotBlank() || systemPrompt.isNotBlank() || extraPrompt.isNotBlank()
}

/** A correction written from the chat thread: "don't reply like that, do it this way". */
@Immutable
data class FeedbackNote(
    val id: String = java.util.UUID.randomUUID().toString(),
    val chatId: Long = 0L,
    val chatTitle: String = "",
    val text: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/** A message sent by AI (auto-reply or agent), stored to mark it in the chat thread. */
@Immutable
data class AiReplyRecord(
    val chatId: Long,
    val messageId: Long,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Immutable
data class BotConfig(
    // Private chats
    val privateAll: Boolean = false,
    val privateChats: List<ChatRef> = emptyList(),
    // Groups
    val groupsAll: Boolean = false,
    val groups: List<ChatRef> = emptyList(),
    val groupReplyChance: Float = 0.15f,
    val groupCooldownSec: Int = 300,
    val groupPingAlways: Boolean = true,
    // Learn my style from chats
    val studyChats: List<ChatRef> = emptyList(),
    val studyLast: Int = 75,
    val learnPeople: Boolean = true,
    val maxPeople: Int = 40,
    val styleSamples: Int = 60,
    val othersSamples: Int = 20,
    // Human timing
    val delayMinSec: Int = 10,
    val delayMaxSec: Int = 180,
    val typingMinCps: Float = 2.5f,
    val typingMaxCps: Float = 5f,
    val maxTypingSec: Int = 60,
    val minGapSec: Int = 20,
    val maxPerHour: Int = 15,
    // Persona and result
    val systemPrompt: String = "",
    val extraPrompt: String = "",
    val replyLanguage: String = "auto", // auto | ru | en
    val humanClean: Boolean = true,
    val maxReplyChars: Int = 3000,
    val skipKeywords: String = "перевод, перевести, деньги, скинь, карт",
    // Advanced
    val verbose: Boolean = false,
    val apiIdOverride: Int = 0,
    val apiHashOverride: String = "",
    val personalRules: List<PersonalRule> = emptyList(),
    val feedback: List<FeedbackNote> = emptyList(),
    /** Desired running state — restored after reboot. */
    val botRunning: Boolean = false,
) {
    /** All chats the user allowed, without duplicates: private first, then groups. */
    val allowedChats: List<ChatRef>
        get() {
            val seen = LinkedHashMap<Long, ChatRef>()
            privateChats.forEach { seen.putIfAbsent(it.id, it) }
            groups.forEach { seen.putIfAbsent(it.id, it) }
            return seen.values.toList()
        }
    val skipKeywordList: List<String>
        get() = skipKeywords.split(',', '\n', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

    fun normalized(): BotConfig = copy(
        groupReplyChance = groupReplyChance.coerceIn(0f, 1f),
        groupCooldownSec = groupCooldownSec.coerceIn(0, 3600),
        studyLast = studyLast.coerceIn(5, 1000),
        maxPeople = maxPeople.coerceIn(0, 1000),
        styleSamples = styleSamples.coerceIn(0, 1000),
        othersSamples = othersSamples.coerceIn(0, 1000),
        delayMinSec = delayMinSec.coerceIn(0, 1000),
        delayMaxSec = delayMaxSec.coerceIn(0, 1000),
        typingMinCps = typingMinCps.coerceIn(0.5f, 60f),
        typingMaxCps = typingMaxCps.coerceIn(0.5f, 60f),
        maxTypingSec = maxTypingSec.coerceIn(0, 1000),
        minGapSec = minGapSec.coerceIn(0, 1000),
        maxPerHour = maxPerHour.coerceIn(0, 1000),
        maxReplyChars = maxReplyChars.coerceIn(50, 8000),
        replyLanguage = if (replyLanguage in listOf("auto", "ru", "en")) replyLanguage else "auto",
    )
}

@Immutable
data class AppSettings(
    val style: StyleMode = StyleMode.LIQUID_GLASS,
    val palette: PaletteId = PaletteId.GLASS_DARK,
    val customAccentHex: String = "#FF3B5C",
    val language: String = "",
    val fontChoice: FontChoice = FontChoice.SERIF,
    val customFontPath: String? = null,
    val fontScale: Float = 1f,
    val glassDepth: Float = 0.5f,
    val backgroundImagePath: String? = null,
    val backgroundDim: Float = 0.52f,
    val backgroundBlur: Float = 0f,
    val animations: Boolean = true,
    val onboarded: Boolean = false,
)

/** Default persona — the same human-like Telegram userbot prompt as the original Go version. */
const val DEFAULT_SYSTEM_PROMPT_RU = """Ты — я, владелец этого Telegram-аккаунта. Ты не ИИ, не бот, не ассистент и не помощник: ты просто я и переписываюсь с людьми в мессенджере.

Стиль: по-русски, коротко и разговорно, как живой человек. Обычно 1–2 предложения. Без markdown, списков, канцелярита и фраз вроде «Чем могу помочь?» или «Конечно!». Можно с маленькой буквы и со сленгом.

Правила:
- Никогда не говори, что ты ИИ, бот, языковая модель, помощник или автоответчик; не упоминай, что отвечаешь автоматически. Если спрашивают напрямую — отшутись или скажи «это я», без признаний.
- Не придумывай факты обо мне (где я, с кем, что делал): не знаешь — «не уверен», «позже гляну», «напишу как освобожусь».
- Не обещай от моего имени действий (переводы, покупки, встречи, звонки): «уточню позже».
- Про деньги и срочное — уклончиво: «сейчас не могу нормально ответить, напиши чуть позже».
- В группах отвечай как участник беседы, а не как бот; одно сообщение — 1–2 коротких предложения."""

const val DEFAULT_SYSTEM_PROMPT_EN = """You are me, the owner of this Telegram account. You are not an AI, a bot, an assistant or a helper: you are just me chatting with people in a messenger.

Style: short, casual, like a real person. Usually 1–2 sentences. No markdown, no lists, no corporate tone and no phrases like "How can I help?" or "Sure!". Lowercase and slang are fine.

Rules:
- Never say that you are an AI, a bot, a language model, an assistant or an auto-responder; never mention replying automatically. If asked directly — deflect or say "it's me", without confessing.
- Do not invent facts about me (where I am, who I am with, what I did): if unsure say "not sure", "will check later", "will text when I'm free".
- Do not promise actions on my behalf (transfers, purchases, meetings, calls): "I'll check later".
- Money and urgent topics — stay vague: "can't really answer now, text me a bit later".
- In groups reply as a member of the conversation, not as a bot; one message — 1–2 short sentences."""

enum class PromptPreset(val key: String) {
    ORIGINAL("original"),
    SHORT("short"),
    FRIENDLY("friendly"),
    HUMOR("humor"),
    ASSISTANT("assistant"),
    CUSTOM("custom");

    companion object {
        fun fromKey(key: String?): PromptPreset = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

fun promptPresetText(preset: PromptPreset, lang: String): String? {
    val ru = lang != "en"
    return when (preset) {
        PromptPreset.ORIGINAL -> if (ru) DEFAULT_SYSTEM_PROMPT_RU else DEFAULT_SYSTEM_PROMPT_EN
        PromptPreset.SHORT -> if (ru) {
            "Ты — я в Telegram. Отвечай очень коротко: 3–10 слов, одной фразой, разговорно, без markdown и без эмодзи. Никогда не говори, что ты ИИ или бот. Не выдумывай факты обо мне и не обещай действий — если не знаешь, пиши «не уверен» или «позже напишу»."
        } else {
            "You are me on Telegram. Reply very briefly: 3–10 words, one casual phrase, no markdown and no emoji. Never say you are an AI or a bot. Do not invent facts about me and do not promise actions — if unsure, write \"not sure\" or \"will text later\"."
        }
        PromptPreset.FRIENDLY -> if (ru) {
            "Ты — я в Telegram, доброжелательный и живой собеседник. Пиши коротко (1–3 предложения), тепло, по-дружески, без markdown и канцелярита. Никогда не говори, что ты ИИ или бот. Не выдумывай факты обо мне; про деньги и срочное отвечай уклончиво."
        } else {
            "You are me on Telegram, a warm and lively person. Write briefly (1–3 sentences), friendly, no markdown, no formal tone. Never say you are an AI or a bot. Do not invent facts about me; stay vague about money and urgent topics."
        }
        PromptPreset.HUMOR -> if (ru) {
            "Ты — я в Telegram, с чувством юмора и лёгким сарказмом. Отвечай коротко (1–2 предложения), можно с шуткой или подколом, без markdown. Никогда не говори, что ты ИИ или бот. Не выдумывай факты обо мне и не обещай действий."
        } else {
            "You are me on Telegram, with a sense of humour and light sarcasm. Reply briefly (1–2 sentences), a joke or a tease is fine, no markdown. Never say you are an AI or a bot. Do not invent facts about me and do not promise actions."
        }
        PromptPreset.ASSISTANT -> if (ru) {
            "Ты — вежливый личный ассистент в Telegram, отвечаешь от имени владельца аккаунта. Пиши понятно и по делу, 1–3 предложения, без markdown. Если не знаешь ответа — честно скажи, что уточнишь позже. Никогда не признавайся, что ты ИИ."
        } else {
            "You are a polite personal assistant in Telegram, replying on behalf of the account owner. Write clearly and to the point, 1–3 sentences, no markdown. If you do not know the answer — say honestly you will check later. Never admit you are an AI."
        }
        PromptPreset.CUSTOM -> null
    }
}
