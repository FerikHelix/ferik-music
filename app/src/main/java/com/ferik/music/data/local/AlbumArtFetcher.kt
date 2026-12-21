package com.ferik.music.data.local

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolves album artwork for MediaStore `albumart` URIs in this order
 * (local-library-browsing / album-coverflow specs):
 *
 * 1. MediaStore album art (`content://media/external/audio/albumart/<id>`)
 * 2. the picture embedded in the album's audio files (tag read through
 *    [MediaMetadataRetriever], by content URI so it also works under
 *    scoped storage)
 * 3. neither: throws, so the caller's placeholder stays visible
 *
 * Albums found to have no art at all are remembered for [MISSING_TTL_MS]
 * so scrolling past them on weak hardware does not re-read file tags.
 */
class AlbumArtFetcher(
    private val albumId: Long,
    private val mediaStoreUri: Uri,
    private val options: Options,
    private val knownMissing: ConcurrentHashMap<Long, Long>,
) : Fetcher {

    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val expiry = knownMissing[albumId]
        if (expiry != null) {
            if (expiry > System.currentTimeMillis()) throw FileNotFoundException("No artwork for album $albumId")
            knownMissing.remove(albumId)
        }

        val context = options.context
        val bytes = loadAlbumArtBytes(context, mediaStoreUri)
        if (bytes == null) {
            if (knownMissing.size >= MAX_MISSING_ENTRIES) knownMissing.clear()
            knownMissing[albumId] = System.currentTimeMillis() + MISSING_TTL_MS
            throw FileNotFoundException("No artwork for album $albumId")
        }
        SourceFetchResult(
            source = ImageSource(Buffer().write(bytes), options.fileSystem),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<coil3.Uri> {
        private val knownMissing = ConcurrentHashMap<Long, Long>()

        override fun create(data: coil3.Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
            val uri = Uri.parse(data.toString())
            val albumId = albumIdOf(uri) ?: return null
            return AlbumArtFetcher(albumId, uri, options, knownMissing)
        }
    }

    companion object {
        private const val MISSING_TTL_MS = 10 * 60 * 1000L
        private const val MAX_MISSING_ENTRIES = 2_000

        /** Files tried per album when looking for an embedded picture. */
        private const val MAX_FILES_PER_ALBUM = 3

        /** Album id for `content://media/<volume>/audio/albumart/<id>`, else null. */
        internal fun albumIdOf(uri: Uri): Long? {
            if (uri.scheme != "content" || uri.authority != "media") return null
            val segments = uri.pathSegments
            if (segments.size < 3) return null
            if (segments[segments.size - 2] != "albumart" || segments[segments.size - 3] != "audio") return null
            return segments.last().toLongOrNull()?.takeIf { it > 0 }
        }

        /**
         * Artwork bytes for a MediaStore `albumart` URI: MediaStore's art first,
         * then a picture embedded in the album's files; null when there is none.
         * Shared by the image fetcher and the player-colour extractor so both
         * always agree on what the cover is.
         */
        fun loadAlbumArtBytes(context: Context, uri: Uri): ByteArray? {
            val albumId = albumIdOf(uri) ?: return null
            return mediaStoreArt(context, uri) ?: embeddedPicture(context, albumId)
        }

        private fun mediaStoreArt(context: Context, uri: Uri): ByteArray? =
            try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null // FileNotFound / SecurityException: album has no MediaStore art
            }

        private fun embeddedPicture(context: Context, albumId: Long): ByteArray? {
            val trackUris = firstTrackUris(context, albumId)
            for (trackUri in trackUris) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, trackUri)
                    retriever.embeddedPicture?.takeIf { it.isNotEmpty() }?.let { return it }
                } catch (_: Exception) {
                    // unreadable / unsupported file: try the next track
                } finally {
                    runCatching { retriever.release() }
                }
            }
            return null
        }

        private fun firstTrackUris(context: Context, albumId: Long): List<Uri> {
            val result = mutableListOf<Uri>()
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID),
                    "${MediaStore.Audio.Media.ALBUM_ID} = ?",
                    arrayOf(albumId.toString()),
                    "${MediaStore.Audio.Media.TRACK} ASC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    while (cursor.moveToNext() && result.size < MAX_FILES_PER_ALBUM) {
                        result += ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idCol)
                        )
                    }
                }
            }
            return result
        }
    }
}
