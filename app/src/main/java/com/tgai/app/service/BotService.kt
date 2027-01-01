package com.tgai.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tgai.app.MainActivity
import com.tgai.app.R
import com.tgai.app.data.AppPrefs
import com.tgai.app.data.tr
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.BotLog
import com.tgai.app.telegram.BotRuntime
import com.tgai.app.telegram.TelegramEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Keeps the bot alive in the background with an ongoing, silent notification. */
class BotService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                statusJob?.cancel()
                BotRuntime.stop(this)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                startForegroundCompat(buildNotification())
                statusJob?.cancel()
                statusJob = scope.launch {
                    val lang = AppPrefs.get(this@BotService).loadSettings().language
                    TelegramEngine.init(applicationContext)
                    if (TelegramEngine.auth.value !is AuthState.Ready) {
                        // Cold start (e.g. after reboot): wait for TDLib to restore the saved session.
                        val resolved = withTimeoutOrNull(45_000L) {
                            TelegramEngine.auth.first { it is AuthState.Ready || it is AuthState.NeedPhone || it is AuthState.Error }
                        }
                        if (resolved !is AuthState.Ready) {
                            BotLog.warn(tr(lang, "log_need_login"))
                            BotRuntime.stop(applicationContext)
                            ServiceCompat.stopForeground(this@BotService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            stopSelf()
                            return@launch
                        }
                    }
                    if (!BotRuntime.start(applicationContext)) {
                        ServiceCompat.stopForeground(this@BotService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@launch
                    }
                    observeAndNotify()
                }
                return START_STICKY
            }
        }
    }

    private fun observeAndNotify() {
        val previous = statusJob
        statusJob = null
        previous?.cancel()
        statusJob = scope.launch {
            combine(BotRuntime.stats, TelegramEngine.auth) { stats, auth -> stats to auth }
                .collect { (_, _) ->
                    if (BotRuntime.running.value) {
                        val manager = getSystemService(NotificationManager::class.java)
                        runCatching { manager?.notify(NOTIFICATION_ID, buildNotification()) }
                    }
                }
        }
    }

    override fun onDestroy() {
        statusJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun buildNotification(): Notification {
        val lang = AppPrefs.get(this).loadSettings().language
        val ready = TelegramEngine.auth.value as? AuthState.Ready
        val stats = BotRuntime.stats.value
        val running = BotRuntime.running.value
        val title = tr(lang, if (running) "status_running" else "status_connecting")
        val text = if (ready != null) {
            val handle = if (ready.username.isNotBlank()) " (@${ready.username})" else ""
            "${ready.name}$handle · ${tr(lang, "bot_chats_active")}: ${stats.activeChats} · ${tr(lang, "bot_replies_hour")}: ${stats.repliesHour}"
        } else {
            tr(lang, "status_connecting")
        }
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, BotService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bot)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openIntent)
            .setOngoing(running)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, tr(lang, "bot_stop_bot"), stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "tg_ai_bot"
        const val NOTIFICATION_ID = 7301
        const val ACTION_START = "com.tgai.app.action.START_BOT"
        const val ACTION_STOP = "com.tgai.app.action.STOP_BOT"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.bot_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.bot_channel_desc)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }

        fun start(context: Context) {
            val intent = Intent(context, BotService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BotService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
