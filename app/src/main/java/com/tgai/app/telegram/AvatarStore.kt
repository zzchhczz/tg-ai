package com.tgai.app.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/**
 * Downloads and caches chat/person avatars from TDLib and computes the dominant avatar colour
 * used to highlight group-chat messages per participant.
 */
object AvatarStore {

    private val paths = ConcurrentHashMap<String, String>()
    private val colorCache = ConcurrentHashMap<Long, Int>()
    private val bitmaps = object : LruCache<String, Bitmap>(80) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    private fun key(chatId: Long?, userId: Long?): String =
        if (userId != null && userId != 0L) "u$userId" else "c${chatId ?: 0L}"

    suspend fun avatarBitmap(chatId: Long? = null, userId: Long? = null): Bitmap? {
        val k = key(chatId, userId)
        bitmaps.get(k)?.let { return it }
        val path = withContext(Dispatchers.IO) {
            paths[k] ?: runCatching {
                if (userId != null && userId != 0L) {
                    TelegramEngine.userAvatarPath(userId)
                } else if (chatId != null && chatId != 0L) {
                    TelegramEngine.chatAvatarPath(chatId)
                } else {
                    null
                }
            }.getOrNull()?.also { if (it.isNotBlank()) paths[k] = it }
        } ?: return null
        val bmp = withContext(Dispatchers.IO) { decodeSampled(path, 160) } ?: return null
        bitmaps.put(k, bmp)
        return bmp
    }

    /** Dominant highlight colour of a participant's avatar; deterministic fallback if unavailable. */
    suspend fun dominantColorForUser(userId: Long): Int {
        if (userId == 0L) return AvatarColor.fallback("unknown")
        colorCache[userId]?.let { return it }
        val bmp = avatarBitmap(userId = userId)
        val dominant = bmp?.let { dominantFromBitmap(it) }
        if (dominant != null) {
            colorCache[userId] = dominant
            return dominant
        }
        return AvatarColor.fallback("u:$userId")
    }

    private fun dominantFromBitmap(bitmap: Bitmap): Int? {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return null
        val step = max(1, max(w, h) / 48)
        val pixels = ArrayList<Int>()
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                pixels.add(bitmap.getPixel(x, y))
                x += step
            }
            y += step
        }
        return AvatarColor.fromPixels(pixels.toIntArray())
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
}
