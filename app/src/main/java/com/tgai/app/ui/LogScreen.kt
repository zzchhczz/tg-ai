package com.tgai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Article
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tgai.app.data.t
import com.tgai.app.telegram.BotLog
import com.tgai.app.telegram.LogEntry
import com.tgai.app.ui.theme.LocalGlassColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogScreen(onBack: () -> Unit) {
    val c = LocalGlassColors.current
    val entries by BotLog.entries.collectAsState()

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            SubScreenHeader(
                title = t("log_title"),
                onBack = onBack,
                trailing = {
                    if (entries.isNotEmpty()) {
                        TextButton(onClick = { BotLog.clear() }) {
                            Text(t("log_clear"), style = MaterialTheme.typography.labelMedium, color = c.accent)
                        }
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
            if (entries.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Rounded.Article,
                    title = t("log_empty_title"),
                    description = t("log_empty_desc"),
                    modifier = Modifier.padding(top = 20.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                ) {
                    items(entries, key = { it.time.toString() + it.text.hashCode() + it.level.name }) { entry ->
                        LogRow(entry = entry, modifier = Modifier.animateItem())
                    }
                }
            }
        }
    }
}

@Composable
fun LogRow(entry: LogEntry, modifier: Modifier = Modifier) {
    val c = LocalGlassColors.current
    val time = remember(entry.time) {
        runCatching { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(entry.time)) }.getOrDefault("")
    }
    val dotColor = when (entry.level) {
        LogEntry.Level.OK -> c.success
        LogEntry.Level.WARN -> Color(0xFFFBBF24)
        LogEntry.Level.ERROR -> c.danger
        LogEntry.Level.DEBUG -> c.textTertiary
        else -> c.accentSecondary
    }
    val levelLabel = when (entry.level) {
        LogEntry.Level.OK -> "OK"
        LogEntry.Level.WARN -> "WARN"
        LogEntry.Level.ERROR -> "ERR"
        LogEntry.Level.DEBUG -> "DBG"
        else -> "INFO"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.surface.copy(alpha = if (c.isLight) 0.45f else 0.55f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = levelLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = dotColor,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = time,
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
            Spacer(Modifier.width(2.dp))
            Text(
                text = entry.text,
                style = MaterialTheme.typography.bodySmall,
                color = c.textPrimary,
            )
        }
    }
}
