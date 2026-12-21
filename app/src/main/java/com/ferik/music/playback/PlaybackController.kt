package com.ferik.music.playback

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.ferik.music.data.streaming.StreamResolution
import com.ferik.music.domain.Track
import com.ferik.music.domain.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.ostrichbat2k.usbdac.streaming.RoutingAudioSink
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** A stream URL could not be resolved (offline, timeout, upstream change). Never retried by the player. */
class StreamUnavailableException(cause: Throwable?) :
    IOException("Could not load stream. Check your connection and try again.", cause)

/**
 * ExoPlayer retries failed loads several times with backoff while staying in
 * "buffering". When the stream lookup itself failed we want the error right
 * away so the player can report it and skip on.
 */
private object NoRetryForUnresolvableStreams : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (loadErrorInfo.exception is StreamUnavailableException) C.TIME_UNSET
        else super.getRetryDelayMsFor(loadErrorInfo)
}

data class PlaybackUiState(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null,
) {
    val currentTrack: Track? get() = queue.getOrNull(currentIndex)
}

/**
 * Owns the single ExoPlayer (created lazily on first play), the unified
 * local+stream queue, shuffle/repeat, audio focus and error skipping.
 * Stream tracks carry a `ferikstream://` placeholder URI that a
 * [ResolvingDataSource] turns into a real googlevideo URL at open time.
 */
class PlaybackController(
    context: Context,
    private val resolveStream: suspend (videoId: String) -> Result<StreamResolution>,
    private val usbManagerProvider: () -> org.ostrichbat2k.usbdac.UsbAudioManager,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val urlCache = ConcurrentHashMap<String, StreamResolution>()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    /** Invoked on the first play of the process (UI uses it to ask for the notification permission). */
    var onFirstPlay: (() -> Unit)? = null
    private var firstPlayFired = false

    @Volatile
    private var player: ExoPlayer? = null

    private companion object {
        /**
         * Float PCM output hard-crashes the stock Android 8.0 software decoder
         * (native SIGSEGV in libstagefright `DataConverter::convert`, hit when
         * skipping between tracks). Verified on API 26; newer releases are
         * unverified, so keep it off below Android 10 and re-check on the DAP.
         */
        val FLOAT_OUTPUT_SUPPORTED = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
    }

    private var tickerJob: Job? = null
    private var consecutiveErrors = 0

    @Synchronized
    fun getOrCreatePlayer(): ExoPlayer {
        player?.let { return it }
        val fallbackSink = DefaultAudioSink.Builder(appContext)
            .setEnableFloatOutput(FLOAT_OUTPUT_SUPPORTED)
            .build()
        val routingSink = RoutingAudioSink(usbManagerProvider(), fallbackSink)
        // Media3 1.11 removed ExoPlayer.Builder.setAudioSink: inject the
        // routing sink through the renderers factory instead.
        val renderersFactory = object : DefaultRenderersFactory(appContext) {
            override fun buildAudioRenderers(
                context: Context,
                mode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableFloatOutput: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: java.util.ArrayList<Renderer>,
            ) {
                super.buildAudioRenderers(
                    context, mode, mediaCodecSelector, enableFloatOutput,
                    routingSink, eventHandler, eventListener, out,
                )
            }
        }.setEnableAudioFloatOutput(FLOAT_OUTPUT_SUPPORTED)
        val created = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(
                ProgressiveMediaSource.Factory(streamDataSourceFactory())
                    .setLoadErrorHandlingPolicy(NoRetryForUnresolvableStreams),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true, // handle audio focus (pause on loss)
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        created.addListener(PlayerListener())
        player = created
        return created
    }

    @Synchronized
    fun releasePlayer() {
        player?.release()
        player = null
        tickerJob?.cancel()
    }

    fun shutdown() {
        releasePlayer()
        scope.cancel()
    }

    fun playTracks(tracks: List<Track>, startTrack: Track) {
        if (tracks.isEmpty()) return
        if (!firstPlayFired) {
            firstPlayFired = true
            onFirstPlay?.invoke()
        }
        val player = getOrCreatePlayer()
        // Start the media-session service so its session is published and the
        // system media notification appears (background playback controls).
        runCatching {
            ContextCompat.startForegroundService(appContext, Intent(appContext, PlaybackService::class.java))
        }
        val startIndex = tracks.indexOfFirst { it.id == startTrack.id }.let { if (it < 0) 0 else it }
        _state.update {
            it.copy(queue = tracks, currentIndex = startIndex, errorMessage = null)
        }
        consecutiveErrors = 0
        // Shuffle/repeat chosen before the player existed must still apply.
        player.shuffleModeEnabled = _state.value.shuffleEnabled
        player.repeatMode = _state.value.repeatMode.toPlayerMode()
        player.setMediaItems(tracks.map { mediaItemFor(it) }, startIndex, C.TIME_UNSET)
        player.prepare()
        player.play()
        syncFromPlayer()
    }

    fun togglePlayPause() {
        val player = player ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            // After a failed load the player is idle: Play retries the current item.
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun next() {
        player?.seekToNext()
    }

    fun previous() {
        val player = player ?: return
        if (QueuePolicy.previousRestartsTrack(player.currentPosition)) player.seekTo(0) else player.seekToPrevious()
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs.coerceAtLeast(0))
        _state.update { it.copy(positionMs = positionMs) }
    }

    fun setShuffle(enabled: Boolean) {
        player?.setShuffleModeEnabled(enabled)
        _state.update { it.copy(shuffleEnabled = enabled) }
    }

    fun cycleRepeat(): RepeatMode {
        val next = _state.value.repeatMode.next()
        setRepeatMode(next)
        return next
    }

    fun setRepeatMode(mode: RepeatMode) {
        player?.repeatMode = mode.toPlayerMode()
        _state.update { it.copy(repeatMode = mode) }
    }

    fun clearError() = _state.update { it.copy(errorMessage = null) }

    fun durationMs(): Long {
        val player = player ?: return _state.value.currentTrack?.durationMs ?: 0
        val duration = player.duration
        return if (duration == C.TIME_UNSET || duration <= 0) {
            _state.value.currentTrack?.durationMs ?: 0
        } else duration
    }

    // -- internals ---------------------------------------------------------

    private fun mediaItemFor(track: Track): MediaItem {
        val uri = when (track.source) {
            TrackSource.LOCAL -> track.localPath?.let { File(it).toUri() }
                ?: Uri.parse("content://media/external/audio/media/${track.id.removePrefix("local:")}")
            TrackSource.STREAM -> Uri.parse("ferikstream://${track.streamVideoId}")
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setDurationMs(if (track.durationMs > 0) track.durationMs else C.TIME_UNSET)
            .apply {
                track.artworkUri?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun streamDataSourceFactory(): DataSource.Factory {
        // OkHttp (HTTP/2) is required for googlevideo URLs: plain
        // HttpURLConnection requests get HTTP 403 from current YouTube.
        // Shares the single app-wide OkHttp client (design Decision 8);
        // OkHttp follows cross-protocol redirects by default.
        val httpFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(
            com.ferik.music.data.lyrics.LrcLibClient.sharedClient
        ).setUserAgent("FerikMusic/0.1.0 (Android)")
        // DefaultDataSource dispatches file/content/http schemes to the
        // right handler; ResolvingDataSource only rewrites stream URIs.
        val upstreamFactory = androidx.media3.datasource.DefaultDataSource.Factory(appContext, httpFactory)
        return ResolvingDataSource.Factory(upstreamFactory) { spec ->
            val uri = spec.uri
            if (uri.scheme == "ferikstream") {
                val videoId = uri.host ?: throw IOException("Could not load stream.")
                val url = resolveStreamUrlBlocking(videoId)
                spec.withUri(Uri.parse(url))
            } else {
                spec
            }
        }
    }

    private fun resolveStreamUrlBlocking(videoId: String): String {
        val cached = urlCache[videoId]
        if (cached != null && cached.expiresAtMs - 30_000 > System.currentTimeMillis()) {
            return cached.url
        }
        val resolution = runBlocking(Dispatchers.IO) { resolveStream(videoId) }
            .getOrElse { throw StreamUnavailableException(it) }
        urlCache[videoId] = resolution
        return resolution.url
    }

    private fun syncFromPlayer() {
        val player = player ?: return
        _state.update { state ->
            state.copy(
                currentIndex = player.currentMediaItemIndex.takeIf { it >= 0 } ?: state.currentIndex,
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0),
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(250)
                val player = player ?: break
                _state.update { it.copy(positionMs = player.currentPosition.coerceAtLeast(0)) }
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private inner class PlayerListener : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) consecutiveErrors = 0
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    isPlaying = player?.isPlaying == true,
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startTicker() else stopTicker()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromPlayer()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = RepeatMode.fromPlayerMode(repeatMode)) }
        }

        override fun onShuffleModeEnabledChanged(shuffleEnabled: Boolean) {
            _state.update { it.copy(shuffleEnabled = shuffleEnabled) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val current = _state.value.currentTrack
            val message = if (current?.source == TrackSource.STREAM) {
                "Could not load stream. Check your connection and try again."
            } else {
                "Could not play ${current?.title ?: "this track"}."
            }
            consecutiveErrors++
            val player = player ?: return
            // hasNextMediaItem respects shuffle order and repeat-all wrap-around.
            if (QueuePolicy.shouldSkipAfterError(
                    player.hasNextMediaItem(), consecutiveErrors, _state.value.queue.size,
                    streamUnreachable = generateSequence<Throwable>(error) { it.cause }
                        .any { it is StreamUnavailableException },
                )
            ) {
                _state.update { it.copy(errorMessage = message) }
                player.seekToNext()
                player.prepare()
                player.play()
            } else {
                _state.update { it.copy(errorMessage = message, isPlaying = false) }
                player.pause()
            }
        }
    }
}
