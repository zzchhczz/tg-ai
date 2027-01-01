package com.tgai.app.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Decodes downloaded photos, downscales them and turns them into compact JPEG data URLs. */
object ImageTools {

    fun fileToDataUrl(path: String, maxBytes: Long): String? {
        var bitmap = decodeSampled(path, 1280) ?: return null
        try {
            val limit = max(32_000L, maxBytes)
            var quality = 85
            var bytes = compress(bitmap, quality)
            while (bytes.size > limit && quality > 35) {
                quality -= 10
                bytes = compress(bitmap, quality)
            }
            var guard = 0
            while (bytes.size > limit && guard < 6) {
                guard++
                val nw = max(1, bitmap.width * 3 / 4)
                val nh = max(1, bitmap.height * 3 / 4)
                bitmap = Bitmap.createScaledBitmap(bitmap, nw, nh, true)
                bytes = compress(bitmap, 70)
            }
            if (bytes.isEmpty()) return null
            return "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            return null
        }
    }

    private fun decodeSampled(path: String, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(path, opts) ?: return null
        val largest = max(bmp.width, bmp.height)
        if (largest <= maxSide) return bmp
        val scale = maxSide.toFloat() / largest
        return Bitmap.createScaledBitmap(
            bmp,
            max(1, (bmp.width * scale).toInt()),
            max(1, (bmp.height * scale).toInt()),
            true,
        )
    }

    private fun compress(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        return out.toByteArray()
    }
}
