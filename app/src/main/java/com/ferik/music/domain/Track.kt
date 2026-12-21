package com.ferik.music.domain

enum class TrackSource { LOCAL, STREAM }

/** MediaStore uses the literal "<unknown>" for missing tags; treat it (and blanks) as absent. */
private fun String?.normalized(): String? =
    this?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }

/**
 * One playable item, whether it came from the device library or from
 * YouTube Music search. Local ids are "local:<mediaStoreId>", streamed
 * ids are "stream:<videoId>".
 */
data class Track(
    val id: String,
    val source: TrackSource,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long? = null,
    val genre: String = UNKNOWN,
    val durationMs: Long = 0L,
    val year: Int? = null,
    val artworkUri: String? = null,
    val localPath: String? = null,
    val streamVideoId: String? = null,
    /** Browse id for streamed album/artist search results (null for songs). */
    val browseId: String? = null,
    /** ALBUMARTIST tag, read only where album grouping is ambiguous; null = use [artist]. */
    val albumArtist: String? = null,
) {
    companion object {
        const val UNKNOWN = "Unknown"

        /** Normalises raw tag values: blank/null metadata becomes "Unknown". */
        fun local(
            mediaId: Long,
            title: String?,
            artist: String?,
            album: String?,
            albumId: Long?,
            genre: String?,
            durationMs: Long,
            artworkUri: String?,
            localPath: String?,
            year: Int? = null,
        ): Track = Track(
            id = "local:$mediaId",
            source = TrackSource.LOCAL,
            title = title.normalized() ?: UNKNOWN,
            artist = artist.normalized() ?: UNKNOWN,
            album = album.normalized() ?: UNKNOWN,
            albumId = albumId?.takeIf { it > 0 },
            genre = genre.normalized() ?: UNKNOWN,
            durationMs = durationMs.coerceAtLeast(0),
            year = year?.takeIf { it > 0 },
            artworkUri = artworkUri,
            localPath = localPath,
        )

        fun stream(
            videoId: String,
            title: String?,
            artist: String?,
            album: String?,
            genre: String = UNKNOWN,
            durationMs: Long = 0L,
            artworkUri: String? = null,
        ): Track = Track(
            id = "stream:$videoId",
            source = TrackSource.STREAM,
            title = title.normalized() ?: UNKNOWN,
            artist = artist.normalized() ?: UNKNOWN,
            album = album.normalized() ?: UNKNOWN,
            genre = genre,
            durationMs = durationMs.coerceAtLeast(0),
            artworkUri = artworkUri,
            streamVideoId = videoId,
        )
    }
}

data class AlbumSummary(
    /** Grouping identity (album name + album artist); use with [LibraryGrouping.tracksByAlbum]. */
    val key: String,
    val album: String,
    val artist: String,
    val albumId: Long?,
    val artworkUri: String?,
    val trackCount: Int,
    val year: Int? = null,
)

data class ArtistSummary(
    val name: String,
    val trackCount: Int,
    val artworkUri: String?,
)

data class GenreSummary(
    val name: String,
    val trackCount: Int,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }
