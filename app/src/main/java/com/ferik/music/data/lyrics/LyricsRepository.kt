package com.ferik.music.data.lyrics

import android.content.Context
import com.ferik.music.domain.Track
import com.ferik.music.lyrics.EmbeddedLyricsReader
import com.ferik.music.lyrics.LrcParser
import com.ferik.music.lyrics.LyricLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

enum class LyricsSource { SIDECAR, EMBEDDED, CACHE, LRCLIB }

sealed interface LyricsState {
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data object Instrumental : LyricsState
    data class Found(val lines: List<LyricLine>, val source: LyricsSource) : LyricsState {
        val isSynced: Boolean get() = lines.any { it.timeMs != null }
    }
}

/**
 * Resolution order (spec): sidecar `.lrc` → embedded tags → disk cache →
 * LRCLIB network → not found. Fetched lyrics are cached as files so
 * replays work offline.
 */
class LyricsRepository(context: Context) {

    private val cacheDir = File(context.applicationContext.cacheDir, "lyrics").apply { mkdirs() }
    private val client = LrcLibClient()

    suspend fun resolve(track: Track): LyricsState = withContext(Dispatchers.IO) {
        sidecarLyrics(track)?.let { return@withContext found(it, LyricsSource.SIDECAR) }
        embeddedLyrics(track)?.let { return@withContext found(it, LyricsSource.EMBEDDED) }
        cacheFile(track).takeIf { it.exists() }?.let { file ->
            runCatching { file.readText() }.getOrNull()?.let { return@withContext found(it, LyricsSource.CACHE) }
        }
        // No point (and a needless privacy leak) in asking an online service
        // about a track we cannot identify.
        if (track.artist == Track.UNKNOWN || track.title.isBlank()) return@withContext LyricsState.NotFound
        val durationSeconds = if (track.durationMs > 0) (track.durationMs / 1000).toInt() else null
        val result = client.fetch(
            title = track.title,
            artist = track.artist,
            durationSeconds = durationSeconds,
            album = track.album,
        ).getOrNull()
        when {
            result == null -> LyricsState.NotFound
            result.instrumental -> LyricsState.Instrumental
            result.text.isBlank() -> LyricsState.NotFound
            else -> {
                runCatching { cacheFile(track).writeText(result.text) }
                found(result.text, LyricsSource.LRCLIB)
            }
        }
    }

    private fun found(raw: String, source: LyricsSource): LyricsState {
        val lines = LrcParser.parse(raw)
        return if (lines.isEmpty()) LyricsState.NotFound else LyricsState.Found(lines, source)
    }

    private fun sidecarLyrics(track: Track): String? {
        val path = track.localPath ?: return null
        val base = path.substringBeforeLast('.', path)
        val sidecar = File("$base.lrc")
        if (!sidecar.exists()) return null
        return runCatching { sidecar.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun embeddedLyrics(track: Track): String? {
        val path = track.localPath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return EmbeddedLyricsReader.readEmbeddedLyrics(file)
    }

    private fun cacheFile(track: Track): File {
        val key = "${track.title.trim().lowercase()}|${track.artist.trim().lowercase()}|${track.durationMs / 1000}"
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val name = digest.joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$name.lrc")
    }
}
