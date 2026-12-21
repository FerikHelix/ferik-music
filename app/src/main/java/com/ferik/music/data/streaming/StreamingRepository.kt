package com.ferik.music.data.streaming

import com.ferik.music.domain.Track

/** A resolved, playable stream URL for one streamed track. */
data class StreamResolution(
    val url: String,
    val expiresAtMs: Long,
    val sampleRate: Int? = null,
    val bitRate: Int? = null,
)

/**
 * Unauthenticated YouTube Music access (best-effort by spec). The UI and
 * player only ever see [Track]s and [StreamResolution]s, so the client
 * behind this interface can be re-pinned/replaced when upstream changes.
 */
interface StreamingRepository {
    suspend fun searchSongs(query: String): Result<List<Track>>
    suspend fun searchAlbums(query: String): Result<List<Track>>
    suspend fun searchArtists(query: String): Result<List<Track>>
    suspend fun albumTracks(browseId: String): Result<List<Track>>
    suspend fun artistTracks(browseId: String): Result<List<Track>>
    suspend fun resolveStream(videoId: String): Result<StreamResolution>
}
