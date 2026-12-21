package com.ferik.music.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.ferik.music.domain.LibraryGrouping
import com.ferik.music.domain.Track
import com.ferik.music.domain.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Media-read permission varies by API level (scoped storage). */
object MediaPermissions {
    fun required(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, required()) == PackageManager.PERMISSION_GRANTED
}

/**
 * Indexes local audio (internal storage + SD cards) through MediaStore and
 * keeps the in-memory [tracks] fresh via a [ContentObserver].
 */
class MediaStoreRepository(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reloadJob: Job? = null
    private var observer: ContentObserver? = null

    /** Track id -> tags read from the file (see [enrichFromTags]). */
    private val tagCache = java.util.concurrent.ConcurrentHashMap<String, TagInfo>()

    private val _tracks = MutableStateFlow<List<Track>>(emptyList())
    val tracks: StateFlow<List<Track>> = _tracks.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun start() {
        if (observer == null) {
            val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean, uri: Uri?) = scheduleReload()
            }
            observer = contentObserver
            runCatching {
                appContext.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, contentObserver
                )
            }
        }
        scheduleReload(immediate = true)
    }

    fun stop() {
        observer?.let { runCatching { appContext.contentResolver.unregisterContentObserver(it) } }
        observer = null
        scope.cancel()
    }

    private fun scheduleReload(immediate: Boolean = false) {
        reloadJob?.cancel()
        reloadJob = scope.launch {
            if (!immediate) delay(600) // debounce bursts of media changes
            _isLoading.value = true
            runCatching { loadTracks() }
                .onSuccess { _tracks.value = it }
            _isLoading.value = false
            // Runs inside this job, so the next reload cancels a stale scan.
            runCatching { enrichFromTags() }
        }
    }

    /**
     * Bounded tag scan for what MediaStore cannot tell us, read from the
     * file with [MediaMetadataRetriever] in a single open per file:
     *  - ALBUMARTIST, but only for tracks whose album name is shared by more
     *    than one track artist ([LibraryGrouping.ambiguousAlbumNames]) - the
     *    only case where album grouping needs it (scanned first);
     *  - genre, for tracks MediaStore has no genre membership for.
     * At most [MAX_TAG_SCANS] files per pass; every result (including "tag
     * absent") is remembered so a file is read once. The list is already
     * published before this runs; leftovers are picked up on the next pass.
     */
    private suspend fun enrichFromTags() {
        val current = _tracks.value
        val ambiguous = LibraryGrouping.ambiguousAlbumNames(current)
        val pending = current
            .asSequence()
            .filter { it.source == TrackSource.LOCAL && !tagCache.containsKey(it.id) }
            .filter { it.genre == Track.UNKNOWN || it.album.lowercase() in ambiguous }
            .sortedByDescending { it.album.lowercase() in ambiguous }
            .take(MAX_TAG_SCANS)
            .toList()
        if (pending.isEmpty()) return

        var found = false
        for (track in pending) {
            currentCoroutineContext().ensureActive()
            val info = readTags(track)
            tagCache[track.id] = info
            if (info.genre.isNotEmpty() || info.albumArtist.isNotEmpty()) found = true
        }
        if (found) {
            // Atomic: never overwrite a newer list a concurrent reload just published.
            _tracks.update { list -> list.map { it.withTags() } }
        }
    }

    /** Reads via the track's content URI so it also works under scoped storage. */
    private fun readTags(track: Track): TagInfo {
        val mediaId = track.id.removePrefix("local:").toLongOrNull() ?: return TagInfo.NONE
        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            TagInfo(
                genre = retriever.cleanTag(MediaMetadataRetriever.METADATA_KEY_GENRE),
                albumArtist = retriever.cleanTag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
            )
        } catch (_: Exception) {
            TagInfo.NONE // unreadable/unsupported file: remembered, never retried
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun MediaMetadataRetriever.cleanTag(key: Int): String =
        extractMetadata(key)?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
            ?: ""

    private fun Track.withTags(): Track {
        val info = tagCache[id] ?: return this
        return copy(
            genre = if (genre == Track.UNKNOWN && info.genre.isNotEmpty()) info.genre else genre,
            albumArtist = albumArtist ?: info.albumArtist.takeIf { it.isNotEmpty() },
        )
    }

    /** Tag values read from a file; "" means the tag is absent. */
    private data class TagInfo(val genre: String, val albumArtist: String) {
        companion object { val NONE = TagInfo("", "") }
    }

    suspend fun loadTracks(): List<Track> = withContext(Dispatchers.IO) {
        if (!MediaPermissions.hasPermission(appContext)) return@withContext emptyList()

        val genreByAudioId = queryGenreMembership()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATA,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 0"
        val tracks = mutableListOf<Track>()
        appContext.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            MediaStore.Audio.Media.TITLE + " ASC",
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
            val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val mediaId = cursor.getLong(idCol)
                val albumId = cursor.getLong(albumIdCol)
                tracks += Track.local(
                    mediaId = mediaId,
                    title = cursor.getString(titleCol),
                    artist = cursor.getString(artistCol),
                    album = cursor.getString(albumCol),
                    albumId = albumId,
                    genre = genreByAudioId[mediaId],
                    durationMs = cursor.getLong(durationCol),
                    year = cursor.getInt(yearCol).takeIf { it > 0 },
                    artworkUri = albumArtworkUri(albumId),
                    localPath = cursor.getString(dataCol),
                )
            }
        }
        // Reapply tag-scanned values so later reloads don't regress them.
        tracks.map { it.withTags() }
    }

    /**
     * Genre is not a MediaStore.Audio column. The genre list itself is
     * small, so query each genre's member audio ids (a few dozen bounded
     * queries) instead of one query per song.
     */
    private fun queryGenreMembership(): Map<Long, String> {
        val result = mutableMapOf<Long, String>()
        runCatching {
            val genresUri = MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
            appContext.contentResolver.query(
                genresUri,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null, null, null,
            )?.use { genres ->
                val idCol = genres.getColumnIndexOrThrow(MediaStore.Audio.Genres._ID)
                val nameCol = genres.getColumnIndexOrThrow(MediaStore.Audio.Genres.NAME)
                val genreIds = mutableListOf<Pair<Long, String>>()
                while (genres.moveToNext()) {
                    genreIds += genres.getLong(idCol) to (genres.getString(nameCol) ?: continue)
                }
                for ((genreId, genreName) in genreIds) {
                    val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                    runCatching {
                        appContext.contentResolver.query(
                            membersUri,
                            arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                            null, null, null,
                        )?.use { members ->
                            val audioCol = members.getColumnIndexOrThrow(MediaStore.Audio.Genres.Members.AUDIO_ID)
                            while (members.moveToNext()) {
                                result.putIfAbsent(members.getLong(audioCol), genreName)
                            }
                        }
                    }
                }
            }
        }
        return result
    }

    companion object {
        /** Upper bound of files tag-scanned per library refresh pass. */
        private const val MAX_TAG_SCANS = 300

        fun albumArtworkUri(albumId: Long): String? =
            if (albumId > 0) "content://media/external/audio/albumart/$albumId" else null
    }
}
