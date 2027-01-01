package com.tgai.app

import android.app.Application
import com.tgai.app.service.BotService
import com.tgai.app.telegram.TelegramEngine

class TgAiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        BotService.ensureChannel(this)
        // Bring TDLib up early so the saved Telegram session is restored while the UI opens.
        TelegramEngine.init(this)
    }
}
