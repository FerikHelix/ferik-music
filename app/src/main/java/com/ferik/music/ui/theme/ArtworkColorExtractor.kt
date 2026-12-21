package com.ferik.music.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/**
 * Extracts a dominant-colour seed from artwork. Runs on IO, downscales to a
 * tiny 24x24 bitmap first, and quantises colours — cheap on low-end GPUs/CPUs
 * and never done on the main thread (spec: restrained visual cost).
 */
object ArtworkColorExtractor {

    /** Shared app-wide client (design Decision 8: one HTTP stack). */
    private val httpClient get() = com.ferik.music.data.lyrics.LrcLibClient.sharedClient

    /** Decode target: large enough for a stable dominant colour, tiny in memory. */
    private const val DECODE_TARGET_PX = 96
    private const val CACHE_SIZE = 64

    private class NoSeed

    /** Memoised seeds per artwork URI (including "no usable seed"), so revisiting a track is free. */
    private val cache = object : LinkedHashMap<String, Any>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > CACHE_SIZE
    }

    /** Power-of-two `inSampleSize` that keeps both sides >= [target]; 1 for small or invalid input. */
    fun sampleSizeFor(width: Int, height: Int, target: Int = DECODE_TARGET_PX): Int {
        if (width <= 0 || height <= 0 || target <= 0) return 1
        var sample = 1
        while (width / (sample * 2) >= target && height / (sample * 2) >= target) sample *= 2
        return sample
    }

    suspend fun seedFromArtworkUri(resolver: android.content.ContentResolver, uri: String?): Color? {
        if (uri.isNullOrBlank()) return null
        synchronized(cache) { cache[uri] }?.let { return it as? Color }
        val seed = withContext(Dispatchers.IO) { loadSeed(resolver, uri) }
        synchronized(cache) { cache[uri] = seed ?: NoSeed() }
        return seed
    }

    private fun loadSeed(resolver: android.content.ContentResolver, uri: String): Color? {
        val bitmap = runCatching {
            if (uri.startsWith("http://") || uri.startsWith("https://")) {
                // Streamed-track artwork is remote; ContentResolver cannot open it.
                val request = okhttp3.Request.Builder().url(uri).build()
                httpClient.newCall(request).execute().use { response ->
                    response.body?.bytes()?.let { bytes ->
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        val opts = BitmapFactory.Options().apply {
                            inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
                        }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    }
                }
            } else {
                val parsed = Uri.parse(uri)
                // Read the size first, then decode downsampled: never inflate a full-size cover.
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight)
                }
                resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, opts) }
            }
        }.getOrNull() ?: return null
        return try {
            seedFromBitmap(bitmap)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun seedFromBitmap(source: Bitmap): Color? {
        val size = 24
        val small = Bitmap.createScaledBitmap(source, size, size, true)
        val pixels = IntArray(size * size)
        small.getPixels(pixels, 0, size, 0, 0, size, size)
        if (small !== source) small.recycle()

        // Bucket by reduced-precision RGB; weight by saturation so grey covers
        // still yield a usable (if muted) seed instead of nothing.
        val buckets = HashMap<Int, Int>()
        for (p in pixels) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val alpha = (p ushr 24) and 0xFF
            if (alpha < 128) continue
            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            buckets[key] = (buckets[key] ?: 0) + 1
        }
        val best = buckets.maxByOrNull { it.value } ?: return null
        val r4 = (best.key shr 8) and 0xF
        val g4 = (best.key shr 4) and 0xF
        val b4 = best.key and 0xF
        return Color(
            red = (r4 * 17) / 255f,
            green = (g4 * 17) / 255f,
            blue = (b4 * 17) / 255f,
        ).takeIf { luminanceHint(it) in 0.03f..0.97f }
    }

    private fun luminanceHint(c: Color): Float =
        max(0f, min(1f, 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue))
}
