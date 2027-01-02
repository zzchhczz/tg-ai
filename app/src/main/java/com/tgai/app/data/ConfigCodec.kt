package com.tgai.app.data

import org.json.JSONArray
import org.json.JSONObject

/** JSON (de)serialization for all persisted config. Pure Kotlin/org.json, unit-testable on JVM. */
object ConfigCodec {

    // ------------------------------------------------------------ AppSettings

    fun settingsToJson(s: AppSettings): JSONObject = JSONObject()
        .put("style", s.style.key)
        .put("palette", s.palette.key)
        .put("customAccentHex", s.customAccentHex)
        .put("language", s.language)
        .put("fontChoice", s.fontChoice.key)
        .put("customFontPath", s.customFontPath ?: JSONObject.NULL)
        .put("fontScale", s.fontScale.toDouble())
        .put("glassDepth", s.glassDepth.toDouble())
        .put("backgroundImagePath", s.backgroundImagePath ?: JSONObject.NULL)
        .put("backgroundDim", s.backgroundDim.toDouble())
        .put("backgroundBlur", s.backgroundBlur.toDouble())
        .put("animations", s.animations)
        .put("onboarded", s.onboarded)

    fun settingsFromJson(raw: String?): AppSettings? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val d = AppSettings()
            AppSettings(
                style = StyleMode.fromKey(o.optString("style", d.style.key)),
                palette = PaletteId.fromKey(o.optString("palette", d.palette.key)),
                customAccentHex = o.optString("customAccentHex", d.customAccentHex),
                language = o.optString("language", d.language),
                fontChoice = FontChoice.fromKey(o.optString("fontChoice", d.fontChoice.key)),
                customFontPath = o.optString("customFontPath", "").takeIf { it.isNotBlank() },
                fontScale = o.optDouble("fontScale", d.fontScale.toDouble()).toFloat().coerceIn(0.85f, 1.2f),
                glassDepth = o.optDouble("glassDepth", d.glassDepth.toDouble()).toFloat().coerceIn(0f, 1f),
                backgroundImagePath = o.optString("backgroundImagePath", "").takeIf { it.isNotBlank() },
                backgroundDim = o.optDouble("backgroundDim", d.backgroundDim.toDouble()).toFloat().coerceIn(0.15f, 0.85f),
                backgroundBlur = o.optDouble("backgroundBlur", d.backgroundBlur.toDouble()).toFloat().coerceIn(0f, 40f),
                animations = o.optBoolean("animations", d.animations),
                onboarded = o.optBoolean("onboarded", false),
            )
        }.getOrNull()
    }

    // ---------------------------------------------------------------- AiConfig

    fun aiToJson(a: AiConfig): JSONObject = JSONObject()
        .put("provider", a.provider.key)
        .put("baseUrl", a.baseUrl)
        .put("model", a.model)
        .put("apiKey", a.apiKey)
        .put("temperature", a.temperature.toDouble())
        .put("topP", a.topP.toDouble())
        .put("topK", a.topK)
        .put("minP", a.minP.toDouble())
        .put("presencePenalty", a.presencePenalty.toDouble())
        .put("frequencyPenalty", a.frequencyPenalty.toDouble())
        .put("repetitionPenalty", a.repetitionPenalty.toDouble())
        .put("maxTokens", a.maxTokens)
        .put("reasoning", a.reasoning)
        .put("supportsImages", a.supportsImages)
        .put("maxImageBytesMb", a.maxImageBytesMb)
        .put("followLinks", a.followLinks)
        .put("linkMaxChars", a.linkMaxChars)
        .put("historyLimit", a.historyLimit)
        .put("imageGenEnabled", a.imageGenEnabled)
        .put("imageModel", a.imageModel)

    fun aiFromJson(raw: String?): AiConfig? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val d = AiConfig()
            val provider = AiProvider.fromKey(o.optString("provider", d.provider.key))
            AiConfig(
                provider = provider,
                baseUrl = o.optString("baseUrl", AiDefaults.baseUrl(provider)),
                model = o.optString("model", AiDefaults.model(provider)),
                apiKey = o.optString("apiKey", ""),
                temperature = o.optDouble("temperature", d.temperature.toDouble()).toFloat(),
                topP = o.optDouble("topP", d.topP.toDouble()).toFloat(),
                topK = o.optInt("topK", d.topK),
                minP = o.optDouble("minP", d.minP.toDouble()).toFloat(),
                presencePenalty = o.optDouble("presencePenalty", d.presencePenalty.toDouble()).toFloat(),
                frequencyPenalty = o.optDouble("frequencyPenalty", d.frequencyPenalty.toDouble()).toFloat(),
                repetitionPenalty = o.optDouble("repetitionPenalty", d.repetitionPenalty.toDouble()).toFloat(),
                maxTokens = o.optInt("maxTokens", d.maxTokens),
                reasoning = o.optString("reasoning", d.reasoning),
                supportsImages = o.optBoolean("supportsImages", d.supportsImages),
                maxImageBytesMb = o.optInt("maxImageBytesMb", d.maxImageBytesMb),
                followLinks = o.optBoolean("followLinks", d.followLinks),
                linkMaxChars = o.optInt("linkMaxChars", d.linkMaxChars),
                historyLimit = o.optInt("historyLimit", d.historyLimit),
                imageGenEnabled = o.optBoolean("imageGenEnabled", d.imageGenEnabled),
                imageModel = o.optString("imageModel", ""),
            ).normalized()
        }.getOrNull()
    }

    // --------------------------------------------------------------- BotConfig

    private fun chatsToJson(list: List<ChatRef>): JSONArray {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("title", c.title)
                    .put("kind", c.kind.key),
            )
        }
        return arr
    }

    private fun chatsFromJson(arr: JSONArray?): List<ChatRef> {
        if (arr == null) return emptyList()
        val out = ArrayList<ChatRef>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            if (id == 0L) continue
            out.add(
                ChatRef(
                    id = id,
                    title = o.optString("title", ""),
                    kind = ChatKind.fromKey(o.optString("kind", null)),
                ),
            )
        }
        return out
    }

    private fun personalRulesToJson(list: List<PersonalRule>): JSONArray {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("mode", r.mode)
                    .put("chatId", r.chatId)
                    .put("name", r.name)
                    .put("instruction", r.instruction)
                    .put("scope", r.scope)
                    .put("enabled", r.enabled)
                    .put("systemPrompt", r.systemPrompt)
                    .put("extraPrompt", r.extraPrompt),
            )
        }
        return arr
    }

    private fun personalRulesFromJson(arr: JSONArray?): List<PersonalRule> {
        if (arr == null) return emptyList()
        val out = ArrayList<PersonalRule>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val instruction = o.optString("instruction", "")
            val systemPrompt = o.optString("systemPrompt", "")
            val extraPrompt = o.optString("extraPrompt", "")
            if (instruction.isBlank() && systemPrompt.isBlank() && extraPrompt.isBlank()) continue
            val mode = if (o.optString("mode", "chat") == "name") "name" else "chat"
            val scope = o.optString("scope", "all").let { if (it in listOf("all", "private", "group")) it else "all" }
            out.add(
                PersonalRule(
                    id = o.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() },
                    mode = mode,
                    chatId = o.optLong("chatId", 0L),
                    name = o.optString("name", ""),
                    instruction = instruction.trim(),
                    scope = scope,
                    enabled = o.optBoolean("enabled", true),
                    systemPrompt = systemPrompt.trim(),
                    extraPrompt = extraPrompt.trim(),
                ),
            )
        }
        return out
    }

    private fun feedbackToJson(list: List<FeedbackNote>): JSONArray {
        val arr = JSONArray()
        list.forEach { f ->
            arr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("chatId", f.chatId)
                    .put("chatTitle", f.chatTitle)
                    .put("text", f.text)
                    .put("createdAt", f.createdAt),
            )
        }
        return arr
    }

    private fun feedbackFromJson(arr: JSONArray?): List<FeedbackNote> {
        if (arr == null) return emptyList()
        val out = ArrayList<FeedbackNote>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text", "")
            if (text.isBlank()) continue
            out.add(
                FeedbackNote(
                    id = o.optString("id", "").ifBlank { java.util.UUID.randomUUID().toString() },
                    chatId = o.optLong("chatId", 0L),
                    chatTitle = o.optString("chatTitle", ""),
                    text = text.trim(),
                    createdAt = o.optLong("createdAt", 0L),
                ),
            )
        }
        return out
    }

    fun botToJson(b: BotConfig): JSONObject = JSONObject()
        .put("privateAll", b.privateAll)
        .put("privateChats", chatsToJson(b.privateChats))
        .put("groupsAll", b.groupsAll)
        .put("groups", chatsToJson(b.groups))
        .put("groupReplyChance", b.groupReplyChance.toDouble())
        .put("groupCooldownSec", b.groupCooldownSec)
        .put("groupPingAlways", b.groupPingAlways)
        .put("studyChats", chatsToJson(b.studyChats))
        .put("studyLast", b.studyLast)
        .put("learnPeople", b.learnPeople)
        .put("maxPeople", b.maxPeople)
        .put("styleSamples", b.styleSamples)
        .put("othersSamples", b.othersSamples)
        .put("delayMinSec", b.delayMinSec)
        .put("delayMaxSec", b.delayMaxSec)
        .put("typingMinCps", b.typingMinCps.toDouble())
        .put("typingMaxCps", b.typingMaxCps.toDouble())
        .put("maxTypingSec", b.maxTypingSec)
        .put("minGapSec", b.minGapSec)
        .put("maxPerHour", b.maxPerHour)
        .put("systemPrompt", b.systemPrompt)
        .put("extraPrompt", b.extraPrompt)
        .put("replyLanguage", b.replyLanguage)
        .put("humanClean", b.humanClean)
        .put("maxReplyChars", b.maxReplyChars)
        .put("skipKeywords", b.skipKeywords)
        .put("verbose", b.verbose)
        .put("apiIdOverride", b.apiIdOverride)
        .put("apiHashOverride", b.apiHashOverride)
        .put("personalRules", personalRulesToJson(b.personalRules))
        .put("feedback", feedbackToJson(b.feedback))
        .put("botRunning", b.botRunning)

    fun botFromJson(raw: String?): BotConfig? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val d = BotConfig()
            BotConfig(
                privateAll = o.optBoolean("privateAll", d.privateAll),
                privateChats = chatsFromJson(o.optJSONArray("privateChats")),
                groupsAll = o.optBoolean("groupsAll", d.groupsAll),
                groups = chatsFromJson(o.optJSONArray("groups")),
                groupReplyChance = o.optDouble("groupReplyChance", d.groupReplyChance.toDouble()).toFloat(),
                groupCooldownSec = o.optInt("groupCooldownSec", d.groupCooldownSec),
                groupPingAlways = o.optBoolean("groupPingAlways", d.groupPingAlways),
                studyChats = chatsFromJson(o.optJSONArray("studyChats")),
                studyLast = o.optInt("studyLast", d.studyLast),
                learnPeople = o.optBoolean("learnPeople", d.learnPeople),
                maxPeople = o.optInt("maxPeople", d.maxPeople),
                styleSamples = o.optInt("styleSamples", d.styleSamples),
                othersSamples = o.optInt("othersSamples", d.othersSamples),
                delayMinSec = o.optInt("delayMinSec", d.delayMinSec),
                delayMaxSec = o.optInt("delayMaxSec", d.delayMaxSec),
                typingMinCps = o.optDouble("typingMinCps", d.typingMinCps.toDouble()).toFloat(),
                typingMaxCps = o.optDouble("typingMaxCps", d.typingMaxCps.toDouble()).toFloat(),
                maxTypingSec = o.optInt("maxTypingSec", d.maxTypingSec),
                minGapSec = o.optInt("minGapSec", d.minGapSec),
                maxPerHour = o.optInt("maxPerHour", d.maxPerHour),
                systemPrompt = o.optString("systemPrompt", ""),
                extraPrompt = o.optString("extraPrompt", ""),
                replyLanguage = o.optString("replyLanguage", d.replyLanguage),
                humanClean = o.optBoolean("humanClean", d.humanClean),
                maxReplyChars = o.optInt("maxReplyChars", d.maxReplyChars),
                skipKeywords = o.optString("skipKeywords", d.skipKeywords),
                verbose = o.optBoolean("verbose", d.verbose),
                apiIdOverride = o.optInt("apiIdOverride", d.apiIdOverride),
                apiHashOverride = o.optString("apiHashOverride", d.apiHashOverride),
                personalRules = personalRulesFromJson(o.optJSONArray("personalRules")),
                feedback = feedbackFromJson(o.optJSONArray("feedback")),
                botRunning = o.optBoolean("botRunning", d.botRunning),
            ).normalized()
        }.getOrNull()
    }
}
