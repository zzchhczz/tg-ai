package com.tgai.app

import com.tgai.app.telegram.AvatarColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarColorTest {

    @Test
    fun dominantColorIgnoresWhiteBackgroundAndPicksRed() {
        val pixels = IntArray(100) { 0xFFFFFFFF.toInt() }
        for (i in 0 until 30) pixels[i] = 0xFFFF3B30.toInt()
        for (i in 30 until 40) pixels[i] = 0xFF000000.toInt()
        val color = AvatarColor.fromPixels(pixels)
        assertNotNull(color)
        val c = color!!
        assertEquals(0xFF, (c ushr 24) and 0xFF)
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        assertTrue("expected reddish, got $r/$g/$b", r > g && r > b)
    }

    @Test
    fun greyAvatarHasNoDominantColor() {
        val pixels = IntArray(50) { 0xFF808080.toInt() }
        assertEquals(null, AvatarColor.fromPixels(pixels))
    }

    @Test
    fun fallbackColorIsDeterministicAndOpaque() {
        val a = AvatarColor.fallback("u:42")
        val b = AvatarColor.fallback("u:42")
        val c = AvatarColor.fallback("u:43")
        assertEquals(a, b)
        assertTrue(a != c)
        assertEquals(0xFF, (a ushr 24) and 0xFF)
    }
}
