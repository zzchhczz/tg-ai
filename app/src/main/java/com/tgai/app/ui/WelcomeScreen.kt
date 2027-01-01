package com.tgai.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgai.app.data.AppSettings
import com.tgai.app.data.StyleMode
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors

@Composable
fun WelcomeScreen(
    settings: AppSettings,
    onLanguageChange: (String) -> Unit,
    onStyleSelected: (StyleMode) -> Unit,
    onContinue: () -> Unit,
) {
    val c = LocalGlassColors.current
    val intro = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        intro.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 180f))
    }

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(10.dp))
            GlassBadge(text = t("welcome_badge"))
            Spacer(Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val v = intro.value
                        alpha = v.coerceIn(0f, 1f)
                        translationY = (1f - v) * 28.dp.toPx()
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .graphicsLayer {
                            val v = intro.value
                            val s = 0.88f + 0.12f * v
                            scaleX = s
                            scaleY = s
                        }
                        .clip(RoundedCornerShape(30.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    c.accent.copy(alpha = 0.95f),
                                    c.accentSecondary.copy(alpha = 0.85f),
                                ),
                            ),
                        )
                        .border(0.9.dp, c.specular.copy(alpha = 0.55f), RoundedCornerShape(30.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Send,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(42.dp),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(11.dp)
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.26f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = t("app_name"),
                    style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 5.sp),
                    color = c.accentSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = t("welcome_title"),
                    style = MaterialTheme.typography.displaySmall,
                    color = c.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = t("welcome_subtitle"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            Spacer(Modifier.height(24.dp))

            SectionLabel(text = t("welcome_language"), modifier = Modifier.fillMaxWidth())
            SegmentedControl(
                options = listOf(
                    "ru" to t("language_russian"),
                    "en" to t("language_english"),
                ),
                selected = settings.language,
                onSelect = onLanguageChange,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))

            SectionLabel(text = t("welcome_style"), modifier = Modifier.fillMaxWidth())
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                WelcomeStyleTile(
                    title = t("style_minimal"),
                    selected = settings.style == StyleMode.MINIMAL,
                    onClick = { onStyleSelected(StyleMode.MINIMAL) },
                    modifier = Modifier.weight(1f),
                ) { MinimalStylePreview(Modifier.fillMaxSize()) }
                WelcomeStyleTile(
                    title = t("style_glass"),
                    selected = settings.style == StyleMode.LIQUID_GLASS,
                    onClick = { onStyleSelected(StyleMode.LIQUID_GLASS) },
                    modifier = Modifier.weight(1f),
                ) { LiquidGlassPreview(Modifier.fillMaxSize()) }
                WelcomeStyleTile(
                    title = t("style_frosted"),
                    selected = settings.style == StyleMode.FROSTED_GLASS,
                    onClick = { onStyleSelected(StyleMode.FROSTED_GLASS) },
                    modifier = Modifier.weight(1f),
                ) { FrostedGlassPreview(Modifier.fillMaxSize()) }
            }
            Spacer(Modifier.height(10.dp))
            AnimatedContent(
                targetState = settings.style,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(140)) },
                label = "styleDescription",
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                )
            }
            Spacer(Modifier.height(22.dp))

            WelcomeFeatureRow(
                icon = Icons.Rounded.AutoAwesome,
                tint = c.accent,
                title = t("welcome_feature_1_title"),
                description = t("welcome_feature_1_desc"),
            )
            Spacer(Modifier.height(12.dp))
            WelcomeFeatureRow(
                icon = Icons.Rounded.Bolt,
                tint = Color(0xFFFBBF24),
                title = t("welcome_feature_2_title"),
                description = t("welcome_feature_2_desc"),
            )
            Spacer(Modifier.height(12.dp))
            WelcomeFeatureRow(
                icon = Icons.Rounded.Shield,
                tint = Color(0xFF34D399),
                title = t("welcome_feature_3_title"),
                description = t("welcome_feature_3_desc"),
            )
            Spacer(Modifier.height(26.dp))
            PrimaryButton(
                text = t("welcome_continue"),
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GlassBadge(text: String) {
    val c = LocalGlassColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(c.surface)
            .border(0.8.dp, c.cardBorder, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = c.textSecondary,
        )
    }
}

@Composable
private fun WelcomeStyleTile(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    val c = LocalGlassColors.current
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPressScale(interaction)
    val tileScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.965f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "welcomeTileScale",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) c.accent else c.cardBorder,
        animationSpec = tween(220),
        label = "welcomeTileBorder",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = tileScale * press
                scaleY = tileScale * press
            }
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) c.accent.copy(alpha = 0.10f) else c.surface)
            .border(if (selected) 1.4.dp else 0.8.dp, borderColor, RoundedCornerShape(22.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            preview()
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) c.textPrimary else c.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = c.accent,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
    }
}

@Composable
private fun WelcomeFeatureRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    description: String,
) {
    val c = LocalGlassColors.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        IconBubble(
            icon = icon,
            tint = tint,
            background = tint.copy(alpha = 0.12f),
            size = 38.dp,
            iconSize = 19.dp,
            shape = RoundedCornerShape(12.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            Text(text = description, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
}

@Composable
fun MinimalStylePreview(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color(0xFF0A0A0F))
            .padding(9.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "TG",
                    color = Color(0xFFF5F5F7),
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(13.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFF3B5C)),
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f)),
            )
            Spacer(Modifier.height(5.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.10f)),
            )
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(4) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                if (i == 0) Color(0xFFFF3B5C).copy(alpha = 0.9f)
                                else Color.White.copy(alpha = 0.10f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
fun LiquidGlassPreview(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            Brush.linearGradient(listOf(Color(0xFF0A1028), Color(0xFF1B2454), Color(0xFF3A2A6A))),
        ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c1 = Offset(size.width * 0.82f, size.height * 0.18f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x995FD8FF), Color.Transparent), center = c1, radius = size.width * 0.55f),
                radius = size.width * 0.55f,
                center = c1,
            )
            val c2 = Offset(size.width * 0.15f, size.height * 0.9f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x88A78BFA), Color.Transparent), center = c2, radius = size.width * 0.5f),
                radius = size.width * 0.5f,
                center = c2,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(9.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .border(0.8.dp, Color.White.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
                .padding(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "TG",
                    color = Color.White,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF7DD3FC).copy(alpha = 0.75f)),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(9.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.22f + 0.08f * i)),
                    )
                }
            }
        }
    }
}

@Composable
fun FrostedGlassPreview(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(Brush.linearGradient(listOf(Color(0xFF13203A), Color(0xFF0A1120)))),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c1 = Offset(size.width * 0.82f, size.height * 0.12f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x99BFD9FF), Color.Transparent), center = c1, radius = size.width * 0.6f),
                radius = size.width * 0.6f,
                center = c1,
            )
            val c2 = Offset(size.width * 0.12f, size.height * 0.95f)
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0x887DD3FC), Color.Transparent), center = c2, radius = size.width * 0.5f),
                radius = size.width * 0.5f,
                center = c2,
            )
            // frost crystals
            for (i in 0 until 26) {
                val x = ((i * 37 + 11) % 100) / 100f * size.width
                val y = ((i * 53 + 7) % 100) / 100f * size.height
                drawCircle(Color.White.copy(alpha = 0.20f), radius = 1.1f, center = Offset(x, y))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(9.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Color.White.copy(alpha = 0.22f))
                .border(0.8.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(13.dp))
                .padding(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "TG",
                    color = Color(0xFFF8FAFF),
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    fontSize = 17.sp,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.72f)),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(9.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.24f + 0.10f * i)),
                    )
                }
            }
        }
    }
}
