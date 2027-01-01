package com.tgai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgai.app.data.ChatRef
import com.tgai.app.ui.theme.LocalGlassColors
import kotlin.math.roundToInt

@Composable
fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    desc: String? = null,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = c.textPrimary,
            )
            if (!desc.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        GlassSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun SettingSlider(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    onChange: (Float) -> Unit,
    desc: String? = null,
    steps: Int = 0,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = c.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = valueText(local),
                style = MaterialTheme.typography.labelLarge,
                color = c.accent,
            )
        }
        if (!desc.isNullOrBlank()) {
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Slider(
            value = local.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = c.accent,
                activeTrackColor = c.accent,
                inactiveTrackColor = c.cardBorderStrong,
            ),
        )
    }
}

@Composable
fun SettingIntSlider(
    title: String,
    value: Int,
    range: IntRange,
    step: Int,
    onChange: (Int) -> Unit,
    desc: String? = null,
    suffix: String = "",
    modifier: Modifier = Modifier,
) {
    val safeStep = step.coerceAtLeast(1)
    val steps = (((range.last - range.first) / safeStep) - 1).coerceAtLeast(0)
    SettingSlider(
        title = title,
        value = value.toFloat(),
        valueRange = range.first.toFloat()..range.last.toFloat(),
        valueText = { v ->
            val snapped = (v / safeStep).roundToInt() * safeStep
            "${snapped.coerceIn(range.first, range.last)}$suffix"
        },
        onChange = { v ->
            val snapped = (v / safeStep).roundToInt() * safeStep
            onChange(snapped.coerceIn(range.first, range.last))
        },
        desc = desc,
        steps = steps,
        modifier = modifier,
    )
}

@Composable
fun ChatRefRow(
    title: String,
    subtitle: String? = null,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(0.7.dp, c.cardBorder, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        GlassIconButton(
            icon = Icons.Rounded.DeleteOutline,
            contentDescription = "Remove",
            onClick = onRemove,
            size = 34.dp,
            iconSize = 17.dp,
            tint = c.danger,
        )
    }
}

@Composable
fun ChatRefsCardList(
    refs: List<ChatRef>,
    kindLabel: @Composable (ChatRef) -> String,
    onRemove: (ChatRef) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        refs.forEach { ref ->
            ChatRefRow(
                title = ref.title.ifBlank { ref.id.toString() },
                subtitle = "${kindLabel(ref)} · id ${ref.id}",
                onRemove = { onRemove(ref) },
            )
        }
    }
}

@Composable
fun InfoNote(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    val c = LocalGlassColors.current
    val color = tint ?: c.textTertiary
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@Composable
fun PillBadge(text: String, modifier: Modifier = Modifier, color: Color? = null) {
    val c = LocalGlassColors.current
    val tint = color ?: c.accent
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.14f))
            .border(0.8.dp, tint.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    val c = LocalGlassColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.surface)
            .border(0.7.dp, c.cardBorder, RoundedCornerShape(16.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = c.textPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ActionRow(
    icon: ImageVector,
    title: String,
    desc: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    trailingText: String? = null,
) {
    val c = LocalGlassColors.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        padding = PaddingValues(14.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(
                icon = icon,
                tint = tint ?: c.accent,
                background = (tint ?: c.accent).copy(alpha = 0.14f),
                size = 40.dp,
                iconSize = 20.dp,
                shape = RoundedCornerShape(13.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                if (!desc.isNullOrBlank()) {
                    Text(
                        desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailingText != null) {
                Spacer(Modifier.width(8.dp))
                Text(trailingText, style = MaterialTheme.typography.labelMedium, color = c.accent)
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = c.textTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
