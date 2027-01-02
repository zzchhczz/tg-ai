package com.tgai.app.telegram

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import com.tgai.app.data.AppPrefs
import com.tgai.app.data.ChatKind
import com.tgai.app.data.ChatRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Chat shown in the in-app picker (already resolved from Telegram). */
data class ChatInfo(
    val id: Long,
    val title: String,
    val kind: ChatKind,
    val username: String? = null,
    val isBot: Boolean = false,
) {
    fun toRef(): ChatRef = ChatRef(id = id, title = title, kind = kind)
}

sealed interface AuthState {
    data object Loading : AuthState
    data object NeedPhone : AuthState
    data class NeedCode(val phone: String, val codeType: String) : AuthState
    data class NeedPassword(val hint: String) : AuthState
    data class WaitQr(val link: String) : AuthState
    data class Ready(val userId: Long, val name: String, val username: String) : AuthState
    data class Error(val message: String) : AuthState
}

/**
 * Single long-lived TDLib client for the whole app process.
 * Handles login (phone/code/2FA/QR), chat catalog, history, sending, typing and photo downloads.
 */
object TelegramEngine {

    // Public API credentials of the open-source Telegram Android client
    // (same idea as the embedded Telegram Desktop keys in the original Go version).
    const val DEFAULT_API_ID = 6
    const val DEFAULT_API_HASH = "eb06d4abfb49dc3eeb1aeb98ae0f581e"

    private const val TAG = "TgAiEngine"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var client: Client? = null

    @Volatile
    private var loggingOut = false

    @Volatile
    private var pendingTdlibParameters = false

    val auth = MutableStateFlow<AuthState>(AuthState.Loading)
    val connection = MutableStateFlow("offline")
    val updates = MutableSharedFlow<TdApi.Update>(extraBufferCapacity = 512)

    private val users = ConcurrentHashMap<Long, TdApi.User>()
    private val chats = ConcurrentHashMap<Long, TdApi.Chat>()
    private val fileWaiters = ConcurrentHashMap<Int, CompletableDeferred<TdApi.File>>()

    // ------------------------------------------------------------------ init

    @Synchronized
    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (client != null) return
        runCatching {
            Client.setLogMessageHandler(1, Client.LogMessageHandler { _, _ -> })
        }
        val dbDir = File(ctx.filesDir, "tdlib/db").apply { runCatching { mkdirs() } }
        val filesDir = File(ctx.filesDir, "tdlib/files").apply { runCatching { mkdirs() } }
        auth.value = AuthState.Loading
        connection.value = "connecting"
        try {
            val created = Client.create(
                { obj -> if (obj is TdApi.Update) handleUpdate(obj) },
                { e -> Log.w(TAG, "update error: ${e.message}") },
                { e -> Log.w(TAG, "TDLib error: ${e.message}") },
            )
            client = created
            // TDLib may fire WaitTdlibParameters before Client.create() returned.
            if (pendingTdlibParameters) {
                pendingTdlibParameters = false
                sendTdlibParameters()
            }
        } catch (t: Throwable) {
            Log.e(TAG, "TDLib init failed", t)
            auth.value = AuthState.Error("TDLib init failed: ${t.message ?: t.javaClass.simpleName}")
            client = null
        }
    }

    fun isInitialized(): Boolean = client != null

    // ------------------------------------------------------------- auth state

    private fun handleUpdate(update: TdApi.Update) {
        runCatching {
            when (update) {
                is TdApi.UpdateAuthorizationState -> handleAuth(update.authorizationState)
                is TdApi.UpdateConnectionState -> connection.value = when (update.state) {
                    is TdApi.ConnectionStateReady -> "ready"
                    is TdApi.ConnectionStateUpdating -> "updating"
                    is TdApi.ConnectionStateConnecting -> "connecting"
                    is TdApi.ConnectionStateConnectingToProxy -> "connecting"
                    is TdApi.ConnectionStateWaitingForNetwork -> "waiting"
                    else -> "offline"
                }
                is TdApi.UpdateFile -> {
                    val f = update.file
                    if (f.local?.isDownloadingCompleted == true) {
                        fileWaiters[f.id]?.complete(f)
                    }
                }
                is TdApi.UpdateUser -> rememberUser(update.user)
                is TdApi.UpdateChatTitle -> chats[update.chatId]?.let { it.title = update.title }
                else -> Unit
            }
        }
        updates.tryEmit(update)
    }

    private fun handleAuth(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> sendTdlibParameters()
            is TdApi.AuthorizationStateWaitPhoneNumber -> auth.value = AuthState.NeedPhone
            is TdApi.AuthorizationStateWaitCode -> {
                val phone = state.codeInfo?.phoneNumber ?: ""
                auth.value = AuthState.NeedCode(phone = phone, codeType = describeCodeType(state.codeInfo?.type))
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                auth.value = AuthState.NeedPassword(hint = state.passwordHint ?: "")
            }
            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> {
                auth.value = AuthState.WaitQr(link = state.link ?: "")
            }
            is TdApi.AuthorizationStateWaitEmailAddress,
            is TdApi.AuthorizationStateWaitEmailCode -> {
                auth.value = AuthState.Error(
                    "This account uses email login. Sign in once in the official Telegram app first, then return here.",
                )
            }
            is TdApi.AuthorizationStateWaitRegistration -> {
                auth.value = AuthState.Error("This Telegram account is not registered yet. Sign up in Telegram first.")
            }
            is TdApi.AuthorizationStateWaitPremiumPurchase -> {
                auth.value = AuthState.Error("Telegram requires a premium purchase to continue login.")
            }
            is TdApi.AuthorizationStateReady -> fetchMeAndMarkReady()
            is TdApi.AuthorizationStateLoggingOut -> Unit
            is TdApi.AuthorizationStateClosing, is TdApi.AuthorizationStateClosed -> {
                if (loggingOut) {
                    loggingOut = false
                    recreateClient()
                } else {
                    // TDLib closed unexpectedly — bring it back.
                    recreateClient()
                }
            }
            else -> Unit
        }
    }

    private fun describeCodeType(type: TdApi.AuthenticationCodeType?): String = when (type) {
        is TdApi.AuthenticationCodeTypeTelegramMessage -> "telegram"
        is TdApi.AuthenticationCodeTypeSms -> "sms"
        is TdApi.AuthenticationCodeTypeCall -> "call"
        is TdApi.AuthenticationCodeTypeFlashCall -> "flashcall"
        is TdApi.AuthenticationCodeTypeMissedCall -> "missedcall"
        is TdApi.AuthenticationCodeTypeFragment -> "fragment"
        else -> "telegram"
    }

    private fun sendTdlibParameters() {
        if (client == null) {
            pendingTdlibParameters = true
            return
        }
        val ctx = appContext ?: return
        val bot = AppPrefs.get(ctx).loadBot()
        val apiId = if (bot.apiIdOverride > 0) bot.apiIdOverride else DEFAULT_API_ID
        val apiHash = bot.apiHashOverride.trim().ifBlank { DEFAULT_API_HASH }
        val dbDir = File(ctx.filesDir, "tdlib/db")
        val filesDir = File(ctx.filesDir, "tdlib/files")
        val params = TdApi.SetTdlibParameters(
            false,
            dbDir.absolutePath,
            filesDir.absolutePath,
            null,
            true,
            true,
            true,
            false,
            apiId,
            apiHash,
            "ru",
            Build.MODEL ?: "Android",
            "Android ${Build.VERSION.RELEASE}",
            "TG AI 1.3.0",
        )
        client?.send(params) { result ->
            if (result is TdApi.Error) {
                Log.w(TAG, "SetTdlibParameters error: ${result.message}")
                auth.value = AuthState.Error("Telegram init error: ${result.message}")
            }
        }
    }

    private fun fetchMeAndMarkReady() {
        client?.send(TdApi.GetMe()) { result ->
            if (result is TdApi.User) {
                rememberUser(result)
                auth.value = AuthState.Ready(
                    userId = result.id,
                    name = userDisplayName(result),
                    username = result.usernames?.activeUsernames?.firstOrNull() ?: result.usernames?.editableUsername ?: "",
                )
            } else {
                auth.value = AuthState.Ready(0L, "Telegram", "")
            }
        }
    }

    private fun recreateClient() {
        scope.launch {
            synchronized(this@TelegramEngine) { client = null }
            val ctx = appContext
            if (ctx != null) {
                init(ctx)
            } else {
                auth.value = AuthState.Loading
            }
        }
    }

    // -------------------------------------------------------------- auth actions

    suspend fun submitPhone(phone: String): String? {
        val settings = TdApi.PhoneNumberAuthenticationSettings(false, false, false, false, false, null, null)
        val res = request(TdApi.SetAuthenticationPhoneNumber(phone.trim(), settings))
        return (res as? TdApi.Error)?.message
    }

    suspend fun submitCode(code: String): String? {
        val res = request(TdApi.CheckAuthenticationCode(code.trim()))
        return (res as? TdApi.Error)?.message
    }

    suspend fun submitPassword(password: String): String? {
        val res = request(TdApi.CheckAuthenticationPassword(password))
        return (res as? TdApi.Error)?.message
    }

    suspend fun requestQrLogin(): String? {
        val res = request(TdApi.RequestQrCodeAuthentication(null))
        return (res as? TdApi.Error)?.message
    }

    fun logout() {
        loggingOut = true
        auth.value = AuthState.Loading
        client?.send(TdApi.LogOut()) { result ->
            if (result is TdApi.Error) {
                loggingOut = false
                Log.w(TAG, "LogOut error: ${result.message}")
            }
        }
    }

    // ------------------------------------------------------------ request bridge

    private suspend fun request(function: TdApi.Function<*>): TdApi.Object = suspendCancellableCoroutine { cont ->
        val c = client
        if (c == null) {
            if (cont.isActive) cont.resume(TdApi.Error(503, "Telegram client is not initialized"))
            return@suspendCancellableCoroutine
        }
        try {
            c.send(function) { result ->
                if (cont.isActive) cont.resume(result)
            }
        } catch (t: Throwable) {
            if (cont.isActive) cont.resume(TdApi.Error(500, t.message ?: "TDLib send failed"))
        }
    }

    // ------------------------------------------------------------- chat catalog

    fun userDisplayName(u: TdApi.User): String {
        val full = (u.firstName.orEmpty() + " " + u.lastName.orEmpty()).trim()
        if (full.isNotBlank()) return full
        val username = u.usernames?.activeUsernames?.firstOrNull()
        if (!username.isNullOrBlank()) return username
        return "id${u.id}"
    }

    fun personLine(u: TdApi.User): String {
        val name = userDisplayName(u)
        val username = u.usernames?.activeUsernames?.firstOrNull()
        val b = StringBuilder(name).append(" (id ").append(u.id)
        if (!username.isNullOrBlank()) b.append(", @").append(username)
        b.append(")")
        return b.toString()
    }

    fun rememberUser(u: TdApi.User) {
        if (u.id != 0L) users[u.id] = u
    }

    fun rememberChat(chat: TdApi.Chat) {
        if (chat.id != 0L) chats[chat.id] = chat
        users[chat.id]?.let { }
    }

    fun cachedUser(id: Long): TdApi.User? = users[id]
    fun cachedChat(id: Long): TdApi.Chat? = chats[id]

    suspend fun getChat(id: Long): TdApi.Chat? {
        chats[id]?.let { return it }
        val res = request(TdApi.GetChat(id))
        return (res as? TdApi.Chat)?.also { rememberChat(it) }
    }

    suspend fun getUser(id: Long): TdApi.User? {
        users[id]?.let { return it }
        val res = request(TdApi.GetUser(id))
        return (res as? TdApi.User)?.also { rememberUser(it) }
    }

    suspend fun currentMe(): TdApi.User? {
        val res = request(TdApi.GetMe())
        return (res as? TdApi.User)?.also { rememberUser(it) }
    }

    fun kindOf(chat: TdApi.Chat): ChatKind = when (val type = chat.type) {
        is TdApi.ChatTypePrivate -> ChatKind.PRIVATE
        is TdApi.ChatTypeBasicGroup -> ChatKind.GROUP
        is TdApi.ChatTypeSupergroup -> if (type.isChannel) ChatKind.CHANNEL else ChatKind.SUPERGROUP
        is TdApi.ChatTypeSecret -> ChatKind.PRIVATE
        else -> ChatKind.UNKNOWN
    }

    suspend fun chatInfoOf(chat: TdApi.Chat): ChatInfo {
        val kind = kindOf(chat)
        var username: String? = null
        var isBot = false
        if (chat.type is TdApi.ChatTypePrivate) {
            val uid = (chat.type as TdApi.ChatTypePrivate).userId
            val u = getUser(uid)
            if (u != null) {
                username = u.usernames?.activeUsernames?.firstOrNull()
                isBot = u.type is TdApi.UserTypeBot
            }
        }
        return ChatInfo(
            id = chat.id,
            title = chat.title.ifBlank { if (kind == ChatKind.PRIVATE) "Chat ${chat.id}" else "Chat" },
            kind = kind,
            username = username,
            isBot = isBot,
        )
    }

    /** Loads the main chat list (private chats and groups) for the in-app picker. */
    suspend fun loadChatList(limit: Int = 100): List<ChatInfo> {
        runCatching { request(TdApi.LoadChats(TdApi.ChatListMain(), limit)) }
        val chatsResult = request(TdApi.GetChats(TdApi.ChatListMain(), limit))
        val ids = (chatsResult as? TdApi.Chats)?.chatIds ?: return emptyList()
        val out = ArrayList<ChatInfo>()
        for (id in ids) {
            val chat = getChat(id) ?: continue
            val info = chatInfoOf(chat)
            if (info.kind == ChatKind.UNKNOWN || info.kind == ChatKind.CHANNEL) continue
            out.add(info)
        }
        return out
    }

    suspend fun resolveUsername(raw: String): ChatInfo? {
        val username = raw.trim().removePrefix("@").removePrefix("https://t.me/").removePrefix("t.me/")
        if (username.isBlank()) return null
        val res = request(TdApi.SearchPublicChat(username))
        val chat = res as? TdApi.Chat ?: return null
        rememberChat(chat)
        return chatInfoOf(chat)
    }

    /** Fetches up to [limit] recent messages (newest first), paginating through TDLib pages of 100. */
    suspend fun getChatHistory(chatId: Long, limit: Int): List<TdApi.Message> {
        val target = limit.coerceIn(1, 2000)
        val found = LinkedHashMap<Long, TdApi.Message>()
        var fromId = 0L
        var guard = 0
        while (found.size < target && guard < 40) {
            guard++
            val remaining = (target - found.size).coerceAtMost(100)
            val res = request(TdApi.GetChatHistory(chatId, fromId, 0, remaining, false))
            val batch = (res as? TdApi.Messages)?.messages?.toList() ?: break
            if (batch.isEmpty()) break
            var added = 0
            for (m in batch) {
                if (!found.containsKey(m.id)) {
                    found[m.id] = m
                    added++
                }
            }
            val oldest = batch.minOfOrNull { it.id } ?: break
            if (oldest == 0L || oldest == fromId) break
            fromId = oldest
            if (added == 0 || batch.size < remaining) break
        }
        return found.values.sortedByDescending { it.id }
    }

    /** Plain text of a message (text or caption); empty for media without a caption. */
    fun textOf(message: TdApi.Message): String = when (val c = message.content) {
        is TdApi.MessageText -> c.text?.text ?: ""
        is TdApi.MessagePhoto -> c.caption?.text ?: ""
        is TdApi.MessageDocument -> c.caption?.text ?: ""
        else -> ""
    }

    /** Text for the chat thread UI, with a readable placeholder for media. */
    fun displayTextOf(message: TdApi.Message, lang: String): String {
        val text = textOf(message).trim()
        if (text.isNotEmpty()) return text
        return when (message.content) {
            is TdApi.MessagePhoto -> if (lang == "en") "[photo]" else "[фото]"
            is TdApi.MessageDocument -> {
                val name = (message.content as TdApi.MessageDocument).document?.fileName.orEmpty()
                if (name.isNotBlank()) "[${if (lang == "en") "file" else "файл"}: $name]" else if (lang == "en") "[file]" else "[файл]"
            }
            is TdApi.MessageSticker -> if (lang == "en") "[sticker]" else "[стикер]"
            is TdApi.MessageVoiceNote -> if (lang == "en") "[voice]" else "[голосовое]"
            is TdApi.MessageVideo -> if (lang == "en") "[video]" else "[видео]"
            else -> if (lang == "en") "[service message]" else "[служебное сообщение]"
        }
    }

    suspend fun senderDisplayName(message: TdApi.Message): String {
        return when (val s = message.senderId) {
            is TdApi.MessageSenderUser -> {
                val u = getUser(s.userId)
                if (u != null) userDisplayName(u) else "id${s.userId}"
            }
            is TdApi.MessageSenderChat -> getChat(s.chatId)?.title ?: "chat${s.chatId}"
            else -> "?"
        }
    }

    // ---------------------------------------------------------------- sending

    suspend fun sendMessage(chatId: Long, text: String): TdApi.Object {
        val content = TdApi.InputMessageText(TdApi.FormattedText(text, emptyArray()), null, false)
        return request(TdApi.SendMessage(chatId, null, null, null, null, content))
    }

    suspend fun sendTyping(chatId: Long) {
        request(TdApi.SendChatAction(chatId, null, "", TdApi.ChatActionTyping()))
    }

    /** Sends a generated picture as a photo message with an optional caption. */
    suspend fun sendPhotoMessage(chatId: Long, filePath: String, caption: String): TdApi.Object {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        val width = bounds.outWidth.coerceAtLeast(1)
        val height = bounds.outHeight.coerceAtLeast(1)
        val inputFile = TdApi.InputFileLocal(filePath)
        val inputPhoto = TdApi.InputPhoto(inputFile, null, null, IntArray(0), width, height)
        val content = TdApi.InputMessagePhoto(
            inputPhoto,
            TdApi.FormattedText(caption, emptyArray()),
            false,
            null,
            false,
        )
        return request(TdApi.SendMessage(chatId, null, null, null, null, content))
    }

    suspend fun editMessageText(chatId: Long, messageId: Long, newText: String): TdApi.Object {
        val content = TdApi.InputMessageText(TdApi.FormattedText(newText, emptyArray()), null, false)
        return request(TdApi.EditMessageText(chatId, messageId, null, content))
    }

    suspend fun deleteMessage(chatId: Long, messageId: Long): TdApi.Object {
        return request(TdApi.DeleteMessages(chatId, longArrayOf(messageId), true))
    }

    // ---------------------------------------------------------------- pictures

    fun imageFileFromMessage(message: TdApi.Message, maxBytes: Long): TdApi.File? {
        return when (val content = message.content) {
            is TdApi.MessagePhoto -> {
                val sizes = content.photo?.sizes ?: return null
                var best: TdApi.PhotoSize? = null
                var bestArea = -1L
                for (s in sizes) {
                    val f = s.photo ?: continue
                    if (f.id == 0) continue
                    if (f.size > 0 && f.size > 25L * 1024 * 1024) continue
                    val area = s.width.toLong() * s.height.toLong()
                    if (area >= bestArea) {
                        bestArea = area
                        best = s
                    }
                }
                best?.photo
            }
            is TdApi.MessageDocument -> {
                val doc = content.document ?: return null
                val f = doc.document ?: return null
                if (!doc.mimeType.orEmpty().startsWith("image/")) return null
                if (f.size > 25L * 1024 * 1024) return null
                f
            }
            else -> null
        }
    }

    suspend fun downloadImageDataUrl(message: TdApi.Message, maxBytes: Long): String? {
        val file = imageFileFromMessage(message, maxBytes) ?: return null
        val path = ensureFileDownloaded(file) ?: return null
        return ImageTools.fileToDataUrl(path, maxBytes)
    }

    /** File id of a small avatar for a chat (private chat uses the person's profile photo). */
    fun chatAvatarFileId(chatId: Long): Int? {
        val chat = chats[chatId] ?: return null
        val photo = chat.photo ?: return null
        val small = photo.small?.id ?: 0
        if (small != 0) return small
        val big = photo.big?.id ?: 0
        return if (big != 0) big else null
    }

    /** File id of a person's profile avatar. */
    fun userAvatarFileId(userId: Long): Int? {
        val user = users[userId] ?: return null
        val photo = user.profilePhoto ?: return null
        val small = photo.small?.id ?: 0
        if (small != 0) return small
        val big = photo.big?.id ?: 0
        return if (big != 0) big else null
    }

    suspend fun chatAvatarPath(chatId: Long): String? {
        val chat = getChat(chatId) ?: return null
        val photo = chat.photo ?: return null
        val fileId = photo.small?.id?.takeIf { it != 0 }
            ?: photo.big?.id?.takeIf { it != 0 }
            ?: return null
        return downloadFileById(fileId, 20_000)
    }

    suspend fun userAvatarPath(userId: Long): String? {
        val user = getUser(userId) ?: return null
        val photo = user.profilePhoto ?: return null
        val fileId = photo.small?.id?.takeIf { it != 0 }
            ?: photo.big?.id?.takeIf { it != 0 }
            ?: return null
        return downloadFileById(fileId, 20_000)
    }

    /**
     * Picks a preview-sized image file for a message (photo or image document) so the in-app
     * chat thread can render it. Returns null for messages without an image.
     */
    fun messageImagePreviewFileId(message: TdApi.Message): Int? {
        return when (val content = message.content) {
            is TdApi.MessagePhoto -> {
                val sizes = content.photo?.sizes ?: return null
                val downloaded = sizes.firstOrNull {
                    it.photo?.local?.isDownloadingCompleted == true && !it.photo?.local?.path.isNullOrBlank()
                }
                if (downloaded?.photo != null) {
                    downloaded.photo.id
                } else {
                    val candidates = sizes.filter { it.photo != null && it.photo.id != 0 && it.width > 0 && it.height > 0 }
                    val target = candidates
                        .filter { maxOf(it.width, it.height) >= 640 }
                        .minByOrNull { it.width.toLong() * it.height.toLong() }
                        ?: candidates.maxByOrNull { it.width.toLong() * it.height.toLong() }
                    target?.photo?.id
                }
            }
            is TdApi.MessageDocument -> {
                val document = content.document ?: return null
                if (!document.mimeType.orEmpty().startsWith("image/")) return null
                document.document?.id?.takeIf { it != 0 }
            }
            else -> null
        }
    }

    /** Downloads a TDLib file by id and returns its local path (null on failure/timeout). */
    suspend fun downloadFileById(fileId: Int, timeoutMs: Long = 30_000): String? {
        if (fileId == 0) return null
        val deferred = CompletableDeferred<TdApi.File>()
        fileWaiters[fileId] = deferred
        val res = request(TdApi.DownloadFile(fileId, 1, 0, 0, true))
        val updated = res as? TdApi.File
        val readyPath = updated?.local
            ?.takeIf { it.isDownloadingCompleted && !it.path.isNullOrBlank() }
            ?.path
        if (readyPath != null) {
            fileWaiters.remove(fileId)
            return readyPath
        }
        val done = withTimeoutOrNull(timeoutMs) { deferred.await() } ?: updated
        fileWaiters.remove(fileId)
        val local = done?.local
        return if (local != null && local.isDownloadingCompleted) local.path?.takeIf { it.isNotBlank() } else null
    }

    private suspend fun ensureFileDownloaded(file: TdApi.File): String? {
        val local = file.local
        if (local != null && local.isDownloadingCompleted && !local.path.isNullOrBlank()) return local.path
        val deferred = CompletableDeferred<TdApi.File>()
        fileWaiters[file.id] = deferred
        val res = request(TdApi.DownloadFile(file.id, 1, 0, 0, true))
        val updated = res as? TdApi.File
        if (updated?.local?.isDownloadingCompleted == true && !updated.local?.path.isNullOrBlank()) {
            fileWaiters.remove(file.id)
            return updated.local?.path
        }
        val done = withTimeoutOrNull(45_000) { deferred.await() } ?: updated
        fileWaiters.remove(file.id)
        val doneLocal = done?.local
        return if (doneLocal != null && doneLocal.isDownloadingCompleted) doneLocal.path?.takeIf { it.isNotBlank() } else null
    }
}
