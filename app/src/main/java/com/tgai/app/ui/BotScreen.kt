package com.tgai.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tgai.app.data.t
import com.tgai.app.telegram.AuthState
import com.tgai.app.telegram.BotLog
import com.tgai.app.telegram.BotLogic
import com.tgai.app.telegram.BotRuntime
import com.tgai.app.telegram.TelegramEngine
import com.tgai.app.ui.theme.LocalGlassColors

private fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 33) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

@Composable
fun BotScreen(
    vm: AppViewModel,
    onOpenLogin: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLog: () -> Unit,
    onOpenAiTab: () -> Unit,
    onOpenChatsTab: () -> Unit,
) {
    val c = LocalGlassColors.current
    val context = LocalContext.current
    val auth by TelegramEngine.auth.collectAsState()
    val connection by TelegramEngine.connection.collectAsState()
    val running by BotRuntime.running.collectAsState()
    val stats by BotRuntime.stats.collectAsState()
    val logEntries by BotLog.entries.collectAsState()
    val ready = auth as? AuthState.Ready

    var notifGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted
    }
    LaunchedEffect(Unit) { notifGranted = hasNotificationPermission(context) }

    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryIgnored = isBatteryOptimizationIgnored(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val telegramDone = ready != null
    val aiDone = vm.ai.isConfigured
    val chatsDone = BotLogic.allowedChatCount(vm.bot) > 0
    val allDone = telegramDone && aiDone && chatsDone

    fun startOrExplain() {
        when {
            !telegramDone -> onOpenLogin()
            !aiDone -> onOpenAiTab()
            else -> vm.startBot()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(
            title = t("app_name"),
            subtitle = t("bot_header_sub"),
            trailing = {
                GlassIconButton(
                    icon = Icons.Rounded.MenuBook,
                    contentDescription = t("guide_open"),
                    onClick = onOpenGuide,
                )
            },
        )
        Spacer(Modifier.height(14.dp))

        Reveal(index = 0) {
        // ---------------------------------------------------------- account
        if (ready != null) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(16.dp),
                shape = RoundedCornerShape(26.dp),
                onClick = onOpenLogin,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(c.accent.copy(alpha = 0.16f))
                            .border(1.dp, c.accent.copy(alpha = 0.35f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = ready.name.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = c.accent,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = t("bot_logged_as"),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                        )
                        Text(
                            text = ready.name + if (ready.username.isNotBlank()) " · @${ready.username}" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = c.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (connection) {
                                            "ready" -> Color(0xFF34D399)
                                            "connecting", "updating" -> Color(0xFFFBBF24)
                                            else -> c.danger
                                        },
                                    ),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = t(
                                    when (connection) {
                                        "ready" -> "status_ready"
                                        "updating" -> "status_updating"
                                        "connecting" -> "status_connecting"
                                        "waiting" -> "status_waiting"
                                        else -> "status_offline"
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                }
            }
        } else {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(16.dp),
                shape = RoundedCornerShape(26.dp),
                highlight = c.accent.copy(alpha = 0.5f),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(
                        icon = Icons.Rounded.Send,
                        tint = c.accent,
                        background = c.accent.copy(alpha = 0.15f),
                        size = 44.dp,
                        iconSize = 22.dp,
                        shape = RoundedCornerShape(14.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t("bot_not_logged_title"), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(t("bot_not_logged_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryButton(
                    text = t("login_relogin"),
                    onClick = onOpenLogin,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Send,
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        }

        Reveal(index = 1) {
        // ---------------------------------------------------------- hero
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(18.dp),
            shape = RoundedCornerShape(28.dp),
            highlight = if (running) c.accent.copy(alpha = 0.75f) else null,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (running) c.accent.copy(alpha = 0.18f) else c.surface)
                        .border(0.8.dp, if (running) c.accent.copy(alpha = 0.45f) else c.cardBorder, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(if (running) Color(0xFF34D399) else c.textTertiary),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = t(if (running) "status_running" else "status_stopped"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = c.textPrimary,
                    )
                    Text(
                        text = if (running) {
                            t("bot_replies_hour") + ": " + stats.repliesHour
                        } else {
                            t("bot_start_bot")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCell(
                    value = stats.activeChats.toString(),
                    label = t("bot_chats_active"),
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    value = stats.repliesHour.toString(),
                    label = t("bot_replies_hour"),
                    modifier = Modifier.weight(1f),
                )
                StatCell(
                    value = stats.repliesToday.toString(),
                    label = t("bot_replies_today"),
                    modifier = Modifier.weight(1f),
                )
            }
            if (stats.lastReplyText.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.accent.copy(alpha = 0.08f))
                        .border(0.7.dp, c.accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                ) {
                    Text(
                        text = t("bot_last_reply") + " · " + stats.lastReplyChat,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.accentSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stats.lastReplyText,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            if (running) {
                SecondaryButton(
                    text = t("bot_stop_bot"),
                    onClick = { vm.stopBot() },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Stop,
                )
            } else {
                PrimaryButton(
                    text = t("bot_start_bot"),
                    onClick = { startOrExplain() },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.PlayArrow,
                )
                if (!telegramDone || !aiDone) {
                    Spacer(Modifier.height(8.dp))
                    InfoNote(
                        text = t(if (!telegramDone) "bot_need_login" else "bot_need_ai"),
                        tint = c.danger,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        }

        Reveal(index = 2) {
        // ---------------------------------------------------------- setup
        if (!allDone) {
            SectionLabel(text = t("bot_setup_title"))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(10.dp),
                shape = RoundedCornerShape(24.dp),
            ) {
                SetupStepRow(
                    done = telegramDone,
                    title = t("setup_step_telegram"),
                    onClick = onOpenLogin,
                )
                SetupStepRow(
                    done = aiDone,
                    title = t("setup_step_ai"),
                    onClick = onOpenAiTab,
                )
                SetupStepRow(
                    done = chatsDone,
                    title = t("setup_step_chats"),
                    subtitle = if (!chatsDone) t("setup_chats_optional") else null,
                    onClick = onOpenChatsTab,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        }

        Reveal(index = 3) {
        // ---------------------------------------------------------- permissions
        SectionLabel(text = t("perm_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(14.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                IconBubble(
                    icon = Icons.Rounded.Notifications,
                    tint = c.accent,
                    background = c.accent.copy(alpha = 0.12f),
                    size = 38.dp,
                    iconSize = 19.dp,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(t("perm_notif"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(t("perm_notif_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (notifGranted) {
                PillBadge(text = t("perm_granted"), color = c.success)
            } else {
                SecondaryButton(
                    text = t("perm_notif_grant"),
                    onClick = {
                        if (Build.VERSION.SDK_INT >= 33) {
                            runCatching { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        } else {
                            notifGranted = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Top) {
                IconBubble(
                    icon = Icons.Rounded.BatteryChargingFull,
                    tint = Color(0xFFFBBF24),
                    background = Color(0xFFFBBF24).copy(alpha = 0.12f),
                    size = 38.dp,
                    iconSize = 19.dp,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(t("perm_battery"), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(t("perm_battery_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (batteryIgnored) {
                PillBadge(text = t("perm_battery_granted"), color = c.success)
            } else {
                InfoNote(text = t("perm_battery_limited"), tint = c.danger)
                Spacer(Modifier.height(4.dp))
                SecondaryButton(
                    text = t("perm_battery_open"),
                    onClick = {
                        val request = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}"),
                        )
                        val opened = runCatching {
                            context.startActivity(request)
                            true
                        }.getOrDefault(false)
                        if (!opened) {
                            val openedList = runCatching {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                true
                            }.getOrDefault(false)
                            if (!openedList) {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${context.packageName}"),
                                        ),
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    compact = true,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        }

        Reveal(index = 4) {
        // ---------------------------------------------------------- journal
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(text = t("recent_log"), modifier = Modifier.weight(1f))
            Text(
                text = t("open_journal"),
                style = MaterialTheme.typography.labelMedium,
                color = c.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenLog)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(12.dp),
            shape = RoundedCornerShape(24.dp),
        ) {
            if (logEntries.isEmpty()) {
                Text(
                    text = t("log_empty_desc"),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    logEntries.take(4).forEach { entry ->
                        LogRow(entry = entry)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = t("log_title"),
                onClick = onOpenLog,
                modifier = Modifier.fillMaxWidth(),
                compact = true,
            )
        }
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SetupStepRow(
    done: Boolean,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (done) c.success.copy(alpha = 0.18f) else c.surface)
                .border(1.dp, if (done) c.success.copy(alpha = 0.6f) else c.cardBorderStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = c.success,
                    modifier = Modifier.size(15.dp),
                )
            } else {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.titleMedium,
                    color = c.textTertiary,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
            }
        }
        Text(
            text = t(if (done) "setup_done" else "setup_todo"),
            style = MaterialTheme.typography.labelSmall,
            color = if (done) c.success else c.accent,
        )
    }
}
