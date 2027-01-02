package com.tgai.app.ui.theme

import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.tgai.app.data.AppSettings
import com.tgai.app.data.FontChoice
import com.tgai.app.data.LocalLang
import com.tgai.app.data.PaletteId
import com.tgai.app.data.StyleMode
import java.io.File

/**
 * Design tokens for all three looks:
 *  - MINIMAL       – deep dark surfaces, calm and sharp.
 *  - LIQUID_GLASS  – dark translucent glass with luminous colour orbs and hairline specular rims.
 *  - FROSTED_GLASS – light milky frosted panels over a soft pastel backdrop.
 */
data class GlassColors(
    val isGlass: Boolean,
    val isFrosted: Boolean,
    val isLight: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val cardBorderStrong: Color,
    val cardBorder: Color,
    val cardBorderSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val accentSecondary: Color,
    val glowA: Color,
    val glowB: Color,
    val glowC: Color,
    val onAccent: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val fieldBg: Color,
    val fieldBorder: Color,
    val divider: Color,
    val success: Color,
    val danger: Color,
    val navBackground: Color,
    val navSelected: Color,
    /** Opaque-ish container for bottom sheets. */
    val sheet: Color,
    /** Opaque-ish container for dialogs and popup menus. */
    val dialog: Color,
    /** Scrim colour laid over the user background image. */
    val scrim: Color,
    /** Highlight colour for hairlines and specular edges. */
    val specular: Color,
    /** Colour used for soft elevation shadows. */
    val shadow: Color,
)

val LocalGlassColors = staticCompositionLocalOf<GlassColors> { error("TgAiTheme missing") }
val LocalStyleMode = staticCompositionLocalOf<StyleMode> { StyleMode.MINIMAL }
val LocalAccentPalette = staticCompositionLocalOf<PaletteId> { PaletteId.CRIMSON }
val LocalAppBackgroundPath = staticCompositionLocalOf<String?> { null }
val LocalBackgroundDim = staticCompositionLocalOf<Float> { 0.52f }
val LocalBackgroundBlur = staticCompositionLocalOf<Float> { 0f }
val LocalAnimationsEnabled = staticCompositionLocalOf<Boolean> { true }

fun parseAccentColor(hex: String): Color? {
    val clean = hex.trim().removePrefix("#")
    val value = when (clean.length) {
        6 -> clean.toLongOrNull(16)?.or(0xFF000000L)
        8 -> clean.toLongOrNull(16)
        else -> null
    } ?: return null
    return Color(value)
}

private data class PaletteDef(
    val primary: Color,
    val secondary: Color,
    val glow: Color,
    val onAccent: Color,
    val lightPrimary: Color,
    val lightSecondary: Color,
    val lightGlow: Color,
)

private fun paletteDef(id: PaletteId, custom: Color?): PaletteDef = when (id) {
    PaletteId.GLASS_DARK -> PaletteDef(
        Color(0xFFA5B4FF), Color(0xFF7DD3FC), Color(0xFF5B6CFF), Color(0xFF0A0A1A),
        Color(0xFF4F5BD5), Color(0xFF3B82F6), Color(0xFF6366F1),
    )
    PaletteId.CRIMSON -> PaletteDef(
        Color(0xFFFF3B5C), Color(0xFFFF8A9A), Color(0xFFE11D48), Color(0xFFFFFFFF),
        Color(0xFFE11D48), Color(0xFFFB7185), Color(0xFFF43F5E),
    )
    PaletteId.BLUE -> PaletteDef(
        Color(0xFF3B9EFF), Color(0xFF7DD3FC), Color(0xFF2563EB), Color(0xFF06101F),
        Color(0xFF2563EB), Color(0xFF0EA5E9), Color(0xFF3B82F6),
    )
    PaletteId.VIOLET -> PaletteDef(
        Color(0xFFA78BFA), Color(0xFFE0C3FC), Color(0xFF7C3AED), Color(0xFF120A24),
        Color(0xFF7C3AED), Color(0xFFA855F7), Color(0xFF8B5CF6),
    )
    PaletteId.EMERALD -> PaletteDef(
        Color(0xFF34D399), Color(0xFFA7F3D0), Color(0xFF059669), Color(0xFF04150E),
        Color(0xFF059669), Color(0xFF10B981), Color(0xFF10B981),
    )
    PaletteId.ORANGE -> PaletteDef(
        Color(0xFFFB923C), Color(0xFFFDBA74), Color(0xFFEA580C), Color(0xFF1D0B02),
        Color(0xFFEA580C), Color(0xFFF97316), Color(0xFFFB923C),
    )
    PaletteId.SOLAR -> PaletteDef(
        Color(0xFFFACC15), Color(0xFFFDE68A), Color(0xFFD97706), Color(0xFF1A1400),
        Color(0xFFD97706), Color(0xFFEAB308), Color(0xFFF59E0B),
    )
    PaletteId.TEAL -> PaletteDef(
        Color(0xFF2DD4BF), Color(0xFF99F6E4), Color(0xFF0D9488), Color(0xFF031A17),
        Color(0xFF0D9488), Color(0xFF14B8A6), Color(0xFF14B8A6),
    )
    PaletteId.ROSE -> PaletteDef(
        Color(0xFFF472B6), Color(0xFFFBCFE8), Color(0xFFDB2777), Color(0xFF250617),
        Color(0xFFDB2777), Color(0xFFEC4899), Color(0xFFF472B6),
    )
    PaletteId.CUSTOM -> {
        val primary = custom ?: Color(0xFFFF3B5C)
        val secondary = lerp(primary, Color.White, 0.38f)
        val onAccent = if (primary.luminance() > 0.55f) Color(0xFF0A0A0F) else Color.White
        PaletteDef(primary, secondary, primary, onAccent, primary, secondary, primary)
    }
}

fun palettePreview(
    id: PaletteId,
    style: StyleMode = StyleMode.LIQUID_GLASS,
    customAccent: Color? = null,
): Pair<Color, Color> {
    val p = paletteDef(id, customAccent)
    return if (style == StyleMode.FROSTED_GLASS) {
        p.lightPrimary to p.lightSecondary
    } else {
        p.primary to p.secondary
    }
}

private fun tint(base: Color, accent: Color, amount: Float): Color = lerp(base, accent, amount.coerceIn(0f, 1f))

fun buildGlassColors(
    style: StyleMode,
    palette: PaletteId,
    glassDepth: Float = 0.5f,
    customAccent: Color? = null,
): GlassColors {
    val p = paletteDef(palette, customAccent)
    val primary = p.primary
    val secondary = p.secondary
    val glow = p.glow
    // 0 -> 0.55x density, 0.5 -> 1x, 1 -> 1.45x
    val depth = (0.55f + glassDepth.coerceIn(0f, 1f) * 0.9f)
    return when (style) {
        StyleMode.LIQUID_GLASS -> GlassColors(
            isGlass = true,
            isFrosted = false,
            isLight = false,
            bgTop = tint(Color(0xFF070A16), glow, 0.24f),
            bgBottom = tint(Color(0xFF04050B), glow, 0.10f),
            cardTop = tint(Color(0xFFB9CAFF), primary, 0.55f).copy(alpha = 0.105f * depth),
            cardBottom = tint(Color(0xFF9FB4FF), primary, 0.55f).copy(alpha = 0.038f * depth),
            cardBorderStrong = tint(Color.White, primary, 0.28f).copy(alpha = 0.34f),
            cardBorder = tint(Color.White, primary, 0.22f).copy(alpha = 0.14f),
            cardBorderSoft = tint(Color.White, primary, 0.18f).copy(alpha = 0.04f),
            textPrimary = Color(0xFFF8FAFF),
            textSecondary = tint(Color(0xFFC6D0E8), secondary, 0.16f),
            textTertiary = tint(Color(0xFF8D99B8), primary, 0.16f),
            accent = primary,
            accentSecondary = secondary,
            glowA = glow,
            glowB = secondary,
            glowC = primary,
            onAccent = p.onAccent,
            surface = tint(Color.White, primary, 0.22f).copy(alpha = 0.065f * depth),
            surfaceHigh = tint(Color.White, primary, 0.30f).copy(alpha = 0.11f * depth),
            fieldBg = tint(Color.White, primary, 0.20f).copy(alpha = 0.055f * depth),
            fieldBorder = tint(Color.White, primary, 0.25f).copy(alpha = 0.15f),
            divider = tint(Color.White, primary, 0.20f).copy(alpha = 0.07f),
            success = Color(0xFF34D399),
            danger = Color(0xFFFF5D7A),
            navBackground = tint(Color(0xFF0E1226), glow, 0.30f).copy(alpha = 0.58f),
            navSelected = Color.White.copy(alpha = 0.12f),
            sheet = tint(Color(0xFF0B0F1F), glow, 0.18f),
            dialog = tint(Color(0xFF10152A), glow, 0.18f),
            scrim = Color.Black,
            specular = Color.White,
            shadow = Color.Black,
        )
        StyleMode.FROSTED_GLASS -> GlassColors(
            // Frosted Glass: smooth milky translucent panes over a blurred blue-teal backdrop,
            // like looking through real frosted glass (thin bright rim, soft inner glow).
            isGlass = true,
            isFrosted = true,
            isLight = false,
            bgTop = tint(Color(0xFF0B2436), glow, 0.40f),
            bgBottom = tint(Color(0xFF030A12), glow, 0.14f),
            cardTop = tint(Color.White, primary, 0.10f).copy(alpha = (0.19f * depth).coerceAtMost(0.42f)),
            cardBottom = tint(Color.White, primary, 0.08f).copy(alpha = (0.07f * depth).coerceAtMost(0.18f)),
            cardBorderStrong = Color.White.copy(alpha = 0.70f),
            cardBorder = Color.White.copy(alpha = 0.34f),
            cardBorderSoft = Color.White.copy(alpha = 0.10f),
            textPrimary = Color(0xFFF8FAFF),
            textSecondary = tint(Color(0xFFDDE5F6), primary, 0.15f),
            textTertiary = tint(Color(0xFFA5B2CF), primary, 0.12f),
            accent = primary,
            accentSecondary = secondary,
            glowA = glow,
            glowB = secondary,
            glowC = primary,
            onAccent = p.onAccent,
            surface = tint(Color.White, primary, 0.10f).copy(alpha = (0.10f * depth).coerceAtMost(0.28f)),
            surfaceHigh = tint(Color.White, primary, 0.14f).copy(alpha = (0.16f * depth).coerceAtMost(0.38f)),
            fieldBg = tint(Color.White, primary, 0.08f).copy(alpha = (0.10f * depth).coerceAtMost(0.26f)),
            fieldBorder = Color.White.copy(alpha = 0.36f),
            divider = Color.White.copy(alpha = 0.10f),
            success = Color(0xFF34D399),
            danger = Color(0xFFFF6B8A),
            navBackground = tint(Color(0xFF07141F), glow, 0.30f).copy(alpha = (0.40f * depth).coerceAtMost(0.68f)),
            navSelected = Color.White.copy(alpha = 0.16f),
            sheet = tint(Color(0xFF0C1B28), glow, 0.25f),
            dialog = tint(Color(0xFF0E2030), glow, 0.25f),
            scrim = Color.Black,
            specular = Color.White,
            shadow = Color.Black,
        )
        StyleMode.MINIMAL -> GlassColors(
            // The palette tints the whole UI: backgrounds, cards, fields and navigation.
            isGlass = false,
            isFrosted = false,
            isLight = false,
            bgTop = tint(Color(0xFF06060A), glow, 0.20f),
            bgBottom = tint(Color(0xFF030306), glow, 0.09f),
            cardTop = tint(Color(0xFF15151B), glow, 0.22f),
            cardBottom = tint(Color(0xFF101015), glow, 0.14f),
            cardBorderStrong = tint(Color.White, primary, 0.35f).copy(alpha = 0.24f),
            cardBorder = tint(Color.White, primary, 0.30f).copy(alpha = 0.11f),
            cardBorderSoft = tint(Color.White, primary, 0.20f).copy(alpha = 0.05f),
            textPrimary = tint(Color(0xFFF5F5F7), secondary, 0.10f),
            textSecondary = tint(Color(0xFFA2A2AE), secondary, 0.24f),
            textTertiary = tint(Color(0xFF6B6B76), primary, 0.28f),
            accent = primary,
            accentSecondary = secondary,
            glowA = glow,
            glowB = secondary,
            glowC = primary,
            onAccent = p.onAccent,
            surface = tint(Color(0xFF1A1A21), glow, 0.22f),
            surfaceHigh = tint(Color(0xFF23232C), glow, 0.28f),
            fieldBg = tint(Color(0xFF17171D), glow, 0.20f),
            fieldBorder = tint(Color.White, primary, 0.30f).copy(alpha = 0.14f),
            divider = tint(Color.White, primary, 0.20f).copy(alpha = 0.08f),
            success = Color(0xFF34D399),
            danger = Color(0xFFFF4D6D),
            navBackground = tint(Color(0xFF0C0C11), glow, 0.24f),
            navSelected = tint(Color.White, primary, 0.20f).copy(alpha = 0.11f),
            sheet = tint(Color(0xFF111116), glow, 0.16f),
            dialog = tint(Color(0xFF17171D), glow, 0.16f),
            scrim = Color.Black,
            specular = Color.White,
            shadow = Color.Black,
        )
    }
}

/** Thin, airy 2026 typography: light display weights and tighter tracking on big numerals. */
private fun scaledTypography(base: Typography, family: FontFamily): Typography = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 46.sp, lineHeight = 50.sp, letterSpacing = (-1.4).sp),
    displayMedium = base.displayMedium.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.2).sp),
    displaySmall = base.displaySmall.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 33.sp, lineHeight = 38.sp, letterSpacing = (-0.8).sp),
    headlineLarge = base.headlineLarge.copy(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 33.sp, letterSpacing = (-0.4).sp),
    headlineMedium = base.headlineMedium.copy(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = (-0.3).sp),
    headlineSmall = base.headlineSmall.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 25.sp),
    titleLarge = base.titleLarge.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 19.sp, lineHeight = 24.sp),
    titleMedium = base.titleMedium.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 21.sp),
    titleSmall = base.titleSmall.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    bodyLarge = base.bodyLarge.copy(fontFamily = family, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = base.bodyMedium.copy(fontFamily = family, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = base.bodySmall.copy(fontFamily = family, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = base.labelLarge.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = base.labelMedium.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = base.labelSmall.copy(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp),
)

@Composable
fun rememberAppFont(settings: AppSettings): FontFamily = remember(settings.fontChoice, settings.customFontPath) {
    when (settings.fontChoice) {
        FontChoice.SYSTEM -> FontFamily.SansSerif
        FontChoice.SERIF -> FontFamily.Serif
        FontChoice.MONO -> FontFamily.Monospace
        FontChoice.CUSTOM -> {
            val path = settings.customFontPath
            if (!path.isNullOrBlank()) {
                runCatching { FontFamily(Typeface.createFromFile(File(path))) }
                    .getOrNull() ?: FontFamily.Serif
            } else {
                FontFamily.Serif
            }
        }
    }
}

@Composable
fun TgAiTheme(
    settings: AppSettings,
    content: @Composable () -> Unit,
) {
    val customAccent = remember(settings.palette, settings.customAccentHex) {
        if (settings.palette == PaletteId.CUSTOM) parseAccentColor(settings.customAccentHex) else null
    }
    val colors = remember(settings.style, settings.palette, settings.glassDepth, customAccent) {
        buildGlassColors(settings.style, settings.palette, settings.glassDepth, customAccent)
    }
    val family = rememberAppFont(settings)
    val typography = remember(family) { scaledTypography(Typography(), family) }
    val density = LocalDensity.current
    val colorScheme = remember(colors) {
        if (colors.isLight) {
            lightColorScheme(
                primary = colors.accent,
                onPrimary = colors.onAccent,
                primaryContainer = colors.accent.copy(alpha = 0.16f),
                onPrimaryContainer = colors.textPrimary,
                secondary = colors.accentSecondary,
                onSecondary = colors.onAccent,
                background = colors.bgTop,
                onBackground = colors.textPrimary,
                surface = colors.sheet,
                onSurface = colors.textPrimary,
                surfaceVariant = colors.surfaceHigh,
                onSurfaceVariant = colors.textSecondary,
                outline = colors.cardBorder,
                outlineVariant = colors.divider,
                error = colors.danger,
                onError = Color.White,
            )
        } else {
            darkColorScheme(
                primary = colors.accent,
                onPrimary = colors.onAccent,
                primaryContainer = colors.accent.copy(alpha = 0.18f),
                onPrimaryContainer = colors.textPrimary,
                secondary = colors.accentSecondary,
                onSecondary = colors.onAccent,
                background = colors.bgTop,
                onBackground = colors.textPrimary,
                surface = colors.sheet,
                onSurface = colors.textPrimary,
                surfaceVariant = colors.surfaceHigh,
                onSurfaceVariant = colors.textSecondary,
                outline = colors.cardBorder,
                outlineVariant = colors.divider,
                error = colors.danger,
                onError = Color.White,
            )
        }
    }

    CompositionLocalProvider(
        LocalGlassColors provides colors,
        LocalStyleMode provides settings.style,
        LocalAccentPalette provides settings.palette,
        LocalAppBackgroundPath provides settings.backgroundImagePath,
        LocalBackgroundDim provides settings.backgroundDim,
        LocalBackgroundBlur provides settings.backgroundBlur,
        LocalAnimationsEnabled provides settings.animations,
        LocalLang provides settings.language,
        LocalDensity provides Density(density.density, (density.fontScale * settings.fontScale).coerceIn(0.6f, 1.6f)),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
