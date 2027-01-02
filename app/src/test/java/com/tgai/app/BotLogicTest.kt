package com.tgai.app

import com.tgai.app.ai.LinkReader
import com.tgai.app.data.AiConfig
import com.tgai.app.data.BotConfig
import com.tgai.app.data.ChatRef
import com.tgai.app.telegram.BotLogic
import com.tgai.app.telegram.ChatTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class BotLogicTest {

    @Test
    fun sanitizeReplyStripsMarkdownAndCollapsesWhitespace() {
        val raw = "  **Привет**\n\n  `мир`  __*ок*__  "
        val out = BotLogic.sanitizeReply(raw, 3000, humanClean = true)
        assertEquals("Привет мир ок", out)
    }

    @Test
    fun sanitizeReplyKeepsFormattingWhenHumanCleanOff() {
        val raw = "**bold**\n\nline 2"
        val out = BotLogic.sanitizeReply(raw, 3000, humanClean = false)
        assertEquals("**bold**\n\nline 2", out)
    }

    @Test
    fun sanitizeReplyTruncatesWithEllipsis() {
        val out = BotLogic.sanitizeReply("abcdefghij", 5, humanClean = true)
        assertEquals("abcde…", out)
    }

    @Test
    fun skipKeywordsAreCaseInsensitive() {
        assertTrue(BotLogic.isSkipKeyword("Скинь ДЕНЬГИ пожалуйста", listOf("деньги", "скинь")))
        assertFalse(BotLogic.isSkipKeyword("привет, как дела", listOf("деньги", "перевод")))
        assertFalse(BotLogic.isSkipKeyword("anything", emptyList()))
    }

    @Test
    fun mentionCheck() {
        assertTrue(BotLogic.isMention("эй @Durov глянь", "durov"))
        assertFalse(BotLogic.isMention("эй duров", "durov"))
        assertFalse(BotLogic.isMention("эй @durov", ""))
    }

    @Test
    fun randomDelayStaysWithinBounds() {
        val rng = Random(42)
        repeat(50) {
            val ms = BotLogic.randomDelayMs(10, 20, rng)
            assertTrue(ms in 10_000L..20_000L)
        }
        assertEquals(5000L, BotLogic.randomDelayMs(5, 5, rng))
        val swapped = BotLogic.randomDelayMs(8, 5, rng)
        assertTrue(swapped in 5_000L..8_000L)
        assertEquals(0L, BotLogic.randomDelayMs(0, 0, rng))
    }

    @Test
    fun typingDurationIsClamped() {
        // 5 chars at 5 cps = 1s -> at least 1 second
        assertEquals(1000L, BotLogic.typingDurationMs(5, 5f, 60))
        // 1000 chars at 2.5 cps = 400s -> capped to maxTyping
        assertEquals(60_000L, BotLogic.typingDurationMs(1000, 2.5f, 60))
        // maxTypingSec <= 0 means instant reply, no typing time
        assertEquals(0L, BotLogic.typingDurationMs(1000, 2.5f, 0))
    }

    @Test
    fun trimHistoryKeepsTail() {
        val list = (1..10).map { ChatTurn(if (it % 2 == 0) "assistant" else "user", "m$it") }
        val trimmed = BotLogic.trimHistory(list, 3)
        assertEquals(listOf("m8", "m9", "m10"), trimmed.map { it.text })
        assertEquals(list, BotLogic.trimHistory(list, 0))
    }

    @Test
    fun learnedBlockRespectsCountsAndPeopleToggle() {
        val block = BotLogic.learnedBlock(
            styleSamples = listOf("s1", "s2", "s3"),
            othersSamples = listOf("Аня: o1", "Аня: o2"),
            people = listOf("Аня (id 1, @anya)", "Борис (id 2)"),
            learnPeople = true,
            maxPeople = 1,
            maxStyle = 2,
            maxOthers = 1,
            lang = "ru",
        )
        assertTrue(block.contains("s2"))
        assertTrue(block.contains("s3"))
        assertFalse(block.contains("«s1»"))
        assertTrue(block.contains("o2"))
        assertFalse(block.contains("o1"))
        assertTrue(block.contains("Аня"))
        assertFalse(block.contains("Борис"))
        val withoutPeople = BotLogic.learnedBlock(
            emptyList(), emptyList(), listOf("X"), learnPeople = false, 10, 10, 10, "en",
        )
        assertEquals("", withoutPeople)
    }

    @Test
    fun systemPromptFallsBackToBuiltInAndAppendsParts() {
        val built = BotLogic.buildSystemPrompt(
            basePrompt = "",
            learnedBlock = "[block]",
            extraPrompt = "extra rule",
            replyLanguage = "en",
            lang = "ru",
        )
        assertTrue(built.contains("You are me"))
        assertTrue(built.contains("[block]"))
        assertTrue(built.contains("extra rule"))
        assertTrue(built.endsWith("[Reply in English.]"))
        val custom = BotLogic.buildSystemPrompt("Persona", "", "", "auto", "ru")
        assertEquals("Persona", custom)
    }

    @Test
    fun setupChecklistDetectsMissingSteps() {
        val noKey = BotLogic.missingSetup(AiConfig(apiKey = ""), true)
        assertEquals(listOf("ai"), noKey)
        val badAll = BotLogic.missingSetup(AiConfig(apiKey = "k"), false)
        assertEquals(listOf("telegram"), badAll)
        val ok = BotLogic.missingSetup(AiConfig(apiKey = "k"), true)
        assertTrue(ok.isEmpty())
    }

    @Test
    fun allowedChatCountRespectsAllToggles() {
        val base = BotConfig()
        assertEquals(0, BotLogic.allowedChatCount(base))
        val withOne = base.copy(privateChats = listOf(ChatRef(1, "A")))
        assertEquals(1, BotLogic.allowedChatCount(withOne))
        val all = base.copy(privateAll = true, groupsAll = true)
        assertEquals(2, BotLogic.allowedChatCount(all))
    }

    @Test
    fun linkReaderExtractsAndCleansHtml() {
        val urls = LinkReader.extractUrls("смотри https://example.com/a?b=1 и http://test.org/x. Ещё https://three.io 1234567890")
        assertEquals(3, urls.size)
        assertEquals("https://example.com/a?b=1", urls[0])
        assertEquals("http://test.org/x", urls[1])
        val text = LinkReader.htmlToText(
            "<html><head><style>body{}</style><script>alert(1)</script></head><body><h1>Привет &amp; пока</h1><p>Текст</p></body></html>",
            1000,
        )
        assertEquals("Привет & пока Текст", text)
        val short = LinkReader.htmlToText("<p>abcdefgh</p>", 4)
        assertEquals("abcd…", short)
        assertTrue(LinkReader.buildLinkAttachment("https://x.y", "page", true).contains("https://x.y"))
    }

    @Test
    fun personalRulesMatchByChatNameAndScope() {
        val rules = listOf(
            com.tgai.app.data.PersonalRule(id = "1", mode = "chat", chatId = 100, instruction = "chat rule", scope = "all"),
            com.tgai.app.data.PersonalRule(id = "2", mode = "name", name = "Аня", instruction = "name rule", scope = "group"),
            com.tgai.app.data.PersonalRule(id = "3", mode = "name", name = "@maks", instruction = "private rule", scope = "private", enabled = false),
        )
        val inPrivateChat = BotLogic.applicableRules(rules, 100, false, "Аня", "Аня", "привет")
        assertTrue(inPrivateChat.any { it.id == "1" })
        assertFalse(inPrivateChat.any { it.id == "2" }) // group-only scope
        assertFalse(inPrivateChat.any { it.id == "3" }) // disabled

        val inGroup = BotLogic.applicableRules(rules, -500, true, "Друзья", "Аню", "как дела")
        assertTrue(inGroup.any { it.id == "2" }) // by name in group (declension)
        assertFalse(inGroup.any { it.id == "1" }) // other chat

        val noMatch = BotLogic.applicableRules(rules, -500, true, "Друзья", "Борис", "привет")
        assertTrue(noMatch.isEmpty())
    }

    @Test
    fun personalBlockIncludesInstructionsAndFeedback() {
        val rules = listOf(
            com.tgai.app.data.PersonalRule(id = "1", mode = "chat", chatId = 7, instruction = "говори с юмором"),
        )
        val feedback = listOf(
            com.tgai.app.data.FeedbackNote(id = "f1", chatId = 7, text = "не пиши длинно"),
            com.tgai.app.data.FeedbackNote(id = "f2", chatId = 8, text = "другое"),
        )
        val block = BotLogic.personalBlock(rules, feedback, 7, false, "Чат", "Имя", "текст", "ru")
        assertTrue(block.contains("говори с юмором"))
        assertTrue(block.contains("не пиши длинно"))
        assertFalse(block.contains("другое"))
        val empty = BotLogic.personalBlock(emptyList(), emptyList(), 7, false, "Чат", "Имя", "текст", "en")
        assertEquals("", empty)
    }

    @Test
    fun personalPersonaSupportsCustomSystemAndExtraPrompt() {
        val rules = listOf(
            com.tgai.app.data.PersonalRule(
                id = "p1",
                mode = "name",
                name = "Аня, @anya",
                instruction = "",
                systemPrompt = "Ты — мой старый друг, отвечай дерзко",
                extraPrompt = "говори про музыку и никогда про работу",
            ),
        )
        val applicable = BotLogic.applicableRules(rules, 1, false, "Чат", "Аня", "привет")
        assertEquals(1, applicable.size)
        assertEquals("Ты — мой старый друг, отвечай дерзко", BotLogic.systemPromptOverride(applicable))
        val block = BotLogic.personalBlockFor(applicable, emptyList(), 1, "ru")
        assertTrue(block.contains("говори про музыку"))
        val disabled = applicable.map { it.copy(enabled = false) }
        assertEquals(null, BotLogic.systemPromptOverride(disabled))
        val bySecondName = BotLogic.applicableRules(rules, 1, true, "Общий чат", "Иван", "@anya привет")
        assertEquals(1, bySecondName.size)
    }

    @Test
    fun imageTagExtractionAndInstruction() {
        val (clean, prompt) = BotLogic.extractImageTag("Держи!\n[IMAGE: a cute orange cat on a windowsill]")
        assertEquals("Держи!", clean)
        assertEquals("a cute orange cat on a windowsill", prompt)
        val (unchanged, none) = BotLogic.extractImageTag("просто текст")
        assertEquals("просто текст", unchanged)
        assertEquals(null, none)
        val sysRu = BotLogic.buildSystemPrompt("Persona", "", "", "auto", "ru", personalBlock = "rules", imageGen = true)
        assertTrue(sysRu.contains("rules"))
        assertTrue(sysRu.contains("[IMAGE:"))
        val sysEn = BotLogic.buildSystemPrompt("Persona", "", "", "auto", "en", imageGen = true)
        assertTrue(sysEn.contains("Image generation"))
    }
}
