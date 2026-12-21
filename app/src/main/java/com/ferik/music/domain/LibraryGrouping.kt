package com.ferik.music.domain

/** Pure grouping/sorting helpers for library browse lists (unit-tested). */
object LibraryGrouping {

    /**
     * Albums are identified by album name + album artist (falling back to
     * the track artist). MediaStore's album id is not usable for this: on
     * Android 8 it is keyed by album name + folder, so it merges different
     * artists' same-named albums and splits multi-disc albums by folder.
     */
    fun albumKey(track: Track): String =
        track.album.lowercase() + "\u0000" + (track.albumArtist ?: track.artist).lowercase()

    /**
     * Album names shared by tracks with more than one track artist: either a
     * compilation or unrelated albums with the same name. Only these need the
     * ALBUMARTIST tag read to be grouped correctly.
     */
    fun ambiguousAlbumNames(tracks: List<Track>): Set<String> =
        tracks.groupBy { it.album.lowercase() }
            .filterValues { group -> group.map { it.artist.lowercase() }.distinct().size > 1 }
            .keys

    fun albums(tracks: List<Track>): List<AlbumSummary> =
        tracks.groupBy(::albumKey)
            .map { (key, group) ->
                val first = group.first()
                AlbumSummary(
                    key = key,
                    album = first.album,
                    artist = first.albumArtist ?: first.artist,
                    albumId = first.albumId,
                    artworkUri = group.firstNotNullOfOrNull { it.artworkUri },
                    trackCount = group.size,
                    year = group.firstNotNullOfOrNull { it.year },
                )
            }
            .sortedWith(compareBy({ it.album.lowercase() }, { it.artist.lowercase() }))

    fun artists(tracks: List<Track>): List<ArtistSummary> =
        tracks.groupBy { it.artist.lowercase() }
            .values
            .map { group ->
                ArtistSummary(
                    name = group.first().artist,
                    trackCount = group.size,
                    artworkUri = group.firstNotNullOfOrNull { it.artworkUri },
                )
            }
            .sortedBy { it.name.lowercase() }

    fun genres(tracks: List<Track>): List<GenreSummary> =
        tracks.groupBy { it.genre.lowercase() }
            .values
            .map { group -> GenreSummary(name = group.first().genre, trackCount = group.size) }
            .sortedBy { it.name.lowercase() }

    fun tracksByAlbum(tracks: List<Track>, key: String): List<Track> =
        tracks.filter { albumKey(it) == key }

    fun tracksByArtist(tracks: List<Track>, artist: String): List<Track> =
        tracks.filter { it.artist.equals(artist, ignoreCase = true) }

    fun tracksByGenre(tracks: List<Track>, genre: String): List<Track> =
        tracks.filter { it.genre.equals(genre, ignoreCase = true) }

    /** First letter bucket for index-bar purposes: "A".."Z" or "#" for anything else. */
    fun bucketOf(title: String): String {
        val first = title.trim().firstOrNull() ?: return "#"
        val upper = first.uppercaseChar()
        return if (upper in 'A'..'Z') upper.toString() else "#"
    }
}
