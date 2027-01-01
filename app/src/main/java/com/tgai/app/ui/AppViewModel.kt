package com.tgai.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tgai.app.ai.AiClient
import com.tgai.app.ai.AiUsage
import com.tgai.app.data.AiConfig
import com.tgai.app.data.AiDefaults
import com.tgai.app.data.AppPrefs
import com.tgai.app.data.AppSettings
import com.tgai.app.data.BotConfig
import com.tgai.app.data.ConfigCodec
import com.tgai.app.data.PaletteId
import com.tgai.app.data.StyleMode
import com.tgai.app.data.tr
import com.tgai.app.service.BotService
import com.tgai.app.telegram.BotLogic
import com.tgai.app.telegram.BotRuntime
import com.tgai.app.telegram.ChatInfo
import com.tgai.app.telegram.ChatTurn
import com.tgai.app.telegram.TelegramEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface TestState {
    data object Idle : TestState
    data object Loading : TestState
    data class Ok(val reply: String) : TestState
    data class Fail(val message: String) : TestState
}

sealed interface SandboxState {
    data object Idle : SandboxState
    data object Loading : SandboxState
    data class Done(val raw: String, val finalText: String, val usage: AiUsage, val ms: Long) : SandboxState
    data class Fail(val message: String) : SandboxState
}

sealed interface ModelsState {
    data object Idle : ModelsState
    data object Loading : ModelsState
    data class Loaded(val models: List<String>, val warning: String? = null) : ModelsState
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = AppPrefs.get(app)

    var settings by mutableStateOf(prefs.loadSettings())
        private set
    var ai by mutableStateOf(prefs.loadAi())
        private set
    var bot by mutableStateOf(prefs.loadBot())
        private set

    var authBusy by mutableStateOf(false)
        private set
    var authError by mutableStateOf<String?>(null)
        private set
    var testState by mutableStateOf<TestState>(TestState.Idle)
        private set
    var sandboxState by mutableStateOf<SandboxState>(SandboxState.Idle)
        private set
    var modelsState by mutableStateOf<ModelsState>(ModelsState.Idle)
        private set

    private val lang: String get() = settings.language

    init {
        BotRuntime.reload(app)
    }

    // -------------------------------------------------------------- settings

    fun updateSettings(newSettings: AppSettings) {
        prefs.saveSettings(newSettings)
        settings = newSettings
    }

    fun updateAi(newAi: AiConfig) {
        prefs.saveAi(newAi)
        ai = prefs.loadAi()
        BotRuntime.reload(getApplication())
    }

    fun updateBot(newBot: BotConfig) {
        prefs.saveBot(newBot)
        bot = prefs.loadBot()
        BotRuntime.reload(getApplication())
    }

    fun setStyle(style: StyleMode) {
        val current = settings.palette
        val palette = when (style) {
            StyleMode.FROSTED_GLASS ->
                if (current == PaletteId.GLASS_DARK || current == PaletteId.CRIMSON) PaletteId.BLUE else current
            StyleMode.LIQUID_GLASS ->
                if (current == PaletteId.CRIMSON) PaletteId.GLASS_DARK else current
            StyleMode.MINIMAL ->
                if (current == PaletteId.GLASS_DARK) PaletteId.CRIMSON else current
        }
        updateSettings(settings.copy(style = style, palette = palette))
    }

    fun setPalette(palette: PaletteId) {
        updateSettings(settings.copy(palette = palette))
    }

    fun setLanguage(language: String) {
        updateSettings(settings.copy(language = language))
    }

    fun completeOnboarding() {
        updateSettings(settings.copy(onboarded = true))
    }

    fun resetAll() {
        BotRuntime.stop(getApplication())
        runCatching { BotService.stop(getApplication()) }
        prefs.resetAllKeepingLogin()
        settings = prefs.loadSettings()
        ai = prefs.loadAi()
        bot = prefs.loadBot()
        testState = TestState.Idle
        sandboxState = SandboxState.Idle
        modelsState = ModelsState.Idle
        authError = null
        BotRuntime.reload(getApplication())
    }

    fun clearAuthError() {
        authError = null
    }

    // ---------------------------------------------------------------- images

    private fun importImage(uri: Uri, prefix: String): String? {
        val app = getApplication<Application>()
        return try {
            val bytes = app.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val sourceLargest = max(bounds.outWidth, bounds.outHeight)
            if (sourceLargest <= 0) return null
            var sample = 1
            while (sourceLargest / sample > 2600) sample *= 2
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
            var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions) ?: return null
            val orientation = runCatching {
                ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            if (!matrix.isIdentity) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
            val largest = max(bitmap.width, bitmap.height)
            if (largest > 2000) {
                val scale = 2000f / largest
                bitmap = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                    (bitmap.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
            }
            val file = File(app.filesDir, "bg_${prefix}_${System.currentTimeMillis()}.jpg")
            file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out) }
            if (file.length() <= 0L) {
                runCatching { file.delete() }
                return null
            }
            file.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun importBackground(uri: Uri): Boolean {
        val path = importImage(uri, "app") ?: return false
        val old = settings.backgroundImagePath
        updateSettings(settings.copy(backgroundImagePath = path))
        if (!old.isNullOrBlank() && old != path) runCatching { File(old).delete() }
        return true
    }

    fun clearBackground() {
        val old = settings.backgroundImagePath
        updateSettings(settings.copy(backgroundImagePath = null))
        if (!old.isNullOrBlank()) runCatching { File(old).delete() }
    }

    fun importFont(uri: Uri): Boolean {
        val app = getApplication<Application>()
        val newFile = File(app.filesDir, "custom_font_${System.currentTimeMillis()}.ttf")
        return try {
            val input = app.contentResolver.openInputStream(uri) ?: return false
            input.use { source -> newFile.outputStream().use { target -> source.copyTo(target) } }
            if (newFile.length() <= 0L) {
                runCatching { newFile.delete() }
                return false
            }
            val old = settings.customFontPath
            updateSettings(
                settings.copy(
                    customFontPath = newFile.absolutePath,
                    fontChoice = com.tgai.app.data.FontChoice.CUSTOM,
                ),
            )
            if (!old.isNullOrBlank() && old != newFile.absolutePath) runCatching { File(old).delete() }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun resetFont() {
        val old = settings.customFontPath
        updateSettings(settings.copy(customFontPath = null, fontChoice = com.tgai.app.data.FontChoice.SERIF))
        if (!old.isNullOrBlank()) runCatching { File(old).delete() }
    }

    // -------------------------------------------------------------- Telegram

    private fun reportAuthError(err: String?) {
        if (!err.isNullOrBlank()) authError = err
    }

    fun loginWithPhone(phone: String) {
        authError = null
        viewModelScope.launch {
            authBusy = true
            val err = runCatching { TelegramEngine.submitPhone(phone) }.getOrElse { it.message ?: "error" }
            authBusy = false
            reportAuthError(err)
        }
    }

    fun submitCode(code: String) {
        authError = null
        viewModelScope.launch {
            authBusy = true
            val err = runCatching { TelegramEngine.submitCode(code) }.getOrElse { it.message ?: "error" }
            authBusy = false
            reportAuthError(err)
        }
    }

    fun submitPassword(password: String) {
        authError = null
        viewModelScope.launch {
            authBusy = true
            val err = runCatching { TelegramEngine.submitPassword(password) }.getOrElse { it.message ?: "error" }
            authBusy = false
            reportAuthError(err)
        }
    }

    fun loginWithQr() {
        authError = null
        viewModelScope.launch {
            authBusy = true
            val err = runCatching { TelegramEngine.requestQrLogin() }.getOrElse { it.message ?: "error" }
            authBusy = false
            reportAuthError(err)
        }
    }

    fun logoutTelegram() {
        authError = null
        if (BotRuntime.running.value) {
            BotRuntime.stop(getApplication())
            runCatching { BotService.stop(getApplication()) }
        }
        TelegramEngine.logout()
    }

    suspend fun resolveUsername(raw: String): ChatInfo? =
        withContext(Dispatchers.IO) { runCatching { TelegramEngine.resolveUsername(raw) }.getOrNull() }

    // --------------------------------------------------------------- AI calls

    fun testAi() {
        val cfg = ai
        viewModelScope.launch {
            testState = TestState.Loading
            val res = runCatching { AiClient.testConnection(cfg) }
            testState = res.fold(
                onSuccess = { TestState.Ok(it) },
                onFailure = { TestState.Fail(it.message ?: "error") },
            )
        }
    }

    fun runSandbox(text: String) {
        val cfg = ai
        val currentBot = bot
        val currentLang = languageForPrompt()
        viewModelScope.launch {
            sandboxState = SandboxState.Loading
            val started = SystemClock.elapsedRealtime()
            val res = runCatching {
                val system = BotRuntime.systemPromptSnapshot()
                val result = AiClient.chat(cfg, system, listOf(ChatTurn("user", text)))
                val finalText = BotLogic.sanitizeReply(result.text, currentBot.maxReplyChars, currentBot.humanClean)
                SandboxState.Done(result.text, finalText, result.usage, SystemClock.elapsedRealtime() - started)
            }
            sandboxState = res.getOrElse { SandboxState.Fail(it.message ?: "error") }
            if (currentLang.isBlank()) Unit
        }
    }

    private fun languageForPrompt(): String = settings.language

    fun fetchModels() {
        val cfg = ai
        modelsState = ModelsState.Loading
        viewModelScope.launch {
            val res = runCatching { AiClient.listModels(cfg) }
            modelsState = res.fold(
                onSuccess = { if (it.isEmpty()) ModelsState.Loaded(AiDefaults.modelPresets(cfg.provider), tr(lang, "ai_model_fetch_fail")) else ModelsState.Loaded(it) },
                onFailure = { ModelsState.Loaded(AiDefaults.modelPresets(cfg.provider), it.message ?: tr(lang, "ai_model_fetch_fail")) },
            )
        }
    }

    fun clearModelsState() {
        modelsState = ModelsState.Idle
    }

    // ---------------------------------------------------------------- export

    /** Copies settings JSON to the clipboard WITHOUT the API key. Returns false if clipboard failed. */
    fun exportSettings(): Boolean {
        val app = getApplication<Application>()
        val aiJson = ConfigCodec.aiToJson(ai).apply { remove("apiKey") }
        val root = JSONObject()
            .put("app", "TG AI")
            .put("version", "1.0.0")
            .put("settings", ConfigCodec.settingsToJson(settings))
            .put("ai", aiJson)
            .put("bot", ConfigCodec.botToJson(bot).put("botRunning", false))
        val clipboard = app.getSystemService(android.content.ClipboardManager::class.java) ?: return false
        return runCatching {
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TG AI settings", root.toString(2)))
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------ start

    fun restudy() {
        BotRuntime.reStudy(getApplication())
    }

    fun startBot() {
        BotService.start(getApplication())
    }

    fun stopBot() {
        BotService.stop(getApplication())
    }
}
