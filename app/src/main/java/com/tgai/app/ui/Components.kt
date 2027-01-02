package com.tgai.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tgai.app.ui.theme.LocalAnimationsEnabled
import com.tgai.app.ui.theme.LocalAppBackgroundPath
import com.tgai.app.ui.theme.LocalBackgroundBlur
import com.tgai.app.ui.theme.LocalBackgroundDim
import com.tgai.app.ui.theme.LocalGlassColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Springy press scale used by every tappable glass surface. */
@Composable
internal fun rememberPressScale(
    interaction: MutableInteractionSource,
    enabled: Boolean = true,
): Float {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 720f),
        label = "pressScale",
    )
    return scale
}

@Composable
fun GlassBackground(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    GlassBackgroundInternal(
        modifier = modifier,
        animated = animated && LocalAnimationsEnabled.current,
        imagePath = LocalAppBackgroundPath.current,
        dim = LocalBackgroundDim.current,
        content = content,
    )
}

/**
 * Full-screen background. When [useAppBackground] is false only [imagePath] is used
 * (or the built-in gradient if it is null), so the alarm screen never borrows the app image.
 *
 * Performance: the animated glow layers are pre-recorded canvases that are only translated by
 * [graphicsLayer] (GPU), so the drift costs no recomposition and no per-frame draw recording.
 */
@Composable
fun GlassBackgroundInternal(
    modifier: Modifier = Modifier,
    animated: Boolean = true,
    imagePath: String? = null,
    useAppBackground: Boolean = true,
    dim: Float = 0.52f,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = LocalGlassColors.current
    val appBackground = LocalAppBackgroundPath.current
    val effectivePath = if (useAppBackground) appBackground else imagePath
    var bitmap by remember(effectivePath) { mutableStateOf<Bitmap?>(null) }

    // Whole-theme colour transitions: changing palette or style cross-fades the background.
    val animBgTop by animateColorAsState(c.bgTop, tween(520), label = "bgTop")
    val animBgBottom by animateColorAsState(c.bgBottom, tween(520), label = "bgBottom")
    val animGlowA by animateColorAsState(c.glowA, tween(520), label = "glowA")
    val animGlowB by animateColorAsState(c.glowB, tween(520), label = "glowB")
    val animGlowC by animateColorAsState(c.glowC, tween(520), label = "glowC")
    val animScrim by animateColorAsState(c.scrim, tween(520), label = "scrim")

    LaunchedEffect(effectivePath) {
        bitmap = if (effectivePath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeFile(effectivePath) }.getOrNull()
            }
        }
    }
    val imageAlpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(600),
        label = "bgImageAlpha",
    )

    val transition = rememberInfiniteTransition(label = "bg")
    val driftState: State<Float> = transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "drift",
    )
    val drift: () -> Float = if (animated) ({ driftState.value }) else ({ 0f })

    val blurSetting = LocalBackgroundBlur.current
    // Frosted glass always blurs the user's background like frozen glass, even if the slider is at 0.
    val effectiveBlur = if (c.isFrosted) maxOf(blurSetting, 20f) else blurSetting

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(animBgTop, animBgBottom))),
    ) {
        bitmap?.let { picture ->
            Image(
                bitmap = picture.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = imageAlpha }
                    .then(
                        if (effectiveBlur > 0.5f) {
                            Modifier.blur(effectiveBlur.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                        } else {
                            Modifier
                        },
                    ),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                animScrim.copy(alpha = (dim * 0.70f).coerceIn(0f, 0.9f)),
                                animScrim.copy(alpha = dim.coerceIn(0f, 0.9f)),
                                animScrim.copy(alpha = (dim + 0.16f).coerceIn(0f, 0.92f)),
                            ),
                        ),
                    ),
            )
        }

        // Layer A — two soft colour orbs drifting right/down.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val d = drift()
                    translationX = d * 26.dp.toPx()
                    translationY = d * 18.dp.toPx()
                },
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val strength = (if (c.isGlass) 1f else 0.24f) * (if (bitmap != null) 0.5f else 1f)
                val orbAlpha = if (c.isFrosted) 0.32f else 0.44f

                val r1 = w * 0.86f
                val c1 = Offset(w * 0.92f, h * 0.06f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animGlowA.copy(alpha = orbAlpha * strength),
                            animGlowA.copy(alpha = 0.12f * strength),
                            Color.Transparent,
                        ),
                        center = c1,
                        radius = r1,
                    ),
                    radius = r1,
                    center = c1,
                )

                val r2 = w * 0.74f
                val c2 = Offset(w * 0.04f, h * 0.42f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animGlowB.copy(alpha = 0.30f * strength),
                            animGlowB.copy(alpha = 0.07f * strength),
                            Color.Transparent,
                        ),
                        center = c2,
                        radius = r2,
                    ),
                    radius = r2,
                    center = c2,
                )
            }
        }

        // Layer B — third orb, light sheet and fine specks drifting the other way.
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val d = drift()
                    translationX = -d * 18.dp.toPx()
                    translationY = d * 10.dp.toPx()
                },
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val strength = (if (c.isGlass) 1f else 0.22f) * (if (bitmap != null) 0.5f else 1f)

                val r3 = w * 0.9f
                val c3 = Offset(w * 0.86f, h * 0.96f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            animGlowC.copy(alpha = 0.28f * strength),
                            animGlowC.copy(alpha = 0.05f * strength),
                            Color.Transparent,
                        ),
                        center = c3,
                        radius = r3,
                    ),
                    radius = r3,
                    center = c3,
                )

                if (c.isGlass) {
                    // Faint diagonal light sheet, like light across glass.
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                c.specular.copy(alpha = if (c.isFrosted) 0.26f else 0.055f),
                                Color.Transparent,
                                c.specular.copy(alpha = if (c.isFrosted) 0.12f else 0.022f),
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w, h * 0.55f),
                        ),
                    )
                    if (!c.isFrosted) {
                        for (i in 0 until 30) {
                            val x = ((i * 73 + 17) % 101) / 101f * w
                            val y = ((i * 37 + 11) % 97) / 97f * h
                            val a = 0.035f + 0.075f * (((i * 13) % 7) / 7f)
                            drawCircle(
                                Color.White.copy(alpha = a),
                                radius = 1.1f * density,
                                center = Offset(x, y),
                            )
                        }
                    }
                }
            }
        }

        // Layer C — smooth frosted glass haze: milky mist and soft light sweeps (like blurred glass).
        if (c.isFrosted) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val d = drift()
                        translationX = -d * 8.dp.toPx()
                        translationY = d * 6.dp.toPx()
                    },
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val w = size.width
                    val h = size.height
                    // Soft milky sheet across the whole background.
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.10f),
                                Color.White.copy(alpha = 0.03f),
                                Color.White.copy(alpha = 0.07f),
                            ),
                            startY = 0f,
                            endY = h,
                        ),
                    )
                    // Two diffused light blobs, like out-of-focus highlights behind frosted glass.
                    val r1 = w * 0.9f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.White.copy(alpha = 0.04f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.22f, h * 0.18f),
                            radius = r1,
                        ),
                        radius = r1,
                        center = Offset(w * 0.22f, h * 0.18f),
                    )
                    val r2 = w * 0.8f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                animGlowB.copy(alpha = 0.20f),
                                animGlowB.copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                            center = Offset(w * 0.85f, h * 0.72f),
                            radius = r2,
                        ),
                        radius = r2,
                        center = Offset(w * 0.85f, h * 0.72f),
                    )
                    // Smooth diagonal sheen across the glass.
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.10f),
                                Color.Transparent,
                                Color.White.copy(alpha = 0.05f),
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w, h * 1.1f),
                        ),
                    )
                }
            }
        }
        content()
    }
}

/**
 * Thin glass card: hairline 0.8dp rim, soft top gloss, generous corner radius.
 * [highlight] adds an accent rim (used for the snooze-locked alarm).
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    highlight: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalGlassColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interaction, onClick != null)
    val cardTopColor by animateColorAsState(c.cardTop, tween(420), label = "cardTop")
    val cardBottomColor by animateColorAsState(c.cardBottom, tween(420), label = "cardBottom")
    val borderStrong by animateColorAsState(c.cardBorderStrong, tween(420), label = "cardBorderStrong")
    val borderMid by animateColorAsState(c.cardBorder, tween(420), label = "cardBorder")
    val borderSoft by animateColorAsState(c.cardBorderSoft, tween(420), label = "cardBorderSoft")
    var base = modifier
        .graphicsLayer {
            scaleX = pressScale
            scaleY = pressScale
        }
        .clip(shape)
    if (onClick != null) {
        base = base.clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
    }
    base = base
        .drawWithCache {
            val fill = Brush.verticalGradient(listOf(cardTopColor, cardBottomColor))
            val gloss = Brush.verticalGradient(
                colors = listOf(
                    c.specular.copy(alpha = if (c.isFrosted) 0.55f else if (c.isGlass) 0.16f else 0.035f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.46f,
            )
            val specularLine = Brush.horizontalGradient(
                colors = listOf(
                    Color.Transparent,
                    c.specular.copy(alpha = if (c.isFrosted) 0.95f else if (c.isGlass) 0.62f else 0f),
                    Color.Transparent,
                ),
            )
            val lineY = 0.7.dp.toPx()
            val lineStroke = 0.9.dp.toPx()
            val showSpecular = c.isGlass
            onDrawBehind {
                drawRect(fill)
                drawRect(gloss)
                if (showSpecular) {
                    drawLine(
                        brush = specularLine,
                        start = Offset(size.width * 0.07f, lineY),
                        end = Offset(size.width * 0.93f, lineY),
                        strokeWidth = lineStroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        .border(
            width = if (c.isGlass) 0.8.dp else 1.dp,
            brush = if (highlight != null) {
                Brush.linearGradient(
                    listOf(highlight.copy(alpha = 0.95f), highlight.copy(alpha = 0.30f)),
                )
            } else {
                Brush.linearGradient(listOf(borderStrong, borderMid, borderSoft))
            },
            shape = shape,
        )
    Column(modifier = base.padding(padding), content = content)
}

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    tint: Color? = null,
    background: Color? = null,
) {
    val c = LocalGlassColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interaction)
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .size(size)
            .clip(CircleShape)
            .background(background ?: c.surface)
            .border(0.75.dp, c.cardBorder, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: c.textPrimary,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val c = LocalGlassColors.current
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interaction, enabled)
    val haptics = LocalHapticFeedback.current
    val accentAnim by animateColorAsState(c.accent, tween(400), label = "primaryAccent")
    val accent2Anim by animateColorAsState(c.accentSecondary, tween(400), label = "primaryAccent2")
    val enabledAlpha by animateFloatAsState(if (enabled) 1f else 0.38f, tween(220), label = "primaryEnabled")
    Box(
        modifier = modifier
            .height(if (compact) 42.dp else 52.dp)
            .alpha(enabledAlpha)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .drawWithCache {
                val fill = if (c.isGlass) {
                    Brush.horizontalGradient(listOf(accentAnim, accent2Anim))
                } else {
                    Brush.horizontalGradient(listOf(accentAnim, accentAnim))
                }
                val gloss = Brush.verticalGradient(
                    colors = listOf(c.specular.copy(alpha = if (c.isGlass) 0.30f else 0.12f), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.6f,
                )
                onDrawBehind {
                    drawRect(fill)
                    drawRect(gloss)
                }
            }
            .border(
                width = 0.8.dp,
                color = if (c.isGlass) c.specular.copy(alpha = 0.40f) else Color.Transparent,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = c.onAccent, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = c.onAccent,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    val c = LocalGlassColors.current
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interaction, enabled)
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .height(if (compact) 42.dp else 50.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.cardTop, c.cardBottom)))
            .border(0.8.dp, c.cardBorderStrong, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = c.textPrimary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Thin glass switch (46×28dp) with a springy thumb.
 * When [locked] is true the switch refuses to toggle, shows a lock glyph and calls
 * [onLockedClick] with a small shake so the user learns why nothing happened.
 */
@Composable
fun GlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    locked: Boolean = false,
    onLockedClick: (() -> Unit)? = null,
) {
    val c = LocalGlassColors.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val active = enabled && !locked
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
        label = "switchProgress",
    )
    val press by animateFloatAsState(
        targetValue = if (pressed && active) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 620f),
        label = "switchPress",
    )
    val lockAlpha by animateFloatAsState(
        targetValue = if (locked) 1f else 0f,
        animationSpec = tween(220),
        label = "switchLock",
    )
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val checkAlpha by animateFloatAsState(
        targetValue = if (checked && !locked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.5f, stiffness = 420f),
        label = "switchCheck",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(checked) {
        pop.snapTo(1.16f)
        pop.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 520f))
    }

    val trackOff = if (c.isLight) c.textPrimary.copy(alpha = 0.16f) else c.surfaceHigh
    val trackOn = if (locked) c.textTertiary.copy(alpha = 0.62f) else c.accent
    val trackColor by animateColorAsState(
        targetValue = if (checked) trackOn else trackOff,
        animationSpec = tween(240),
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            c.isGlass -> c.specular.copy(alpha = if (locked) 0.82f else 1f)
            checked -> c.onAccent
            else -> Color(0xFFD4D4D8)
        },
        animationSpec = tween(200),
        label = "switchThumb",
    )

    val trackWidth = 46.dp
    val trackHeight = 28.dp
    val inset = 3.dp
    val thumbSize = 22.dp

    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .alpha(if (enabled) 1f else 0.4f)
            .graphicsLayer {
                val popScale = pop.value * (1f + 0.06f * press)
                scaleX = popScale
                scaleY = popScale
            }
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(
                width = 0.8.dp,
                color = if (c.isLight) c.specular.copy(alpha = 0.95f) else c.cardBorder,
                shape = RoundedCornerShape(50),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                if (locked) {
                    onLockedClick?.invoke()
                    scope.launch {
                        shake.snapTo(0f)
                        shake.animateTo(1f, tween(60))
                        shake.animateTo(-1f, tween(70))
                        shake.animateTo(0f, tween(90))
                    }
                } else {
                    onCheckedChange(!checked)
                }
            }
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = inset)
                .offset {
                    val travel = (trackWidth - thumbSize - inset * 2).toPx()
                    IntOffset((travel * progress + shake.value * 2.dp.toPx()).roundToInt(), 0)
                }
                .size(thumbSize)
                .graphicsLayer {
                    scaleX = 1f - 0.06f * press
                    scaleY = 1f - 0.06f * press
                }
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(listOf(thumbColor, thumbColor.copy(alpha = 0.86f))),
                )
                .border(0.6.dp, c.specular.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = if (c.isGlass) Color(0xFF101014) else c.onAccent,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer {
                        alpha = checkAlpha
                        scaleX = 0.6f + 0.4f * checkAlpha
                        scaleY = 0.6f + 0.4f * checkAlpha
                    },
            )
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = c.textPrimary.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer { alpha = lockAlpha },
            )
        }
    }
}

/**
 * iOS-style segmented toggle with a springy glass thumb that slides between options.
 * Used for style/language pickers and for every multi-option mission setting.
 */
@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    val haptics = LocalHapticFeedback.current
    val selectedIndex = options.indexOfFirst { it.first == selected }
        .coerceAtLeast(0)
        .coerceAtMost((options.size - 1).coerceAtLeast(0))
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
        label = "segmentedIndex",
    )
    val shape = RoundedCornerShape(50)
    val thumbShape = RoundedCornerShape(50)
    val thumbBrush = when {
        c.isFrosted -> Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.20f)))
        c.isGlass -> Brush.horizontalGradient(listOf(c.accent, c.accentSecondary))
        else -> Brush.horizontalGradient(listOf(c.accent, c.accentSecondary))
    }
    val thumbText = if (c.isFrosted) Color.White else if (c.isGlass) c.onAccent else c.onAccent
    val trackColor = if (c.isGlass) c.surface else Color(0xFF16161B)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(shape)
            .background(trackColor)
            .border(0.8.dp, c.cardBorder, shape)
            .padding(3.dp),
    ) {
        if (options.isNotEmpty()) {
            val itemWidth = maxWidth / options.size
            val itemWidthPx = with(LocalDensity.current) { itemWidth.toPx() }

            // Sliding thumb
            Box(
                modifier = Modifier
                    .offset { IntOffset((animatedIndex * itemWidthPx).roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(horizontal = 1.dp)
                    .clip(thumbShape)
                    .background(thumbBrush)
                    .border(
                        width = 0.7.dp,
                        color = when {
                            c.isFrosted -> Color.White.copy(alpha = 0.95f)
                            c.isGlass -> Color.White.copy(alpha = 0.35f)
                            else -> Color.Transparent
                        },
                        shape = thumbShape,
                    ),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                options.forEachIndexed { index, (value, label) ->
                    val isSelected = value == selected
                    val foreground by animateColorAsState(
                        targetValue = if (isSelected) thumbText else c.textSecondary,
                        animationSpec = tween(200),
                        label = "segmentedFg$index",
                    )
                    val interaction = remember { MutableInteractionSource() }
                    val pressScale = rememberPressScale(interaction)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = pressScale
                                scaleY = pressScale
                            }
                            .clip(thumbShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) {
                                if (value != selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                                    onSelect(value)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = foreground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val c = LocalGlassColors.current
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp, fontSize = 11.sp),
        color = c.textTertiary,
        modifier = modifier.padding(top = 8.dp, bottom = 6.dp, start = 4.dp),
    )
}

@Composable
fun MainHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = c.textPrimary,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textSecondary,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = trailing,
        )
    }
}

@Composable
fun SubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = LocalGlassColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back",
            onClick = onBack,
            size = 40.dp,
            iconSize = 19.dp,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = c.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailing,
            )
        } else {
            Spacer(Modifier.width(40.dp))
        }
    }
}

@Composable
fun IconBubble(
    icon: ImageVector,
    tint: Color,
    background: Color,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    shape: Shape = RoundedCornerShape(14.dp),
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(background)
            .border(0.75.dp, tint.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun Waveform(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    color: Color? = null,
    lines: Int = 5,
) {
    val c = LocalGlassColors.current
    val baseColor = color ?: c.accent
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(if (active) 2800 else 6000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        for (line in 0 until lines) {
            val amp = h * (0.09f + 0.065f * line) * (if (active) 1f else 0.35f)
            val path = Path()
            var x = 0f
            while (x <= w) {
                val u = x / w
                val envelope = sin(PI * u).coerceAtLeast(0.0).pow(1.5).toFloat()
                val shift = if (line % 2 == 0) 1f else -1f
                val y = mid + sin(u * (2f * PI).toFloat() * (1.9f + line * 0.38f) + phase * shift + line * 0.7f) * amp * envelope
                if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                x += 4.dp.toPx()
            }
            val alpha = 0.20f + 0.12f * (line + 1)
            drawPath(
                path = path,
                color = baseColor.copy(alpha = alpha.coerceAtMost(0.6f)),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        drawLine(
            color = c.cardBorder,
            start = Offset(0f, mid),
            end = Offset(w, mid),
            strokeWidth = 0.8.dp.toPx(),
        )
    }
}

@Composable
fun TextFieldSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    content: @Composable () -> Unit,
) {
    val c = LocalGlassColors.current
    Box(
        modifier = modifier
            .clip(shape)
            .background(c.fieldBg)
            .border(0.8.dp, c.fieldBorder, shape),
        contentAlignment = Alignment.CenterStart,
    ) {
        content()
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val c = LocalGlassColors.current
    GlassCard(modifier = modifier.fillMaxWidth(), padding = PaddingValues(24.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IconBubble(
                icon = icon,
                tint = c.accent,
                background = c.accent.copy(alpha = 0.12f),
                size = 54.dp,
                iconSize = 26.dp,
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = c.textPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun SelectableChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = LocalGlassColors.current
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    val pressScale = rememberPressScale(interaction, enabled)
    val haptics = LocalHapticFeedback.current
    val background by animateColorAsState(
        targetValue = if (selected) c.accent.copy(alpha = 0.18f) else c.surface,
        animationSpec = tween(200),
        label = "chipBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) c.accent.copy(alpha = 0.85f) else c.cardBorder,
        animationSpec = tween(200),
        label = "chipBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) c.accent else c.textSecondary,
        animationSpec = tween(200),
        label = "chipText",
    )
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .background(background)
            .border(0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
            )
            .padding(horizontal = 13.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Small rounded preview of a chosen background image, with a gradient placeholder. */
@Composable
fun BackgroundImagePreview(
    path: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    label: String? = null,
) {
    val c = LocalGlassColors.current
    val bitmap = remember(path) {
        path?.takeIf { it.isNotBlank() }?.let { file ->
            runCatching { BitmapFactory.decodeFile(file) }.getOrNull()
        }
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(c.bgTop, c.bgBottom)))
            .border(0.8.dp, c.cardBorderStrong, shape),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(c.scrim.copy(alpha = 0.18f)),
            )
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                c.glowA.copy(alpha = 0.40f),
                                c.glowC.copy(alpha = 0.22f),
                                c.bgBottom,
                            ),
                        ),
                    ),
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.76f, size.height * 0.3f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(c.accent.copy(alpha = 0.5f), Color.Transparent),
                        center = center,
                        radius = size.width * 0.45f,
                    ),
                    radius = size.width * 0.45f,
                    center = center,
                )
            }
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.5f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    visualTransformation: androidx.compose.ui.text.input.VisualTransformation =
        androidx.compose.ui.text.input.VisualTransformation.None,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions =
        androidx.compose.foundation.text.KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val c = LocalGlassColors.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines.coerceAtLeast(1),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textPrimary),
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = c.textTertiary) }
        } else {
            null
        },
        label = if (label != null) {
            { Text(label, style = MaterialTheme.typography.bodySmall) }
        } else {
            null
        },
        trailingIcon = trailingIcon,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.textPrimary,
            unfocusedTextColor = c.textPrimary,
            focusedContainerColor = c.fieldBg,
            unfocusedContainerColor = c.fieldBg,
            cursorColor = c.accent,
            focusedBorderColor = c.accent,
            unfocusedBorderColor = c.fieldBorder,
            focusedLabelColor = c.accent,
            unfocusedLabelColor = c.textSecondary,
            focusedPlaceholderColor = c.textTertiary,
            unfocusedPlaceholderColor = c.textTertiary,
        ),
    )
}

@Suppress("unused")
@Composable
private fun dpToPx(value: Dp): Float = with(LocalDensity.current) { value.toPx() }
