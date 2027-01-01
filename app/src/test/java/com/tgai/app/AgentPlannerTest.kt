package com.tgai.app

import com.tgai.app.ai.AgentPlanner
import com.tgai.app.data.ChatKind
import com.tgai.app.data.ChatRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPlannerTest {

    private val contacts = listOf(
        ChatRef(101, "Аня", ChatKind.PRIVATE),
        ChatRef(102, "Максим Петров", ChatKind.PRIVATE),
        ChatRef(-500, "Рабочий чат", ChatKind.SUPERGROUP),
    )

    @Test
    fun fuzzyMatchHandlesCasesDiminutivesAndTypos() {
        assertEquals(101L, AgentPlanner.matchContact("Ане", contacts)?.id)
        assertEquals(101L, AgentPlanner.matchContact("аня", contacts)?.id)
        assertEquals(101L, AgentPlanner.matchContact("Аню", contacts)?.id)
        assertEquals(102L, AgentPlanner.matchContact("Макс", contacts)?.id)
        assertEquals(102L, AgentPlanner.matchContact("Максиму", contacts)?.id)
        assertEquals(102L, AgentPlanner.matchContact("Максm", contacts)?.id)
        assertEquals(101L, AgentPlanner.matchContact("101", contacts)?.id)
        assertEquals(null, AgentPlanner.matchContact("Вася", contacts))
        assertEquals(null, AgentPlanner.matchContact("", contacts))
    }

    @Test
    fun parsePlanResolvesIdsAndNamesAndReportsUnmatched() {
        val raw = """```json
[
  {"id":101,"name":"Аня","message":"привет, я опоздаю на 20 минут"},
  {"id":0,"name":"Максу","message":"встреча в 19:00"},
  {"id":999,"name":"Вася","message":"кому это"}
]
```"""
        val result = AgentPlanner.parsePlan(raw, contacts, toAll = false, fallbackText = "fallback")
        assertEquals(2, result.messages.size)
        assertEquals(101L, result.messages[0].chatId)
        assertTrue(result.messages[0].text.contains("опоздаю"))
        assertEquals(102L, result.messages[1].chatId)
        assertEquals("встреча в 19:00", result.messages[1].text)
        assertEquals(listOf("Вася"), result.unmatched)
    }

    @Test
    fun parsePlanMergesMultipleMessagesForSameContact() {
        val raw = """[{"name":"Аня","message":"первое"},{"name":"Ане","message":"второе"}]"""
        val result = AgentPlanner.parsePlan(raw, contacts, toAll = false, fallbackText = "x")
        assertEquals(1, result.messages.size)
        assertEquals("первое\nвторое", result.messages[0].text)
    }

    @Test
    fun toAllFillsEveryContact() {
        val raw = """[{"name":"Аня","message":"всем привет"}]"""
        val result = AgentPlanner.parsePlan(raw, contacts, toAll = true, fallbackText = "всем привет")
        assertEquals(contacts.size, result.messages.size)
        assertTrue(result.messages.all { it.text.isNotBlank() })
        assertEquals(setOf(101L, 102L, -500L), result.messages.map { it.chatId }.toSet())
    }

    @Test
    fun fallbackTextUsedWhenModelReturnsGarbage() {
        val single = listOf(ChatRef(1, "Один", ChatKind.PRIVATE))
        val res = AgentPlanner.parsePlan("не json вообще", single, toAll = false, fallbackText = "напиши привет")
        assertEquals(1, res.messages.size)
        assertEquals("напиши привет", res.messages[0].text)
        val noContacts = AgentPlanner.parsePlan("не json", emptyList(), toAll = false, fallbackText = "x")
        assertTrue(noContacts.messages.isEmpty())
    }

    @Test
    fun promptContainsContactsInstructionAndAllFlag() {
        val ru = AgentPlanner.buildUserPrompt("напиши Ане", contacts, toAll = false, lang = "ru")
        assertTrue(ru.contains("Аня"))
        assertTrue(ru.contains("напиши Ане"))
        assertFalse(ru.contains("ВСЕХ"))
        val enAll = AgentPlanner.buildUserPrompt("tell everyone", contacts, toAll = true, lang = "en")
        assertTrue(enAll.contains("EVERY contact"))
        assertTrue(AgentPlanner.buildSystemPrompt("en").contains("JSON array"))
        assertNotNull(AgentPlanner.buildSystemPrompt("ru"))
    }
}
