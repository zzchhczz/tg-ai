package com.tgai.app.data

import android.content.Context
import java.util.Locale

/**
 * All app data lives in one private SharedPreferences file as JSON.
 * No database, no cloud sync, no accounts besides your own Telegram session in TDLib.
 */
class AppPrefs private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val sp = appContext.getSharedPreferences("tg_ai_prefs", Context.MODE_PRIVATE)

    @Volatile
    var revision: Long = 0L
        private set

    private var settingsCache: AppSettings? = null
    private var aiCache: AiConfig? = null
    private var botCache: BotConfig? = null

    private fun bump() {
        revision += 1
    }

    private fun systemLanguage(): String =
        if (Locale.getDefault().language.equals("ru", ignoreCase = true)) "ru" else "en"

    // ------------------------------------------------------------ AppSettings

    @Synchronized
    fun loadSettings(): AppSettings {
        settingsCache?.let { return it }
        val parsed = ConfigCodec.settingsFromJson(sp.getString(KEY_SETTINGS, null)) ?: AppSettings()
        val withLang = if (parsed.language.isBlank()) parsed.copy(language = systemLanguage()) else parsed
        settingsCache = withLang
        return withLang
    }

    @Synchronized
    fun saveSettings(settings: AppSettings) {
        sp.edit().putString(KEY_SETTINGS, ConfigCodec.settingsToJson(settings).toString()).apply()
        settingsCache = settings
        bump()
    }

    // ---------------------------------------------------------------- AiConfig

    @Synchronized
    fun loadAi(): AiConfig {
        aiCache?.let { return it }
        val parsed = ConfigCodec.aiFromJson(sp.getString(KEY_AI, null)) ?: AiConfig()
        aiCache = parsed
        return parsed
    }

    @Synchronized
    fun saveAi(ai: AiConfig) {
        val norm = ai.normalized()
        sp.edit().putString(KEY_AI, ConfigCodec.aiToJson(norm).toString()).apply()
        aiCache = norm
        bump()
    }

    // --------------------------------------------------------------- BotConfig

    @Synchronized
    fun loadBot(): BotConfig {
        botCache?.let { return it }
        val parsed = ConfigCodec.botFromJson(sp.getString(KEY_BOT, null)) ?: BotConfig()
        botCache = parsed
        return parsed
    }

    @Synchronized
    fun saveBot(bot: BotConfig) {
        val norm = bot.normalized()
        sp.edit().putString(KEY_BOT, ConfigCodec.botToJson(norm).toString()).apply()
        botCache = norm
        bump()
    }

    @Synchronized
    fun setBotRunning(running: Boolean) {
        val updated = loadBot().copy(botRunning = running)
        saveBot(updated)
    }

    @Synchronized
    fun resetAllKeepingLogin() {
        sp.edit()
            .remove(KEY_SETTINGS)
            .remove(KEY_AI)
            .remove(KEY_BOT)
            .apply()
        settingsCache = null
        aiCache = null
        botCache = null
        bump()
    }

    companion object {
        private const val KEY_SETTINGS = "settings_v1"
        private const val KEY_AI = "ai_v1"
        private const val KEY_BOT = "bot_v1"

        @Volatile
        private var instance: AppPrefs? = null

        fun get(context: Context): AppPrefs =
            instance ?: synchronized(this) {
                instance ?: AppPrefs(context).also { instance = it }
            }
    }
}
