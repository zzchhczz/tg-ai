package com.tgai.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tgai.app.data.FontChoice
import com.tgai.app.data.PaletteId
import com.tgai.app.data.StyleMode
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors
import com.tgai.app.ui.theme.LocalStyleMode
import com.tgai.app.ui.theme.parseAccentColor
import com.tgai.app.ui.theme.palettePreview
import kotlin.math.roundToInt

@Composable
fun StyleScreen(vm: AppViewModel) {
    val c = LocalGlassColors.current
    val styleNow = LocalStyleMode.current
    val context = LocalContext.current
    val settings = vm.settings
    val customAccent = remember(settings.customAccentHex) { parseAccentColor(settings.customAccentHex) }
    var showCustomDialog by remember { mutableStateOf(false) }
    val bgImportedText = t("style_bg_imported")
    val fontImportedText = t("style_font_imported")
    val imageFailText = t("style_image_fail")

    val backgroundPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val ok = runCatching { vm.importBackground(uri) }.getOrDefault(false)
            Toast.makeText(
                context,
                if (ok) bgImportedText else imageFailText,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val ok = runCatching { vm.importFont(uri) }.getOrDefault(false)
            Toast.makeText(
                context,
                if (ok) fontImportedText else imageFailText,
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        MainHeader(title = t("style_title"), subtitle = t("style_preview_note"))
        Spacer(Modifier.height(10.dp))

        Reveal(index = 0) {
        // ----------------------------------------------------------- preview
        SectionLabel(text = t("style_preview_title"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(28.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                            .background(c.surfaceHigh)
                            .border(0.8.dp, c.cardBorder, RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(t("style_preview_incoming"), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
                            .background(
                                Brush.linearGradient(listOf(c.accent, c.accentSecondary)),
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        Text(
                            t("style_preview_outgoing"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onAccent,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(t("style_preview_note"), style = MaterialTheme.typography.bodySmall, color = c.textTertiary)
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 1) {
        // ------------------------------------------------------------- theme
        SectionLabel(text = t("style_section_theme"))
        SegmentedControl(
            options = listOf(
                StyleMode.MINIMAL to t("style_minimal"),
                StyleMode.LIQUID_GLASS to t("style_glass"),
                StyleMode.FROSTED_GLASS to t("style_frosted"),
            ),
            selected = settings.style,
            onSelect = { vm.setStyle(it) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        AnimatedContent(
            targetState = settings.style,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(140)) },
            label = "styleDesc",
        ) { style ->
            Text(
                text = t(
                    when (style) {
                        StyleMode.MINIMAL -> "style_minimal_desc"
                        StyleMode.LIQUID_GLASS -> "style_glass_desc"
                        StyleMode.FROSTED_GLASS -> "style_frosted_desc"
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        AnimatedVisibility(
            visible = settings.style != StyleMode.MINIMAL,
            enter = fadeIn(tween(220)) + expandVertically(tween(240)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(180)),
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                padding = PaddingValues(14.dp),
                shape = RoundedCornerShape(26.dp),
            ) {
                SettingSlider(
                    title = t("style_glass_depth"),
                    desc = t("style_glass_depth_desc"),
                    value = settings.glassDepth,
                    valueRange = 0f..1f,
                    steps = 19,
                    valueText = { "${(it * 100).roundToInt()}%" },
                    onChange = { vm.updateSettings(settings.copy(glassDepth = it)) },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 2) {
        // ----------------------------------------------------------- palette
        SectionLabel(text = t("style_palette"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(10.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaletteId.entries.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { palette ->
                            StylePaletteCell(
                                palette = palette,
                                selected = settings.palette == palette,
                                style = settings.style,
                                customAccent = customAccent,
                                onClick = {
                                    vm.setPalette(palette)
                                    if (palette == PaletteId.CUSTOM) showCustomDialog = true
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 3) {
        // -------------------------------------------------------- background
        SectionLabel(text = t("style_background"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(14.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            BackgroundImagePreview(
                path = settings.backgroundImagePath,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(138.dp),
                shape = RoundedCornerShape(20.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(t("style_background_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SecondaryButton(
                    text = t(if (settings.backgroundImagePath == null) "style_background_choose" else "change"),
                    onClick = { runCatching { backgroundPicker.launch("image/*") } },
                    modifier = Modifier.weight(1.3f),
                    compact = true,
                )
                if (settings.backgroundImagePath != null) {
                    SecondaryButton(
                        text = t("style_background_remove"),
                        onClick = { vm.clearBackground() },
                        modifier = Modifier.weight(1f),
                        compact = true,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            SettingSlider(
                title = t("style_dim"),
                desc = t("style_dim_desc"),
                value = settings.backgroundDim,
                valueRange = 0.15f..0.85f,
                steps = 13,
                valueText = { "${(it * 100).roundToInt()}%" },
                onChange = { vm.updateSettings(settings.copy(backgroundDim = it)) },
            )
            SettingSlider(
                title = t("style_blur"),
                desc = t("style_blur_desc"),
                value = settings.backgroundBlur,
                valueRange = 0f..40f,
                steps = 39,
                valueText = { "${it.roundToInt()}" },
                onChange = { vm.updateSettings(settings.copy(backgroundBlur = it)) },
            )
        }
        Spacer(Modifier.height(16.dp))
        }

        Reveal(index = 4) {
        // -------------------------------------------------------------- font
        SectionLabel(text = t("style_font"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.accent.copy(alpha = 0.15f))
                        .border(1.dp, c.accent.copy(alpha = 0.3f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Aa", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = c.accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(t("style_font"), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Text(t("style_font_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SelectableChip(
                    text = t("style_font_system"),
                    selected = settings.fontChoice == FontChoice.SYSTEM,
                    onClick = { vm.updateSettings(settings.copy(fontChoice = FontChoice.SYSTEM)) },
                )
                SelectableChip(
                    text = t("style_font_serif"),
                    selected = settings.fontChoice == FontChoice.SERIF,
                    onClick = { vm.updateSettings(settings.copy(fontChoice = FontChoice.SERIF)) },
                )
                SelectableChip(
                    text = t("style_font_mono"),
                    selected = settings.fontChoice == FontChoice.MONO,
                    onClick = { vm.updateSettings(settings.copy(fontChoice = FontChoice.MONO)) },
                )
                if (!settings.customFontPath.isNullOrBlank()) {
                    SelectableChip(
                        text = t("style_font_custom"),
                        selected = settings.fontChoice == FontChoice.CUSTOM,
                        onClick = { vm.updateSettings(settings.copy(fontChoice = FontChoice.CUSTOM)) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SecondaryButton(
                text = t("style_font_import"),
                onClick = {
                    runCatching {
                        fontPicker.launch(
                            arrayOf(
                                "font/ttf",
                                "font/otf",
                                "application/x-font-ttf",
                                "application/x-font-otf",
                                "application/octet-stream",
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                compact = true,
            )
            if (!settings.customFontPath.isNullOrBlank() && settings.fontChoice == FontChoice.CUSTOM) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = t("style_font_imported"),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.success,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.resetFont() }) {
                        Text(t("style_font_reset"), style = MaterialTheme.typography.labelMedium, color = c.accent)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(16.dp),
            shape = RoundedCornerShape(26.dp),
        ) {
            SettingSlider(
                title = t("style_font_scale"),
                desc = t("style_font_scale_desc"),
                value = settings.fontScale,
                valueRange = 0.85f..1.2f,
                steps = 6,
                valueText = { "${(it * 100).roundToInt()}%" },
                onChange = { vm.updateSettings(settings.copy(fontScale = it)) },
            )
            SettingSwitchRow(
                title = t("style_animations"),
                desc = t("style_animations_desc"),
                checked = settings.animations,
                onCheckedChange = { vm.updateSettings(settings.copy(animations = it)) },
            )
        }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showCustomDialog) {
        var hex by remember { mutableStateOf(settings.customAccentHex) }
        val parsed = parseAccentColor(hex)
        val previewColor by animateColorAsState(parsed ?: c.accent, tween(200), label = "customAccentPreview")
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            containerColor = c.dialog,
            titleContentColor = c.textPrimary,
            textContentColor = c.textSecondary,
            title = { Text(t("style_custom_title"), fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(t("style_custom_desc"), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(previewColor)
                                .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        GlassTextField(
                            value = hex,
                            onValueChange = { hex = it.take(9) },
                            modifier = Modifier.weight(1f),
                            placeholder = t("style_custom_placeholder"),
                        )
                    }
                    if (parsed == null) {
                        Spacer(Modifier.height(6.dp))
                        InfoNote(text = t("style_custom_invalid"), tint = c.danger)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = parsed != null,
                    onClick = {
                        hex.trim().uppercase().let { value ->
                            vm.updateSettings(
                                settings.copy(
                                    palette = PaletteId.CUSTOM,
                                    customAccentHex = if (value.startsWith("#")) value else "#$value",
                                ),
                            )
                        }
                        showCustomDialog = false
                    },
                ) { Text(t("save"), color = if (parsed != null) c.accent else c.textTertiary) }
            },
            dismissButton = {
                TextButton(onClick = { showCustomDialog = false }) { Text(t("cancel"), color = c.textSecondary) }
            },
        )
    }
}

@Composable
private fun StylePaletteCell(
    palette: PaletteId,
    selected: Boolean,
    style: StyleMode,
    customAccent: Color?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    val (first, second) = palettePreview(palette, style, customAccent)
    val shape = RoundedCornerShape(17.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (selected) c.accent.copy(alpha = 0.14f) else c.surface)
            .border(1.dp, if (selected) c.accent else c.cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(first, second)))
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = t("palette_${palette.key}"),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) c.textPrimary else c.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = c.accent,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
