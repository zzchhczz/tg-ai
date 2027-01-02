package com.tgai.app.telegram

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin colour helpers: finds the dominant colourful hue of an avatar and turns it
 * into a readable highlight colour for body text/bubbles in group chats.
 */
object AvatarColor {

    /** Returns an opaque ARGB highlight colour for the dominant hue, or null for grey/empty images. */
    fun fromPixels(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        // 24 hue buckets of 15 degrees; each stores weighted R/G/B sums and total weight.
        val sums = Array(24) { FloatArray(4) }
        for (p in pixels) {
            val alpha = (p ushr 24) and 0xFF
            if (alpha < 128) continue
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val hi = max(r, max(g, b))
            val lo = min(r, min(g, b))
            if (hi < 40) continue
            val v = hi / 255f
            if (v < 0.16f) continue
            val s = if (hi == 0) 0f else (hi - lo).toFloat() / hi
            if (s < 0.18f) continue
            if (lo > 215) continue // skip near-white backgrounds
            val h = hueDegrees(r, g, b, hi, lo)
            val bin = (h / 15f).toInt().coerceIn(0, 23)
            val weight = s * (0.35f + v)
            sums[bin][0] += r * weight
            sums[bin][1] += g * weight
            sums[bin][2] += b * weight
            sums[bin][3] += weight
        }
        val best = sums.maxByOrNull { it[3] } ?: return null
        if (best[3] <= 0f) return null
        val r = (best[0] / best[3]).roundToInt().coerceIn(0, 255)
        val g = (best[1] / best[3]).roundToInt().coerceIn(0, 255)
        val b = (best[2] / best[3]).roundToInt().coerceIn(0, 255)
        return clampVisible((0xFF shl 24) or (r shl 16) or (g shl 8) or b)
    }

    /** Deterministic pleasant fallback colour when a participant has no avatar. */
    fun fallback(seed: String): Int {
        val h = (seed.hashCode() and 0x7FFFFFFF) % 360
        return hsvToArgb(h.toFloat(), 0.62f, 0.80f)
    }

    /** Makes sure the colour is saturated and bright enough on both dark and light surfaces. */
    fun clampVisible(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val hi = max(r, max(g, b))
        val lo = min(r, min(g, b))
        val v = (hi / 255f).coerceIn(0.58f, 0.88f)
        val rawS = if (hi == 0) 0f else (hi - lo).toFloat() / hi
        val s = rawS.coerceAtLeast(0.48f)
        val h = hueDegrees(r, g, b, hi, lo)
        return hsvToArgb(h, s, v)
    }

    private fun hueDegrees(r: Int, g: Int, b: Int, hi: Int, lo: Int): Float {
        val d = hi - lo
        if (d == 0) return 0f
        var h = when (hi) {
            r -> ((g - b).toFloat() / d) % 6f
            g -> ((b - r).toFloat() / d) + 2f
            else -> ((r - g).toFloat() / d) + 4f
        }
        h *= 60f
        if (h < 0) h += 360f
        return h
    }

    private fun hsvToArgb(h: Float, s: Float, v: Float): Int {
        val c = v * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
