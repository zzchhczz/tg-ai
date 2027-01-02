package com.tgai.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgai.app.data.guidePages
import com.tgai.app.data.t
import com.tgai.app.ui.theme.LocalGlassColors
import kotlinx.coroutines.launch

private fun guideIcon(key: String): ImageVector = when (key) {
    "sparkles" -> Icons.Rounded.AutoAwesome
    "shield" -> Icons.Rounded.Shield
    "telegram" -> Icons.Rounded.Send
    "bolt" -> Icons.Rounded.Bolt
    "chats" -> Icons.Rounded.Forum
    "tune" -> Icons.Rounded.Tune
    "timer" -> Icons.Rounded.Timer
    "palette" -> Icons.Rounded.Palette
    else -> Icons.Rounded.AutoAwesome
}

@Composable
fun GuideScreen(
    onboarding: Boolean,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val c = LocalGlassColors.current
    val pages = guidePages(com.tgai.app.data.LocalLang.current)
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val last = pagerState.currentPage == pages.lastIndex

    GlassBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!onboarding) {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = t("back"),
                        onClick = onBack,
                        size = 40.dp,
                        iconSize = 19.dp,
                    )
                } else {
                    Box(modifier = Modifier.size(40.dp))
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = t("guide_title"),
                        style = MaterialTheme.typography.titleLarge,
                        color = c.textPrimary,
                    )
                    Text(
                        text = t("guide_tag"),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                }
                TextButton(onClick = onDone) {
                    Text(
                        text = t(if (onboarding) "guide_skip" else "close"),
                        style = MaterialTheme.typography.labelMedium,
                        color = c.accent,
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { pageIndex ->
                val page = pages[pageIndex]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBubble(
                            icon = guideIcon(page.iconKey),
                            tint = c.accent,
                            background = c.accent.copy(alpha = 0.14f),
                            size = 46.dp,
                            iconSize = 23.dp,
                            shape = RoundedCornerShape(15.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = page.tag,
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.4.sp),
                            color = c.accentSecondary,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = t("guide_page", pageIndex + 1, pages.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textTertiary,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = page.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = c.textPrimary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Reveal(index = 0) {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(26.dp),
                            padding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        ) {
                            page.lines.forEach { line ->
                                GuideLine(line)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }

            // Animated step dots
            GuideDots(
                count = pages.size,
                current = pagerState.currentPage,
                onSelect = { target ->
                    scope.launch { pagerState.animateScrollToPage(target) }
                },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (pagerState.currentPage > 0) {
                    SecondaryButton(
                        text = t("guide_back"),
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        },
                        modifier = Modifier.weight(0.42f),
                    )
                }
                PrimaryButton(
                    text = if (last) t(if (onboarding) "guide_start" else "done") else t("guide_next"),
                    onClick = {
                        if (last) {
                            onDone()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GuideDots(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
) {
    val c = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val pill = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val active = i == current
            val width by animateDpAsState(
                targetValue = if (active) 26.dp else 8.dp,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                label = "dotWidth$i",
            )
            val height by animateDpAsState(
                targetValue = if (active) 10.dp else 8.dp,
                animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                label = "dotHeight$i",
            )
            val color by animateColorAsState(
                targetValue = if (active) c.accent else c.cardBorderStrong,
                animationSpec = tween(260),
                label = "dotColor$i",
            )
            val pop by animateFloatAsState(
                targetValue = if (active) 1f else 0.86f,
                animationSpec = spring(dampingRatio = 0.4f, stiffness = 620f),
                label = "dotPop$i",
            )
            val transition = rememberInfiniteTransition(label = "dotPulse$i")
            val pulse by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1700, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "dotPulseValue$i",
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .width(width)
                    .height(height)
                    .clickable {
                        if (!active) {
                            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onSelect(i)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    // Expanding fading ring — keeps pulsing on the current step.
                    Box(
                        modifier = Modifier
                            .width(width)
                            .height(height)
                            .graphicsLayer {
                                scaleX = 1f + pulse * 0.95f
                                scaleY = 1f + pulse * 0.55f
                                alpha = (1f - pulse) * 0.55f
                            }
                            .clip(pill)
                            .background(c.accent),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(width)
                        .height(height)
                        .graphicsLayer {
                            scaleX = pop
                            scaleY = pop
                        }
                        .clip(pill)
                        .background(color)
                        .then(
                            if (active) {
                                Modifier.border(0.8.dp, c.specular.copy(alpha = 0.55f), pill)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

@Composable
private fun GuideLine(line: String) {
    val c = LocalGlassColors.current
    when {
        line.startsWith("## ") -> {
            Spacer(Modifier.height(10.dp))
            Text(
                text = line.removePrefix("## "),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = c.accentSecondary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        line.startsWith("• ") -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 7.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(c.accent),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = line.removePrefix("• "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textPrimary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        else -> {
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textPrimary,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@Suppress("unused")
@Composable
private fun guideHeaderAccent() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Color.Transparent, LocalGlassColors.current.accent, Color.Transparent))),
    )
}
