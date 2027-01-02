package com.tgai.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.tgai.app.ui.theme.LocalAnimationsEnabled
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
    val c = LocalGlassColors.current
    val safeStep = step.coerceAtLeast(1)
    val steps = (((range.last - range.first) / safeStep) - 1).coerceAtLeast(0)
    // Material Slider draws a tick for every step — only show ticks for compact ranges.
    val sliderSteps = if (steps in 1..40) steps else 0
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }

    fun commit(newValue: Int) {
        val snapped = newValue.coerceIn(range.first, range.last)
        local = snapped.toFloat()
        if (snapped != value) onChange(snapped)
    }

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.textPrimary,
                )
                if (!desc.isNullOrBlank()) {
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "−",
                onClick = { commit(value - safeStep) },
                size = 30.dp,
                iconSize = 15.dp,
            )
            Text(
                text = "${value.coerceIn(range.first, range.last)}$suffix",
                style = MaterialTheme.typography.labelLarge,
                color = c.accent,
                modifier = Modifier.padding(horizontal = 8.dp),
                maxLines = 1,
            )
            GlassIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = "+",
                onClick = { commit(value + safeStep) },
                size = 30.dp,
                iconSize = 15.dp,
            )
        }
        Slider(
            value = local.coerceIn(range.first.toFloat(), range.last.toFloat()),
            onValueChange = { local = it },
            onValueChangeFinished = {
                val snapped = (local / safeStep).roundToInt() * safeStep
                commit(snapped)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = sliderSteps,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = c.accent,
                activeTrackColor = c.accent,
                inactiveTrackColor = c.cardBorderStrong,
            ),
        )
    }
}

/**
 * Staggered entrance animation for cards/sections. Plays every time a tab or section is opened
 * (respects the "Animations" setting).
 */
@Composable
fun Reveal(
    modifier: Modifier = Modifier,
    index: Int = 0,
    content: @Composable () -> Unit,
) {
    val animations = LocalAnimationsEnabled.current
    if (!animations) {
        Column(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val delay = (index.coerceIn(0, 12)) * 55
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = fadeIn(tween(240, delayMillis = delay)) +
            expandVertically(tween(320, delayMillis = delay), expandFrom = Alignment.Top),
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

/** Springy animated integer for counters and stats. */
@Composable
fun AnimatedNumber(
    value: Int,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleLarge,
    color: Color? = null,
) {
    val c = LocalGlassColors.current
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            (slideInVertically(tween(220)) { it / 2 } + fadeIn(tween(180))) togetherWith
                (slideOutVertically(tween(180)) { -it / 2 } + fadeOut(tween(140)))
        },
        label = "animatedNumber",
        modifier = modifier,
    ) { v ->
        Text(
            text = v.toString(),
            style = style,
            color = color ?: c.textPrimary,
            maxLines = 1,
        )
    }
}

@Composable
fun ChatRefRow(
    title: String,
    subtitle: String? = null,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    chatId: Long? = null,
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
        if (chatId != null && chatId != 0L) {
            ChatAvatar(chatId = chatId, fallbackText = title, size = 32.dp)
            Spacer(Modifier.width(9.dp))
        }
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
                chatId = ref.id,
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
            overflow = TextOverflow.Ellipsis,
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
        val numeric = value.toIntOrNull()
        if (numeric != null) {
            AnimatedNumber(
                value = numeric,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = c.textPrimary,
            )
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = c.textPrimary,
                maxLines = 1,
            )
        }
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
