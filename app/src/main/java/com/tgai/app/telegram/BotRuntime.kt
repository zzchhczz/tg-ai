package com.tgai.app.telegram

import android.content.Context
import com.tgai.app.ai.AiClient
import com.tgai.app.ai.AiException
import com.tgai.app.ai.ImageGenClient
import com.tgai.app.ai.LinkReader
import com.tgai.app.data.AiConfig
import com.tgai.app.data.AppPrefs
import com.tgai.app.data.BotConfig
import com.tgai.app.data.ChatKind
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_EN
import com.tgai.app.data.DEFAULT_SYSTEM_PROMPT_RU
import com.tgai.app.data.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.drinkless.tdlib.TdApi
import java.util.ArrayDeque
import java.util.Collections
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import java.io.File
import kotlin.coroutines.coroutineContext

data class BotStats(
    val activeChats: Int = 0,
    val repliesTotal: Int = 0,
    val repliesHour: Int = 0,
    val repliesToday: Int = 0,
    val styleSamples: Int = 0,
    val othersSamples: Int = 0,
    val people: Int = 0,
    val lastReplyText: String = "",
    val lastReplyChat: String = "",
    val lastReplyAt: Long = 0L,
)

/** Runtime decision engine: incoming message -> filters -> delay -> AI -> typing -> send. */
object BotRuntime {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val running = MutableStateFlow(false)
    val stats = MutableStateFlow(BotStats())

    private var appContext: Context? = null
    private var runtimeJob: Job? = null
    private var updatesJob: Job? = null
    private var studyJob: Job? = null

    private var cfgBot = BotConfig()
    private var cfgAi = AiConfig()

    private var meId = 0L
    private var myUsername = ""

    private val rng = Random()
    private val replyJobs = ConcurrentHashMap<Long, Job>()
    private val states = ConcurrentHashMap<Long, ChatState>()
    private val killed: MutableSet<Long> = Collections.synchronizedSet(HashSet())
    private val lastAuto = ConcurrentHashMap<Long, Long>()
    private val people = ConcurrentHashMap<Long, String>()

    private val stateLock = Any()
    private val styleSamples = ArrayDeque<String>()
    private val othersSamples = ArrayDeque<String>()

    private val sendMutex = Mutex()
    @Volatile
    private var lastSentAt = 0L
    private val sentTimestamps = ArrayDeque<Long>()

    private var totalReplies = 0
    private var dayKey = ""
    private var dayReplies = 0

    private class ChatState {
        val history = ArrayList<ChatTurn>()
        val ownIds = HashSet<Long>()
        val mutex = Mutex()
        @Volatile
        var seeded = false
        @Volatile
        var lastSenderName: String = ""
        @Volatile
        var lastMessageText: String = ""
    }

    // ------------------------------------------------------------------ public

    /** Reads the latest config from SharedPreferences (safe to call when stopped). */
    fun reload(context: Context? = appContext) {
        val ctx = context ?: return
        appContext = ctx.applicationContext
        val prefs = AppPrefs.get(ctx)
        cfgBot = prefs.loadBot()
        cfgAi = prefs.loadAi()
        val a = TelegramEngine.auth.value
        if (a is AuthState.Ready) {
            meId = a.userId
            myUsername = a.username
        }
        if (running.value) {
            updateStats()
            studyJob?.cancel()
            studyJob = scope.launch { studyNow() }
        }
    }

    fun start(context: Context): Boolean {
        if (running.value) return true
        appContext = context.applicationContext
        val prefs = AppPrefs.get(context)
        val lang = prefs.loadSettings().language
        reload(context)
        if (TelegramEngine.auth.value !is AuthState.Ready) {
            BotLog.warn(tr(lang, "log_need_login"))
            return false
        }
        if (!cfgAi.isConfigured) {
            BotLog.warn(tr(lang, "log_need_ai"))
            return false
        }
        TelegramEngine.init(context)
        meId = (TelegramEngine.auth.value as? AuthState.Ready)?.userId ?: 0L
        myUsername = (TelegramEngine.auth.value as? AuthState.Ready)?.username ?: ""
        prefs.setBotRunning(true)
        running.value = true
        BotLog.ok(tr(lang, "log_started"))
        runtimeJob = scope.launch {
            try {
                TelegramEngine.currentMe()?.let { me ->
                    meId = me.id
                    myUsername = me.usernames?.activeUsernames?.firstOrNull()
                        ?: me.usernames?.editableUsername
                        ?: ""
                }
            } catch (_: Throwable) {
            }
        }
        updatesJob = scope.launch {
            TelegramEngine.updates.collect { update ->
                if (update is TdApi.UpdateNewMessage) {
                    val message = update.message
                    scope.launch {
                        try {
                            handleMessage(message)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            BotLog.error("message: ${t.message ?: t.javaClass.simpleName}")
                        }
                    }
                }
            }
        }
        studyThisChats()
        updateStats()
        return true
    }

    fun stop(context: Context? = appContext) {
        val ctx = context ?: appContext
        val wasRunning = running.value
        running.value = false
        updatesJob?.cancel()
        updatesJob = null
        runtimeJob?.cancel()
        runtimeJob = null
        studyJob?.cancel()
        studyJob = null
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        if (wasRunning && ctx != null) {
            val lang = AppPrefs.get(ctx).loadSettings().language
            BotLog.info(tr(lang, "log_stopped"))
        }
        synchronized(stateLock) {
            styleSamples.clear()
            othersSamples.clear()
        }
        people.clear()
        states.clear()
        lastAuto.clear()
        synchronized(sentTimestamps) {
            sentTimestamps.clear()
            lastSentAt = 0L
        }
        ctx?.let { AppPrefs.get(it).setBotRunning(false) }
        updateStats()
    }

    /** Re-reads chats from Telegram for the "learn my style" section. */
    fun reStudy(context: Context) {
        reload(context)
        studyJob?.cancel()
        val lang = AppPrefs.get(context).loadSettings().language
        if (cfgBot.studyChats.isEmpty()) {
            BotLog.info(tr(lang, "log_study_none"))
            return
        }
        studyJob = scope.launch { studyNow() }
    }

    /** System prompt for the in-app "test reply" playground (includes learned style when available). */
    fun systemPromptSnapshot(markdownContext: Boolean = true): String {
        val lang = appContext?.let { AppPrefs.get(it).loadSettings().language } ?: "ru"
        return systemPromptNow(cfgBot, cfgAi, lang)
    }

    // ------------------------------------------------------------------ runtime

    private fun studyThisChats() {
        studyJob?.cancel()
        studyJob = scope.launch { studyNow() }
    }

    private suspend fun studyNow() {
        val cfg = cfgBot
        val lang = lang()
        synchronized(stateLock) {
            styleSamples.clear()
            othersSamples.clear()
        }
        if (cfg.studyChats.isEmpty()) {
            updateStats()
            return
        }
        BotLog.info(tr(lang, "log_study_start", cfg.studyChats.size.toString()))
        for (ref in cfg.studyChats) {
            val msgs = try {
                TelegramEngine.getChatHistory(ref.id, cfg.studyLast)
            } catch (t: Throwable) {
                BotLog.warn(tr(lang, "log_study_fail", ref.title.ifBlank { ref.id.toString() }, t.message ?: ""))
                continue
            }
            if (msgs.isEmpty()) {
                BotLog.warn(tr(lang, "log_study_empty", ref.title.ifBlank { ref.id.toString() }))
                continue
            }
            val sorted = msgs.sortedBy { it.id }
            val byId = sorted.associateBy { it.id }
            var prevSender = 0L
            var mine = 0
            var others = 0
            val st = stateFor(ref.id)
            for (m in sorted) {
                val text = messageText(m).trim()
                if (text.isEmpty()) continue
                if (m.isOutgoing) {
                    mine++
                    val reply = m.replyTo
                    var to = 0L
                    if (reply is TdApi.MessageReplyToMessage) {
                        val src = byId[reply.messageId]
                        if (src != null) to = senderUserId(src)
                    }
                    if (to == 0L) to = prevSender
                    val sample = if (to != 0L) "→ ${whoSuspend(to)}: $text" else text
                    synchronized(stateLock) {
                        styleSamples.addLast(sample)
                        while (styleSamples.size > 200) styleSamples.removeFirst()
                    }
                    synchronized(st) { st.ownIds.add(m.id) }
                } else {
                    others++
                    val sid = senderUserId(m)
                    if (sid != 0L) {
                        prevSender = sid
                        TelegramEngine.getUser(sid)?.let { rememberPerson(it) }
                    }
                    if (cfg.othersSamples > 0) {
                        val sample = "${who(sid)}: $text"
                        synchronized(stateLock) {
                            othersSamples.addLast(sample)
                            while (othersSamples.size > 100) othersSamples.removeFirst()
                        }
                    }
                }
            }
            BotLog.ok(tr(lang, "log_study_done", ref.title.ifBlank { ref.id.toString() }, mine.toString(), others.toString()))
        }
        updateStats()
    }

    private suspend fun handleMessage(m: TdApi.Message) {
        if (!running.value) return
        val cfg = cfgBot
        val ai = cfgAi
        val lang = lang()
        val chatId = m.chatId
        if (chatId == 0L) return
        val chat = TelegramEngine.getChat(chatId) ?: return
        val kind = TelegramEngine.kindOf(chat)
        val chatTitle = chat.title.ifBlank { chatId.toString() }
        val isGroup = kind.isGroup
        val textRaw = messageText(m)

        // Learn chats collect everything they see, before any filtering.
        if (textRaw.isNotBlank() && cfg.studyChats.any { it.id == chatId }) {
            appendLearned(chatId, m, textRaw, isGroup, cfg)
        }

        if (m.isOutgoing) {
            val cmd = textRaw.trim().lowercase()
            if (cmd.startsWith("/stop")) {
                killed.add(chatId)
                BotLog.info(tr(lang, "log_chat_muted", chatTitle))
                return
            }
            if (cmd.startsWith("/start") || cmd.startsWith("/unmute")) {
                killed.remove(chatId)
                BotLog.info(tr(lang, "log_chat_unmuted", chatTitle))
                return
            }
            if (textRaw.isNotBlank()) recordOwn(chatId, m.id, textRaw, cfg)
            return
        }

        if (kind == ChatKind.UNKNOWN || kind == ChatKind.CHANNEL) return

        val senderId = senderUserId(m)
        if (senderId != 0L) {
            val u = TelegramEngine.getUser(senderId)
            if (u != null) {
                rememberPerson(u)
                if (u.type is TdApi.UserTypeBot) {
                    debugSkip(lang, "log_skip_bot", chatTitle)
                    return
                }
            }
        }
        if (isKilled(chatId)) {
            BotLog.info(tr(lang, "log_skip_muted", chatTitle))
            return
        }

        var text = textRaw.trim()
        var image: String? = null
        if (ai.supportsImages) {
            image = runCatching {
                TelegramEngine.downloadImageDataUrl(m, ai.maxImageBytesMb * 1024L * 1024L)
            }.getOrNull()
        }
        if (text.isEmpty() && image == null) {
            debugSkip(lang, "log_skip_media", chatTitle)
            return
        }
        if (text.isEmpty()) text = tr(lang, "photo_no_caption")

        if (ai.followLinks) {
            val extended = runCatching { LinkReader.appendLinks(text, ai.linkMaxChars, lang) }.getOrDefault(text)
            if (extended.length > text.length) {
                BotLog.info(tr(lang, "log_links_read", chatTitle))
                text = extended
            }
        }

        if (!isGroup) {
            val allowed = cfg.privateAll || cfg.privateChats.any { it.id == chatId }
            if (!allowed) {
                debugSkip(lang, "log_skip_private", chatTitle)
                return
            }
            if (BotLogic.isSkipKeyword(text, cfg.skipKeywordList)) {
                BotLog.info(tr(lang, "log_skip_keyword", chatTitle))
                return
            }
            ensureSeededHistory(chatId, cfg, ai, isGroup = false)
            val st = stateFor(chatId)
            val privateName = who(senderId).let { if (it == "?") chatTitle else it }
            st.lastSenderName = privateName
            st.lastMessageText = text
            appendHistory(chatId, ChatTurn("user", text, image), cfg, ai)
            BotLog.info(
                tr(lang, "log_incoming", chatTitle, if (image != null) "[фото] " else "", preview(text, lang)),
            )
            scheduleReply(chatId, isGroup = false)
        } else {
            val groupAllowed = cfg.groupsAll || cfg.groups.any { it.id == chatId }
            if (!groupAllowed) {
                debugSkip(lang, "log_skip_group_off", chatTitle)
                return
            }
            val ping = cfg.groupPingAlways && isPing(chatId, m, text)
            if (!ping && BotLogic.isSkipKeyword(text, cfg.skipKeywordList)) {
                BotLog.info(tr(lang, "log_skip_keyword", chatTitle))
                return
            }
            ensureSeededHistory(chatId, cfg, ai, isGroup = true)
            val senderName = who(senderId).let { if (it == "?") chatTitle else it }
            val stGroup = stateFor(chatId)
            stGroup.lastSenderName = senderName
            stGroup.lastMessageText = text
            val line = "$senderName: $text"
            appendHistory(chatId, ChatTurn("user", line, image), cfg, ai)
            BotLog.info(
                tr(
                    lang,
                    if (ping) "log_incoming_group_ping" else "log_incoming_group",
                    chatTitle,
                    senderName,
                    preview(text, lang),
                ),
            )
            if (!ping) {
                val chance = cfg.groupReplyChance
                if (chance <= 0f || rng.nextFloat() >= chance) {
                    debugSkip(lang, "log_skip_group_chance", chatTitle)
                    return
                }
                val cooldownMs = cfg.groupCooldownSec * 1000L
                val last = lastAuto[chatId] ?: 0L
                if (cooldownMs > 0 && System.currentTimeMillis() - last < cooldownMs) {
                    debugSkip(lang, "log_skip_group_cooldown", chatTitle)
                    return
                }
            }
            scheduleReply(chatId, isGroup = true)
        }
    }

    private fun appendLearned(chatId: Long, m: TdApi.Message, text: String, isGroup: Boolean, cfg: BotConfig) {
        val st = stateFor(chatId)
        if (m.isOutgoing) {
            synchronized(st) { st.ownIds.add(m.id) }
            synchronized(stateLock) {
                styleSamples.addLast(text)
                while (styleSamples.size > 200) styleSamples.removeFirst()
            }
        } else if (cfg.othersSamples > 0) {
            val sid = senderUserId(m)
            if (sid != 0L) TelegramEngine.cachedUser(sid)?.let { rememberPerson(it) }
            val line = "${who(sid)}: $text"
            synchronized(stateLock) {
                othersSamples.addLast(line)
                while (othersSamples.size > 100) othersSamples.removeFirst()
            }
        }
    }

    private fun scheduleReply(chatId: Long, isGroup: Boolean) {
        replyJobs.remove(chatId)?.cancel()
        val job = scope.launch {
            try {
                reply(chatId, isGroup)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                BotLog.error("reply: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                replyJobs.remove(chatId, coroutineContext[Job])
            }
        }
        replyJobs[chatId] = job
    }

    private suspend fun reply(chatId: Long, isGroup: Boolean) {
        val cfg = cfgBot
        val ai = cfgAi
        val lang = lang()
        val chatTitle = TelegramEngine.cachedChat(chatId)?.title?.ifBlank { chatId.toString() } ?: chatId.toString()
        val st = states[chatId]
        val lastSender = st?.lastSenderName.orEmpty()
        val lastText = st?.lastMessageText.orEmpty()

        val delayMs = BotLogic.randomDelayMs(cfg.delayMinSec, cfg.delayMaxSec, rng)
        BotLog.info(tr(lang, "log_scheduled", chatTitle, formatDuration(delayMs, lang)))
        if (delayMs > 0) delay(delayMs)

        val turns = historyForModel(chatId, ai.historyLimit)
        if (turns.isEmpty()) return
        val system = systemPromptNow(cfg, ai, lang, chatId, isGroup, chatTitle, lastSender, lastText)
        val result = try {
            AiClient.chat(ai, system, turns)
        } catch (e: AiException) {
            BotLog.error(tr(lang, "log_ai_error", chatTitle, e.message ?: "error"))
            return
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            BotLog.error(tr(lang, "log_ai_error", chatTitle, t.message ?: t.javaClass.simpleName))
            return
        }

        var sentMessage: TdApi.Message? = null
        var storedText = ""
        var finalTextOverride: String? = null

        val (tagFreeText, imagePrompt) = BotLogic.extractImageTag(result.text)
        if (ai.imageGenEnabled && imagePrompt != null) {
            BotLog.info(tr(lang, "log_drawing", chatTitle))
            val caption = BotLogic.sanitizeReply(tagFreeText, cfg.maxReplyChars, cfg.humanClean)
            val generated = try {
                ImageGenClient.generate(ai, imagePrompt)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                BotLog.error(tr(lang, "log_image_fail", chatTitle, t.message ?: "error"))
                null
            }
            if (generated != null) {
                val path = saveGeneratedImage(generated.bytes, generated.mime)
                if (path == null) {
                    BotLog.error(tr(lang, "log_image_fail", chatTitle, "cache dir"))
                } else {
                    if (!acquireSlot(cfg, lang)) return
                    val res = TelegramEngine.sendPhotoMessage(chatId, path, caption)
                    if (res is TdApi.Message) {
                        sentMessage = res
                        storedText = caption.ifBlank { "[image] $imagePrompt" }
                        BotLog.ok(tr(lang, "log_image_sent", chatTitle, imagePrompt))
                    } else {
                        BotLog.error(tr(lang, "log_image_fail", chatTitle, (res as? TdApi.Error)?.message ?: "?"))
                    }
                }
            }
            if (sentMessage == null) {
                if (caption.isBlank()) return
                finalTextOverride = caption
            }
        }

        if (sentMessage == null) {
            val finalText = finalTextOverride ?: BotLogic.sanitizeReply(result.text, cfg.maxReplyChars, cfg.humanClean)
            if (finalText.isBlank()) {
                BotLog.warn(tr(lang, "log_empty_reply", chatTitle))
                return
            }
            simulateTyping(chatId, finalText, cfg)
            if (!acquireSlot(cfg, lang)) return
            val sendRes = sendWithRetry(chatId, finalText, lang)
            if (sendRes !is TdApi.Message) {
                BotLog.error(tr(lang, "log_send_error", chatTitle, (sendRes as? TdApi.Error)?.message ?: "?"))
                return
            }
            sentMessage = sendRes
            storedText = finalText
            val usage = result.usage
            val usageLine = if (usage.promptTokens + usage.completionTokens > 0) {
                " (${usage.promptTokens}+${usage.completionTokens} tok" +
                    (if (usage.costUsd > 0.0) ", " + String.format(java.util.Locale.US, "%.5f", usage.costUsd) + " USD)" else ")")
            } else {
                ""
            }
            BotLog.ok(tr(lang, "log_replied", chatTitle, finalText, usageLine))
        }

        val msg = sentMessage ?: return
        noteSent()
        recordOwn(chatId, msg.id, storedText, cfg)
        appContext?.let { AppPrefs.get(it).addAiReply(chatId, msg.id, storedText) }
        if (isGroup) lastAuto[chatId] = System.currentTimeMillis()
        totalReplies += 1
        val today = todayKey()
        if (today != dayKey) {
            dayKey = today
            dayReplies = 0
        }
        dayReplies += 1
        stats.value = stats.value.copy(
            repliesTotal = totalReplies,
            repliesHour = hourCount(),
            repliesToday = if (dayKey == today) dayReplies else 1,
            lastReplyText = storedText,
            lastReplyChat = chatTitle,
            lastReplyAt = System.currentTimeMillis(),
        )
    }

    private fun saveGeneratedImage(bytes: ByteArray, mime: String): String? {
        val ctx = appContext ?: return null
        return try {
            val dir = File(ctx.cacheDir, "generated").apply { mkdirs() }
            val ext = if (mime.contains("jpeg") || mime.contains("jpg")) "jpg" else "png"
            val file = File(dir, "img_${System.currentTimeMillis()}.$ext")
            file.writeBytes(bytes)
            file.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun simulateTyping(chatId: Long, text: String, cfg: BotConfig) {
        if (cfg.maxTypingSec <= 0) return
        val cps = cfg.typingMinCps + rng.nextFloat() * (cfg.typingMaxCps - cfg.typingMinCps)
        val duration = BotLogic.typingDurationMs(text.length, cps, cfg.maxTypingSec)
        if (duration <= 0L) return
        val deadline = System.currentTimeMillis() + duration
        while (true) {
            runCatching { TelegramEngine.sendTyping(chatId) }
            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            delay(minOf(remaining, 4000L))
        }
    }

    private suspend fun acquireSlot(cfg: BotConfig, lang: String): Boolean = sendMutex.withLock {
        val now = System.currentTimeMillis()
        val hourAgo = now - 3_600_000L
        val count = synchronized(sentTimestamps) {
            while (sentTimestamps.isNotEmpty() && sentTimestamps.first() < hourAgo) sentTimestamps.removeFirst()
            sentTimestamps.size
        }
        if (cfg.maxPerHour > 0 && count >= cfg.maxPerHour) {
            BotLog.warn(tr(lang, "log_limit_reached", cfg.maxPerHour.toString()))
            return@withLock false
        }
        if (cfg.minGapSec > 0 && lastSentAt > 0L) {
            val wait = cfg.minGapSec * 1000L - (now - lastSentAt)
            if (wait > 0) delay(wait)
        }
        true
    }

    private fun noteSent() {
        val now = System.currentTimeMillis()
        lastSentAt = now
        synchronized(sentTimestamps) {
            sentTimestamps.addLast(now)
            while (sentTimestamps.size > 500) sentTimestamps.removeFirst()
        }
    }

    private suspend fun sendWithRetry(chatId: Long, text: String, lang: String): TdApi.Object {
        var attempt = 0
        var lastResult: TdApi.Object = TdApi.Error(500, "send failed")
        while (attempt < 3) {
            attempt++
            val res = TelegramEngine.sendMessage(chatId, text)
            if (res !is TdApi.Error) return res
            lastResult = res
            val retryAfter = parseFloodWait(res)
            if (retryAfter > 0 && attempt < 3) {
                BotLog.warn(tr(lang, "log_flood_wait", retryAfter.toString()))
                delay((retryAfter + 2) * 1000L)
                continue
            }
            break
        }
        return lastResult
    }

    private fun parseFloodWait(err: TdApi.Error): Int {
        if (err.code == 429) {
            val m = Regex("retry after (\\d+)", RegexOption.IGNORE_CASE).find(err.message.orEmpty())
            if (m != null) return m.groupValues[1].toIntOrNull() ?: 0
        }
        return 0
    }

    // ------------------------------------------------------------- chat state

    private fun stateFor(chatId: Long): ChatState = states.computeIfAbsent(chatId) { ChatState() }

    private suspend fun ensureSeededHistory(chatId: Long, cfg: BotConfig, ai: AiConfig, isGroup: Boolean) {
        val st = stateFor(chatId)
        st.mutex.withLock {
            if (st.seeded) return
            st.seeded = true
            val limit = (ai.historyLimit * 2).coerceIn(8, 400)
            val messages = runCatching { TelegramEngine.getChatHistory(chatId, limit) }.getOrDefault(emptyList())
            if (messages.isEmpty()) return
            val loaded = ArrayList<ChatTurn>()
            for (msg in messages.sortedBy { it.id }) {
                val t = messageText(msg).trim()
                if (t.isEmpty()) continue
                if (msg.isOutgoing) synchronized(st) { st.ownIds.add(msg.id) }
                var body = t
                if (isGroup && !msg.isOutgoing) {
                    val sid = senderUserId(msg)
                    if (sid != 0L) TelegramEngine.getUser(sid)?.let { rememberPerson(it) }
                    body = "${who(sid)}: $t"
                }
                loaded.add(ChatTurn(if (msg.isOutgoing) "assistant" else "user", body))
            }
            val trimmed = BotLogic.trimHistory(loaded, ai.historyLimit * 2)
            synchronized(st) {
                st.history.clear()
                st.history.addAll(trimmed)
            }
        }
    }

    private fun appendHistory(chatId: Long, turn: ChatTurn, cfg: BotConfig, ai: AiConfig) {
        val st = stateFor(chatId)
        val keep = (ai.historyLimit * 2).coerceAtLeast(4).coerceAtMost(2000)
        synchronized(st) {
            st.history.add(turn)
            trimHistoryLocked(st, keep)
        }
    }

    /** Trims history to [keep] turns and drops image payloads from everything but the last 6 turns. */
    private fun trimHistoryLocked(st: ChatState, keep: Int) {
        while (st.history.size > keep) st.history.removeAt(0)
        val recentImages = 6
        val cutoff = st.history.size - recentImages
        if (cutoff > 0) {
            for (i in 0 until cutoff) {
                val t = st.history[i]
                if (t.imageDataUrl != null) st.history[i] = t.copy(imageDataUrl = null)
            }
        }
    }

    private fun recordOwn(chatId: Long, msgId: Long, text: String, cfg: BotConfig) {
        val st = stateFor(chatId)
        val keep = (cfgAi.historyLimit * 2).coerceAtLeast(4).coerceAtMost(2000)
        synchronized(st) {
            if (msgId != 0L && !st.ownIds.add(msgId)) return
            if (text.isNotBlank()) {
                st.history.add(ChatTurn("assistant", text))
                trimHistoryLocked(st, keep)
            }
        }
    }

    private fun historyForModel(chatId: Long, limit: Int): List<ChatTurn> {
        val st = states[chatId] ?: return emptyList()
        val copy = synchronized(st) { st.history.toList() }
        return BotLogic.trimHistory(copy, limit)
    }

    private fun isOwnMessage(chatId: Long, msgId: Long): Boolean {
        val st = states[chatId] ?: return false
        return synchronized(st) { st.ownIds.contains(msgId) }
    }

    private fun isPing(chatId: Long, m: TdApi.Message, text: String): Boolean {
        val reply = m.replyTo
        if (reply is TdApi.MessageReplyToMessage && reply.messageId != 0L) {
            if (isOwnMessage(chatId, reply.messageId)) return true
        }
        return BotLogic.isMention(text, myUsername)
    }

    // ------------------------------------------------------------ prompt & helpers

    private fun systemPromptNow(
        cfg: BotConfig,
        ai: AiConfig,
        lang: String,
        chatId: Long = 0L,
        isGroup: Boolean = false,
        chatTitle: String = "",
        senderName: String = "",
        messageText: String = "",
    ): String {
        val applicable = if (chatId != 0L) {
            BotLogic.applicableRules(
                rules = cfg.personalRules,
                chatId = chatId,
                isGroup = isGroup,
                chatTitle = chatTitle,
                senderName = senderName,
                messageText = messageText,
            )
        } else {
            emptyList()
        }
        val base = BotLogic.systemPromptOverride(applicable)
            ?: cfg.systemPrompt.trim().ifBlank {
                if (cfg.replyLanguage == "en" || lang == "en") DEFAULT_SYSTEM_PROMPT_EN else DEFAULT_SYSTEM_PROMPT_RU
            }
        val styleCopy: List<String>
        val othersCopy: List<String>
        synchronized(stateLock) {
            styleCopy = styleSamples.toList()
            othersCopy = othersSamples.toList()
        }
        val peopleCopy = people.values.toList()
        val block = BotLogic.learnedBlock(
            styleSamples = styleCopy,
            othersSamples = othersCopy,
            people = peopleCopy,
            learnPeople = cfg.learnPeople,
            maxPeople = cfg.maxPeople,
            maxStyle = cfg.styleSamples,
            maxOthers = cfg.othersSamples,
            lang = lang,
        )
        val personal = if (chatId != 0L) {
            BotLogic.personalBlockFor(
                applicable = applicable,
                feedback = cfg.feedback,
                chatId = chatId,
                lang = lang,
            )
        } else {
            ""
        }
        return BotLogic.buildSystemPrompt(
            basePrompt = base,
            learnedBlock = block,
            extraPrompt = cfg.extraPrompt,
            replyLanguage = cfg.replyLanguage,
            lang = lang,
            personalBlock = personal,
            imageGen = ai.imageGenEnabled,
        )
    }

    private fun messageText(m: TdApi.Message): String = when (val c = m.content) {
        is TdApi.MessageText -> c.text?.text ?: ""
        is TdApi.MessagePhoto -> c.caption?.text ?: ""
        is TdApi.MessageDocument -> c.caption?.text ?: ""
        else -> ""
    }

    private fun senderUserId(m: TdApi.Message): Long {
        val s = m.senderId
        return when (s) {
            is TdApi.MessageSenderUser -> s.userId
            else -> 0L
        }
    }

    private fun rememberPerson(u: TdApi.User) {
        if (u.id != 0L) people[u.id] = TelegramEngine.personLine(u)
    }

    private fun who(userId: Long): String {
        if (userId == 0L) return "?"
        people[userId]?.let { line -> return line.substringBefore(" (").ifBlank { line } }
        val u = TelegramEngine.cachedUser(userId) ?: return "id$userId"
        return TelegramEngine.userDisplayName(u)
    }

    private suspend fun whoSuspend(userId: Long): String {
        if (userId == 0L) return "?"
        TelegramEngine.getUser(userId)?.let { rememberPerson(it) }
        return who(userId)
    }

    private fun isKilled(chatId: Long): Boolean = killed.contains(chatId)

    private fun debugSkip(lang: String, key: String, chatTitle: String) {
        if (cfgBot.verbose) BotLog.debug(tr(lang, key, chatTitle))
    }

    private fun preview(text: String, lang: String): String {
        val one = text.replace('\n', ' ').trim()
        return if (one.length > 80) one.take(80) + "…" else one
    }

    private fun formatDuration(ms: Long, lang: String): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0)
        return if (totalSec >= 60) {
            val m = totalSec / 60
            val s = totalSec % 60
            if (lang == "en") "${m}m ${s}s" else "${m}м ${s}с"
        } else {
            if (lang == "en") "${totalSec}s" else "${totalSec}с"
        }
    }

    private fun todayKey(): String {
        val cal = java.util.Calendar.getInstance()
        return "${cal.get(java.util.Calendar.YEAR)}-${cal.get(java.util.Calendar.DAY_OF_YEAR)}"
    }

    private fun hourCount(): Int {
        val cutoff = System.currentTimeMillis() - 3_600_000L
        return synchronized(sentTimestamps) { sentTimestamps.count { it >= cutoff } }
    }

    private fun updateStats() {
        val styleCount: Int
        val othersCount: Int
        synchronized(stateLock) {
            styleCount = styleSamples.size
            othersCount = othersSamples.size
        }
        stats.value = stats.value.copy(
            activeChats = BotLogic.allowedChatCount(cfgBot),
            repliesTotal = totalReplies,
            repliesHour = hourCount(),
            repliesToday = if (dayKey == todayKey()) dayReplies else 0,
            styleSamples = styleCount,
            othersSamples = othersCount,
            people = people.size,
        )
    }

    private fun lang(): String = appContext?.let { AppPrefs.get(it).loadSettings().language } ?: "ru"
}
