package com.tgai.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tgai.app.data.AppPrefs

/** Restarts the bot after reboot or app update if it was running before. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val prefs = AppPrefs.get(context)
        if (prefs.loadBot().botRunning) {
            runCatching { BotService.start(context) }
        }
    }
}
