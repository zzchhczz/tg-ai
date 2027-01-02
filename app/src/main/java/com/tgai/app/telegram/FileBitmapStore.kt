package com.tgai.app.telegram

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Decodes message photos from TDLib files with a bounded in-memory bitmap cache. */
object FileBitmapStore {

    private const val MAX_CACHE_BYTES = 24 * 1024 * 1024

    private val cache = object : LruCache<Int, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    fun cached(fileId: Int?): Bitmap? = if (fileId == null) null else cache.get(fileId)

    suspend fun load(fileId: Int, maxSide: Int = 1280): Bitmap? {
        cache.get(fileId)?.let { return it }
        val bmp = withContext(Dispatchers.IO) {
            val path = runCatching { TelegramEngine.downloadFileById(fileId, 40_000) }.getOrNull()
                ?: return@withContext null
            decodeSampled(path, maxSide)
        } ?: return null
        cache.put(fileId, bmp)
        return bmp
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
