package com.ferik.music.data.streaming

import com.zionhuang.innertube.NewPipeUtils
import com.zionhuang.innertube.YouTube
import com.zionhuang.innertube.models.AlbumItem
import com.zionhuang.innertube.models.ArtistItem
import com.zionhuang.innertube.models.SongItem
import com.zionhuang.innertube.models.YouTubeClient
import com.ferik.music.domain.Track
import com.ferik.music.domain.TrackSource
import com.zionhuang.innertube.NetworkPatience
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.IOException

/**
 * [StreamingRepository] backed by the vendored InnerTune-lineage innertube
 * client (pinned commit in docs/spike-notes.md). No account, cookie, or
 * login is ever set on the client — search and playback are unauthenticated.
 *
 * Stream resolution (verified live, Dec 2026): fetch a fresh visitorData
 * once (the VISIONOS client bot-checks without one), then try VISIONOS
 * first — its URLs are exempt from YouTube's proof-of-origin enforcement
 * that kills IOS/VR stream URLs with 403s — with ANDROID_VR_NO_AUTH and
 * IOS as fallbacks. Signature deciphering, when a format needs it, goes
 * through the client's NewPipeUtils.
 */
class InnertubeStreamingRepository(
    /** Whether the device has a usable network right now; offline requests fail at once. */
    private val isOnline: () -> Boolean = { true },
) : StreamingRepository {

    /**
     * Every upstream call fails fast and visibly: immediately when there is no
     * network, and after [OPERATION_TIMEOUT_MS] when the network is up but the
     * service does not answer, so callers always reach their error path
     * instead of waiting in a spinner or "buffering" state.
     */
    private suspend fun <T> guarded(block: suspend () -> Result<T>): Result<T> {
        val online = isOnline()
        NetworkPatience.online = online
        if (!online) return Result.failure(IOException("No network connection."))
        // The work runs in its own scope and we only wait on it with a timeout:
        // the innertube calls wrap everything in Result (swallowing
        // cancellation) and block in OkHttp, so cancelling the caller's
        // coroutine alone would not release it.
        val work = workScope.async { block() }
        return try {
            withTimeout(OPERATION_TIMEOUT_MS) { work.await() }
        } catch (e: TimeoutCancellationException) {
            work.cancel()
            Result.failure(IOException("YouTube Music did not respond in time.", e))
        }
    }

    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private companion object {
        const val OPERATION_TIMEOUT_MS = 15_000L
    }

    private val visitorLock = Mutex()
    @Volatile private var visitorAttempted = false

    private suspend fun ensureVisitorData() {
        if (visitorAttempted) return
        visitorLock.withLock {
            if (visitorAttempted) return
            visitorAttempted = true
            YouTube.visitorData().getOrNull()?.let { YouTube.visitorData = it }
        }
    }

    override suspend fun searchSongs(query: String): Result<List<Track>> = guarded {
        YouTube.search(query, YouTube.SearchFilter.FILTER_SONG).mapCatching { page ->
            page.items.filterIsInstance<SongItem>().map { it.toTrack() }
        }
    }

    override suspend fun searchAlbums(query: String): Result<List<Track>> = guarded {
        YouTube.search(query, YouTube.SearchFilter.FILTER_ALBUM).mapCatching { page ->
            page.items.filterIsInstance<AlbumItem>().map { album ->
                Track(
                    id = "stream-album:${album.browseId}",
                    source = TrackSource.STREAM,
                    title = album.title,
                    artist = album.artists?.joinToString(", ") { it.name } ?: Track.UNKNOWN,
                    album = album.title,
                    year = album.year,
                    artworkUri = album.thumbnail,
                    browseId = album.browseId,
                )
            }
        }
    }

    override suspend fun searchArtists(query: String): Result<List<Track>> = guarded {
        YouTube.search(query, YouTube.SearchFilter.FILTER_ARTIST).mapCatching { page ->
            page.items.filterIsInstance<ArtistItem>().map { artist ->
                Track(
                    id = "stream-artist:${artist.id}",
                    source = TrackSource.STREAM,
                    title = artist.title,
                    artist = artist.title,
                    album = artist.title,
                    artworkUri = artist.thumbnail,
                    browseId = artist.id,
                )
            }
        }
    }

    override suspend fun albumTracks(browseId: String): Result<List<Track>> = guarded {
        YouTube.album(browseId).mapCatching { page ->
            page.songs.map { it.toTrack() }
        }
    }

    override suspend fun artistTracks(browseId: String): Result<List<Track>> = guarded {
        YouTube.artist(browseId).mapCatching { page ->
            page.sections.flatMap { section ->
                section.items.filterIsInstance<SongItem>().map { it.toTrack() }
            }
        }
    }

    override suspend fun resolveStream(videoId: String): Result<StreamResolution> = guarded {
        runCatching { resolveStreamUnguarded(videoId) }
    }

    private suspend fun resolveStreamUnguarded(videoId: String): StreamResolution {
        ensureVisitorData()
        val clients = listOf(
            YouTubeClient.VISIONOS,
            YouTubeClient.ANDROID_VR_NO_AUTH,
            YouTubeClient.IOS,
        )
        for (client in clients) {
            val signatureTimestamp = if (client.useSignatureTimestamp) {
                NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()
            } else {
                null
            }
            val response = YouTube.player(
                videoId = videoId,
                client = client,
                signatureTimestamp = signatureTimestamp,
            ).getOrNull() ?: continue
            if (response.playabilityStatus.status != "OK") continue
            // Prefer the opus/webm ladder like the upstream players do.
            val format = response.streamingData?.adaptiveFormats
                ?.filter { it.isAudio }
                ?.maxByOrNull { it.bitrate + if (it.mimeType.startsWith("audio/webm")) 10240 else 0 }
                ?: continue
            val url = NewPipeUtils.getStreamUrl(format, videoId).getOrElse { format.url }
                ?: continue
            return StreamResolution(
                url = url,
                expiresAtMs = System.currentTimeMillis() +
                    (response.streamingData?.expiresInSeconds ?: 3600) * 1000L,
                sampleRate = format.audioSampleRate,
                bitRate = format.bitrate,
            )
        }
        throw IOException("No playable stream found for this track.")
    }

    private fun SongItem.toTrack(): Track = Track.stream(
        videoId = id,
        title = title,
        artist = artists.joinToString(", ") { it.name }.ifBlank { Track.UNKNOWN },
        album = album?.name,
        durationMs = (duration ?: 0) * 1000L,
        artworkUri = thumbnail,
    )
}
