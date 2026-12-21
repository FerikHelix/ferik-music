package com.ferik.music.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import kotlin.math.abs

data class LyricsResult(
    val text: String,
    val isSynced: Boolean,
    val instrumental: Boolean,
)

@Serializable
private data class LrcLibGetResponse(
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val instrumental: Boolean = false,
)

@Serializable
private data class LrcLibSearchTrack(
    val duration: Double? = null,
    val syncedLyrics: String? = null,
    val plainLyrics: String? = null,
    val instrumental: Boolean = false,
)

/**
 * LRCLIB client (https://lrclib.net): exact `GET /api/get` by
 * title/artist/duration first (synced preferred, plain fallback), then a
 * best-duration match from `/api/search` when the exact lookup misses.
 * A descriptive User-Agent is sent, as LRCLIB requires of API clients.
 */
class LrcLibClient(
    private val http: OkHttpClient = sharedClient,
    private val baseUrl: String = BASE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun fetch(
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String? = null,
    ): Result<LyricsResult> = withContext(Dispatchers.IO) {
        runCatching {
            val exact = getExact(title, artist, durationSeconds, album)
            if (exact != null) return@runCatching exact
            searchBestMatch(title, artist, durationSeconds, album)
                ?: throw IOException("Lyrics unavailable")
        }
    }

    private fun getExact(
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String?,
    ): LyricsResult? {
        val url = baseUrl.toHttpUrlBuilder()
            .addPathSegment("api").addPathSegment("get")
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .apply {
                if (durationSeconds != null) addQueryParameter("duration", durationSeconds.toString())
                if (!album.isNullOrBlank() && album != "Unknown") addQueryParameter("album_name", album)
            }
            .build()
        val response = http.newCall(request(url.toString())).execute()
        response.use { resp ->
            if (resp.code == 404) return null
            if (!resp.isSuccessful) throw IOException("LRCLIB error ${resp.code}")
            val body = resp.body?.string() ?: return null
            return parseGetResponse(body)
        }
    }

    private fun searchBestMatch(
        title: String,
        artist: String,
        durationSeconds: Int?,
        album: String?,
    ): LyricsResult? {
        val url = baseUrl.toHttpUrlBuilder()
            .addPathSegment("api").addPathSegment("search")
            .addQueryParameter("track_name", title)
            .addQueryParameter("artist_name", artist)
            .apply {
                if (!album.isNullOrBlank() && album != "Unknown") addQueryParameter("album_name", album)
            }
            .build()
        val response = http.newCall(request(url.toString())).execute()
        response.use { resp ->
            if (!resp.isSuccessful) throw IOException("LRCLIB error ${resp.code}")
            val body = resp.body?.string() ?: return null
            return parseSearchResponse(body, durationSeconds)
        }
    }

    internal fun parseGetResponse(body: String): LyricsResult? {
        val parsed = json.decodeFromString(LrcLibGetResponse.serializer(), body)
        return toResult(parsed.syncedLyrics, parsed.plainLyrics, parsed.instrumental)
    }

    internal fun parseSearchResponse(body: String, durationSeconds: Int?): LyricsResult? {
        val tracks = json.decodeFromString<List<LrcLibSearchTrack>>(body)
        // A fuzzy hit of a very different length is probably another recording
        // (or another song): showing its lyrics would be worse than none.
        val candidates = if (durationSeconds == null) tracks else tracks.filter { track ->
            val d = track.duration
            d != null && abs(d - durationSeconds) <= SEARCH_DURATION_TOLERANCE_S
        }
        if (candidates.isEmpty()) return null
        // Prefer synced, then the closest duration.
        val best = candidates.minWithOrNull(
            compareBy(
                { if (it.syncedLyrics.isNullOrBlank()) 1 else 0 },
                { track ->
                    val d = track.duration
                    if (durationSeconds == null || d == null) Int.MAX_VALUE
                    else abs(d - durationSeconds).toInt()
                },
            )
        ) ?: return null
        return toResult(best.syncedLyrics, best.plainLyrics, best.instrumental)
    }

    private fun toResult(synced: String?, plain: String?, instrumental: Boolean): LyricsResult? {
        val syncedText = synced?.takeIf { it.isNotBlank() }
        val plainText = plain?.takeIf { it.isNotBlank() }
        return when {
            instrumental && syncedText == null && plainText == null ->
                LyricsResult(text = "", isSynced = false, instrumental = true)
            syncedText != null -> LyricsResult(syncedText, isSynced = true, instrumental = false)
            plainText != null -> LyricsResult(plainText, isSynced = false, instrumental = false)
            else -> null
        }
    }

    private fun request(url: String): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

    companion object {
        const val USER_AGENT = "FerikMusic/0.1.0 (Android music player)"
        const val BASE_URL = "https://lrclib.net"

        /** Fuzzy search hits must be within this many seconds of the track length. */
        const val SEARCH_DURATION_TOLERANCE_S = 3
        private fun String.toHttpUrlBuilder() = toHttpUrl().newBuilder()

        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        }
    }
}
