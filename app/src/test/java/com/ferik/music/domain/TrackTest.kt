package com.ferik.music.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackTest {
    @Test
    fun local_unknownMetadataFallsBack() {
        val track = Track.local(
            mediaId = 42,
            title = null,
            artist = "  ",
            album = null,
            albumId = 0,
            genre = null,
            durationMs = -5,
            artworkUri = null,
            localPath = "/music/a.mp3",
        )
        assertEquals("local:42", track.id)
        assertEquals(TrackSource.LOCAL, track.source)
        assertEquals("Unknown", track.title)
        assertEquals("Unknown", track.artist)
        assertEquals("Unknown", track.album)
        assertEquals("Unknown", track.genre)
        assertEquals(0L, track.durationMs)
        assertNull(track.albumId)
    }

    @Test
    fun local_mediaStoreUnknownPlaceholderFallsBack() {
        val track = Track.local(
            mediaId = 7,
            title = "Real Title",
            artist = "<unknown>",
            album = "<UNKNOWN>",
            albumId = 5,
            genre = "<unknown>",
            durationMs = 1000,
            artworkUri = null,
            localPath = null,
        )
        assertEquals("Unknown", track.artist)
        assertEquals("Unknown", track.album)
        assertEquals("Unknown", track.genre)
        assertEquals("Real Title", track.title)
    }

    @Test
    fun grouping_isCaseInsensitiveAndSorted() {
        val tracks = listOf(
            Track.local(1, "B Side", "adele", "21", 10, "Soul", 1000, null, null),
            Track.local(2, "A Fire", "Adele", "21", 10, "Soul", 1000, null, null),
            Track.local(3, "C Song", "Beck", "Colors", 20, "Alt", 1000, null, null),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(listOf("21", "Colors"), albums.map { it.album })
        assertEquals(2, albums[0].trackCount)

        val artists = LibraryGrouping.artists(tracks)
        assertEquals(listOf("adele", "Beck"), artists.map { it.name })
        assertEquals(2, artists[0].trackCount)

        assertEquals(2, LibraryGrouping.tracksByArtist(tracks, "ADELE").size)
        assertEquals(2, LibraryGrouping.tracksByAlbum(tracks, albums[0].key).size)
        assertEquals(2, LibraryGrouping.tracksByGenre(tracks, "soul").size)
    }

    @Test
    fun bucketOf_letterAndNonLetter() {
        assertEquals("M", LibraryGrouping.bucketOf("Moonlight"))
        assertEquals("M", LibraryGrouping.bucketOf("  moonlight"))
        assertEquals("#", LibraryGrouping.bucketOf("99 Red Balloons"))
        assertEquals("#", LibraryGrouping.bucketOf(""))
    }

    private fun t(id: Long, title: String, artist: String, album: String, albumId: Long, albumArtist: String? = null) =
        Track.local(id, title, artist, album, albumId, "Pop", 1000, null, null).copy(albumArtist = albumArtist)

    @Test
    fun albums_sameNameDifferentArtists_areSeparate() {
        // Android 8 gives both the same MediaStore album id (same folder) - must still split.
        val tracks = listOf(
            t(1, "Hit One", "Artist One", "Greatest Hits", albumId = 8),
            t(2, "Hit Two", "Artist Two", "Greatest Hits", albumId = 8),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(2, albums.size)
        assertEquals(listOf("Artist One", "Artist Two"), albums.map { it.artist })
        assertEquals(listOf("Hit One"), LibraryGrouping.tracksByAlbum(tracks, albums[0].key).map { it.title })
        assertEquals(listOf("Hit Two"), LibraryGrouping.tracksByAlbum(tracks, albums[1].key).map { it.title })
    }

    @Test
    fun albums_multiDiscSameArtistAcrossFolders_merge() {
        // Android 8 gives different album ids per folder (Disc1/Disc2) - must still merge.
        val tracks = listOf(
            t(1, "Hit One", "Artist One", "Greatest Hits", albumId = 8),
            t(3, "Hit Three", "Artist One", "Greatest Hits", albumId = 9),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(1, albums.size)
        assertEquals(2, albums[0].trackCount)
    }

    @Test
    fun albums_compilationWithAlbumArtistTag_merges() {
        val tracks = listOf(
            t(1, "A", "Artist One", "Now 99", 5, albumArtist = "Various Artists"),
            t(2, "B", "Artist Two", "Now 99", 5, albumArtist = "Various Artists"),
        )
        val albums = LibraryGrouping.albums(tracks)
        assertEquals(1, albums.size)
        assertEquals("Various Artists", albums[0].artist)
        assertEquals(2, albums[0].trackCount)
    }

    @Test
    fun ambiguousAlbumNames_onlyFlagsSharedNamesWithMultipleArtists() {
        val tracks = listOf(
            t(1, "A", "Artist One", "Greatest Hits", 8),
            t(2, "B", "Artist Two", "Greatest Hits", 8),
            t(3, "C", "Artist One", "Solo Album", 9),
            t(4, "D", "artist one", "Solo Album", 10),
        )
        assertEquals(setOf("greatest hits"), LibraryGrouping.ambiguousAlbumNames(tracks))
    }
}
