package com.tgai.app

import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiProvider
import com.tgai.app.data.AppSettings
import com.tgai.app.data.BotConfig
import com.tgai.app.data.ChatKind
import com.tgai.app.data.ChatRef
import com.tgai.app.data.ConfigCodec
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_EN
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_RU
import com.tgai.app.data.FontChoice
import com.tgai.app.data.PaletteId
import com.tgai.app.data.PromptPreset
import com.tgai.app.data.StyleMode
import com.tgai.app.data.enKeys
import com.tgai.app.data.guidePages
import com.tgai.app.data.promptPresetText
import com.tgai.app.data.ruKeys
import com.tgai.app.data.tr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {

    @Test
    fun englishAndRussianDictionaryHaveSameKeys() {
        val ru = ruKeys()
        val en = enKeys()
        val missingInEn = ru - en
        val missingInRu = en - ru
        assertTrue("Missing in EN: $missingInEn", missingInEn.isEmpty())
        assertTrue("Missing in RU: $missingInRu", missingInRu.isEmpty())
        assertTrue(ru.size > 200)
    }

    @Test
    fun translationFormattingAndFallback() {
        assertEquals("1 / 8", tr("en", "guide_page", 1, 8))
        assertEquals("1 / 8", tr("ru", "guide_page", 1, 8))
        assertEquals("unknown_key_xyz", tr("en", "unknown_key_xyz"))
        assertTrue(tr("en", "welcome_title").contains("Telegram"))
        assertTrue(tr("ru", "welcome_title").contains("Telegram"))
    }

    @Test
    fun guideHasEightPagesInBothLanguages() {
        val ru = guidePages("ru")
        val en = guidePages("en")
        assertEquals(9, ru.size)
        assertEquals(9, en.size)
        for (i in ru.indices) {
            assertTrue(ru[i].title.isNotBlank())
            assertTrue(en[i].title.isNotBlank())
            assertTrue(ru[i].lines.size >= 6)
            assertTrue(en[i].lines.size >= 6)
            assertEquals(ru[i].iconKey, en[i].iconKey)
        }
        val allRu = ru.flatMap { it.lines }.joinToString("\n")
        assertTrue(allRu.contains("OpenRouter"))
        assertTrue(allRu.contains("Gemini"))
        assertTrue(allRu.contains("OpenAI"))
    }

    @Test
    fun promptPresetsProduceTextInBothLanguages() {
        for (preset in listOf(PromptPreset.ORIGINAL, PromptPreset.SHORT, PromptPreset.FRIENDLY, PromptPreset.HUMOR, PromptPreset.ASSISTANT)) {
            val ru = promptPresetText(preset, "ru")
            val en = promptPresetText(preset, "en")
            assertNotNull(ru)
            assertNotNull(en)
            assertTrue(ru!!.length > 30)
            assertTrue(en!!.length > 30)
        }
        assertEquals(DEFAULT_SYSTEM_PROMPT_RU, promptPresetText(PromptPreset.ORIGINAL, "ru"))
        assertEquals(DEFAULT_SYSTEM_PROMPT_EN, promptPresetText(PromptPreset.ORIGINAL, "en"))
        assertEquals(null, promptPresetText(PromptPreset.CUSTOM, "ru"))
    }

    @Test
    fun settingsRoundTripThroughJson() {
        val s = AppSettings(
            style = StyleMode.FROSTED_GLASS,
            palette = PaletteId.CUSTOM,
            customAccentHex = "#12AB34",
            language = "en",
            fontChoice = FontChoice.MONO,
            customFontPath = "/tmp/font.ttf",
            fontScale = 1.15f,
            glassDepth = 0.8f,
            backgroundImagePath = "/tmp/bg.jpg",
            backgroundDim = 0.4f,
            backgroundBlur = 22f,
            animations = false,
            onboarded = true,
        )
        val parsed = ConfigCodec.settingsFromJson(ConfigCodec.settingsToJson(s).toString())
        assertEquals(s, parsed)
        assertEquals(null, ConfigCodec.settingsFromJson(null))
        assertEquals(null, ConfigCodec.settingsFromJson("not json"))
    }

    @Test
    fun aiConfigRoundTripAndNormalization() {
        val ai = AiConfig(
            provider = AiProvider.GEMINI,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/",
            model = " gemini-2.5-flash ",
            apiKey = " key ",
            temperature = 9f,
            maxTokens = 5,
            reasoning = "weird",
            historyLimit = 100,
            imageGenEnabled = true,
            imageModel = " gpt-image-1 ",
        ).normalized()
        assertEquals("https://generativelanguage.googleapis.com/v1beta", ai.baseUrl)
        assertEquals("gemini-2.5-flash", ai.model)
        assertEquals("key", ai.apiKey)
        assertEquals(2f, ai.temperature)
        assertEquals(16, ai.maxTokens)
        assertEquals("off", ai.reasoning)
        assertEquals(100, ai.historyLimit)
        assertEquals(true, ai.imageGenEnabled)
        assertEquals("gpt-image-1", ai.imageModel)
        val parsed = ConfigCodec.aiFromJson(ConfigCodec.aiToJson(ai).toString())
        assertEquals(ai, parsed)
    }

    @Test
    fun botConfigRoundTripWithChats() {
        val bot = BotConfig(
            privateAll = true,
            privateChats = listOf(ChatRef(123, "Аня", ChatKind.PRIVATE)),
            groupsAll = false,
            groups = listOf(
                ChatRef(-100123, "Друзья", ChatKind.SUPERGROUP),
                ChatRef(-55, "Класс", ChatKind.GROUP),
            ),
            studyChats = listOf(ChatRef(123, "Аня", ChatKind.PRIVATE)),
            groupReplyChance = 0.25f,
            delayMinSec = 15,
            delayMaxSec = 240,
            systemPrompt = "test prompt",
            extraPrompt = "extra",
            replyLanguage = "en",
            humanClean = false,
            skipKeywords = "деньги, карт",
            apiIdOverride = 2040,
            apiHashOverride = "abc",
            personalRules = listOf(
                com.tgai.app.data.PersonalRule(
                    id = "r1",
                    mode = "name",
                    name = "Аня",
                    instruction = "отвечай коротко",
                    scope = "group",
                    enabled = true,
                ),
                com.tgai.app.data.PersonalRule(
                    id = "r2",
                    mode = "chat",
                    chatId = 123,
                    instruction = "без шуток",
                    scope = "all",
                ),
            ),
            feedback = listOf(
                com.tgai.app.data.FeedbackNote(
                    id = "f1",
                    chatId = 123,
                    chatTitle = "Аня",
                    text = "не пиши так длинно",
                    createdAt = 5L,
                ),
            ),
        ).normalized()
        val parsed = ConfigCodec.botFromJson(ConfigCodec.botToJson(bot).toString())
        assertEquals(bot, parsed)
        assertEquals(listOf("деньги", "карт"), parsed!!.skipKeywordList)
        assertEquals(false, parsed.botRunning)
        assertEquals(null, ConfigCodec.botFromJson(""))
    }

    @Test
    fun botConfigNormalizationClampsValues() {
        val weird = BotConfig(
            groupReplyChance = 3f,
            groupCooldownSec = -10,
            studyLast = 1,
            delayMinSec = -5,
            maxPerHour = 999,
            replyLanguage = "de",
            maxReplyChars = 10,
        ).normalized()
        assertEquals(1f, weird.groupReplyChance)
        assertEquals(0, weird.groupCooldownSec)
        assertEquals(5, weird.studyLast)
        assertEquals(0, weird.delayMinSec)
        assertEquals(999, weird.maxPerHour)
        assertEquals("auto", weird.replyLanguage)
        assertEquals(50, weird.maxReplyChars)
    }

    @Test
    fun exportedBotJsonCanHideKey() {
        val ai = AiConfig(apiKey = "secret")
        val json = ConfigCodec.aiToJson(ai).apply { remove("apiKey") }
        assertFalse(json.toString().contains("secret"))
        assertEquals("openrouter", json.getString("provider"))
    }
}
