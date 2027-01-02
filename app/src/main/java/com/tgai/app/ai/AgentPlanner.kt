package com.tgai.app.ai

import com.tgai.app.data.ChatRef
import org.json.JSONArray
import org.json.JSONObject

data class PlannedMessage(
    val chatId: Long,
    val chatTitle: String,
    val text: String,
)

data class AgentPlanResult(
    val messages: List<PlannedMessage>,
    val unmatched: List<String>,
)

/**
 * Pure logic for the "AI agent writes to my contacts" feature:
 * builds the prompt for the model and fuzzy-matches returned names against the
 * allowed chats (declensions, diminutives, typos, ids, @usernames).
 */
object AgentPlanner {

    fun buildSystemPrompt(lang: String): String = if (lang == "en") {
        "You are a precise message-sending agent working for the owner of a Telegram account. " +
            "The user gives an instruction in any language: who should receive a message and what to say. " +
            "You must decide which contacts from the provided list should get a message and compose the text " +
            "in the user's natural, casual messenger style (short, human, no markdown, no signatures, no explanations). " +
            "Contact names may be misspelled, in another grammatical case or be diminutives — match them to the list. " +
            "If the instruction mentions several people, return one entry per person. " +
            "The contact with type «saved» is the owner's Saved Messages («Избранное») — use it when asked to write to saved messages / yourself. " +
            "Respond with ONLY a valid JSON array, no markdown and no extra text: " +
            "[{\"id\":123,\"name\":\"Contact name\",\"message\":\"text to send\"}]."
    } else {
        "Ты — точный агент по отправке сообщений, работающий на владельца аккаунта Telegram. " +
            "Пользователь даёт инструкцию на любом языке: кому написать и что сказать. " +
            "Ты должен решить, каким контактам из данного списка нужно отправить сообщение, и составить текст " +
            "в живом разговорном стиле пользователя (коротко, по-человечески, без markdown, подписей и объяснений). " +
            "Имена контактов могут быть с опечатками, в другом падеже или уменьшительно-ласкательными — сопоставь их со списком. " +
            "Если в инструкции упомянуто несколько человек — верни по одной записи на каждого. " +
            "Контакт с type «saved» — это «Избранное» (Saved Messages) владельца аккаунта: используй его, когда просят написать в избранное, себе или Saved Messages. " +
            "Ответь ТОЛЬКО валидным JSON-массивом, без markdown и лишнего текста: " +
            "[{\"id\":123,\"name\":\"Имя контакта\",\"message\":\"текст для отправки\"}]."
    }

    fun buildUserPrompt(
        instruction: String,
        contacts: List<ChatRef>,
        toAll: Boolean,
        lang: String,
    ): String {
        val list = JSONArray()
        contacts.forEach { c ->
            list.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.title.ifBlank { c.id.toString() })
                    .put(
                        "type",
                        when {
                            c.isSavedMessages -> "saved"
                            c.isGroup -> "group"
                            else -> "private"
                        },
                    ),
            )
        }
        val ru = lang != "en"
        val sb = StringBuilder()
        sb.append(if (ru) "Контакты, которым можно написать:\n" else "Contacts you can message:\n")
        sb.append(list.toString())
        sb.append("\n\n")
        if (contacts.any { it.isSavedMessages }) {
            sb.append(
                if (ru) "Контакт с type «saved» — это «Избранное» (Saved Messages), твои заметки себе. Используй его, если просят написать в избранное, себе или Saved Messages.\n\n"
                else "The contact with type \"saved\" is Saved Messages (the owner's notes to self). Use it when asked to write to saved messages, \"Избранное\" or yourself.\n\n",
            )
        }
        if (toAll) {
            sb.append(
                if (ru) "Пользователь выбрал «написать всем из списка» — включи ВСЕХ контактов из списка (кроме type saved), каждому своё сообщение.\n\n"
                else "The user chose \"write to everyone in the list\" — include EVERY contact from the list (except type saved) with a message for each.\n\n",
            )
        }
        sb.append(if (ru) "Инструкция пользователя:\n" else "User instruction:\n")
        sb.append(instruction.trim())
        return sb.toString()
    }

    private fun normalize(s: String): String = s.lowercase()
        .replace('ё', 'е')
        .replace("@", "")
        .trim()

    private fun tokens(s: String): List<String> =
        normalize(s).split(Regex("[\\s,.;:!?\"'«»()\\-—]+")).filter { it.length >= 2 }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    private fun tokenMatch(q: String, t: String): Boolean {
        if (q == t) return true
        val shorter = minOf(q.length, t.length)
        if (shorter >= 3 && (q.startsWith(t) || t.startsWith(q))) return true
        if (shorter >= 3) {
            val allowed = when {
                shorter <= 4 -> 1
                shorter <= 7 -> 2
                else -> 3
            }
            if (editDistance(q, t) <= allowed) return true
        }
        return false
    }

    private fun scoreContact(query: String, contact: ChatRef): Int {
        val q = normalize(query)
        if (q.isEmpty()) return 0
        val title = normalize(contact.title)
        if (q == contact.id.toString()) return 100
        if (title.isNotBlank() && q == title) return 95
        if (title.isNotBlank()) {
            if (title.startsWith(q) || q.startsWith(title)) return 85
            if (q.length >= 3 && title.contains(q)) return 75
            if (title.length >= 3 && q.contains(title)) return 70
        }
        val qTokens = tokens(query)
        val tTokens = tokens(contact.title)
        if (qTokens.isEmpty() || tTokens.isEmpty()) return 0
        var matched = 0
        for (qt in qTokens) {
            if (tTokens.any { tokenMatch(qt, it) }) matched++
        }
        if (matched == 0) return 0
        // Prefer matching the whole name: all query tokens matched, plus fraction of title tokens.
        return 30 + matched * 10 + (if (matched == qTokens.size) 15 else 0)
    }

    /** Smart check: does [text] mention the person [name] (cases, typos, diminutives)? */
    fun textMentions(name: String, text: String): Boolean {
        val q = name.trim().removePrefix("@")
        if (q.isEmpty()) return false
        val lowerText = normalize(text)
        if (lowerText.contains(normalize(q))) return true
        val qTokens = tokens(q)
        if (qTokens.isEmpty()) return false
        val tTokens = tokens(text)
        if (tTokens.isEmpty()) return false
        return qTokens.any { qt -> tTokens.any { tt -> tokenMatch(qt, tt) } }
    }

    fun matchContact(query: String, contacts: List<ChatRef>): ChatRef? {
        if (query.isBlank()) return null
        return contacts
            .map { it to scoreContact(query, it) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun extractJsonArray(cleaned: String): JSONArray? {
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start >= 0 && end > start) {
            runCatching { return JSONArray(cleaned.substring(start, end + 1)) }
        }
        val objStart = cleaned.indexOf('{')
        val objEnd = cleaned.lastIndexOf('}')
        if (objStart >= 0 && objEnd > objStart) {
            runCatching {
                val obj = JSONObject(cleaned.substring(objStart, objEnd + 1))
                for (key in listOf("messages", "plan", "items", "contacts", "data")) {
                    val arr = obj.optJSONArray(key)
                    if (arr != null) return arr
                }
            }
        }
        return null
    }

    private fun looksLikeGarbage(text: String): Boolean {
        val low = text.lowercase()
        val markers = listOf(
            "json", "```", "не могу", "не получится", "извин", "sorry", "cannot", "can't",
            "error", "ошибка", "invalid",
        )
        if (markers.any { low.contains(it) }) return true
        if (text.contains('{') || text.contains('[')) return true
        return text.length > 800
    }

    fun parsePlan(
        raw: String,
        contacts: List<ChatRef>,
        toAll: Boolean,
        fallbackText: String,
        allTargets: List<ChatRef> = contacts,
    ): AgentPlanResult {
        var cleaned = raw.trim()
        cleaned = cleaned.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
        if (cleaned.endsWith("```")) cleaned = cleaned.removeSuffix("```")
        cleaned = cleaned.trim()

        val entries = ArrayList<Pair<ChatRef, String>>()
        val unmatched = ArrayList<String>()
        val arr = extractJsonArray(cleaned)
        if (arr != null) {
            runCatching {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optLong("id", 0L)
                    val name = obj.optString("name", "")
                        .ifBlank { obj.optString("recipient", "") }
                        .ifBlank { obj.optString("target", "") }
                    val message = obj.optString("message", "")
                        .ifBlank { obj.optString("text", "") }
                        .ifBlank { obj.optString("content", "") }
                        .trim()
                    if (message.isEmpty()) continue
                    val contact = contacts.firstOrNull { it.id == id && id != 0L }
                        ?: matchContact(name, contacts)
                        ?: matchContact(obj.optString("target", ""), contacts)
                    if (contact != null) {
                        val existing = entries.indexOfFirst { it.first.id == contact.id }
                        if (existing >= 0) {
                            val (c, prev) = entries[existing]
                            entries[existing] = c to (prev + "\n" + message)
                        } else {
                            entries.add(contact to message)
                        }
                    } else if (name.isNotBlank()) {
                        unmatched.add(name)
                    }
                }
            }
        }

        // Some models ignore the JSON instruction and answer with the composed message itself.
        if (entries.isEmpty() && cleaned.isNotBlank() && arr == null && !looksLikeGarbage(cleaned)) {
            if (toAll && allTargets.isNotEmpty()) {
                allTargets.forEach { entries.add(it to cleaned) }
            } else {
                val mentioned = contacts.filter {
                    it.id != 0L && !it.isSavedMessages && textMentions(it.title, fallbackText)
                } + contacts.filter {
                    it.isSavedMessages && textMentions(it.title, fallbackText)
                }
                val target = when {
                    mentioned.isNotEmpty() -> mentioned.first()
                    contacts.size == 1 -> contacts.first()
                    else -> null
                }
                if (target != null) entries.add(target to cleaned)
            }
        }

        if (toAll && allTargets.isNotEmpty() && entries.isNotEmpty()) {
            val firstText = entries.first().second
            allTargets.forEach { c ->
                if (entries.none { it.first.id == c.id } && firstText.isNotEmpty()) {
                    entries.add(c to firstText)
                }
            }
        }

        val order = (contacts + allTargets).mapIndexed { index, c -> c.id to index }.toMap()
        val plan = entries
            .sortedBy { order[it.first.id] ?: Int.MAX_VALUE }
            .map { PlannedMessage(chatId = it.first.id, chatTitle = it.first.title, text = it.second) }
        return AgentPlanResult(plan, unmatched)
    }
}
