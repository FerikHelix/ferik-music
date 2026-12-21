package com.ferik.music.di

import android.content.Context
import com.ferik.music.data.PrefsRepository
import com.ferik.music.data.lyrics.LyricsRepository
import com.ferik.music.data.local.MediaStoreRepository
import com.ferik.music.data.streaming.StreamingRepository
import com.ferik.music.playback.PlaybackController
import com.ferik.music.usb.UsbDacController

/** Manual wiring (no DI framework — size/startup budget, design Decision 1). */
class AppContainer(context: Context) {
    val prefs = PrefsRepository(context)
    val library = MediaStoreRepository(context)
    val lyrics = LyricsRepository(context)
    val usb = UsbDacController(context, prefs)

    /** Unauthenticated YouTube Music client (vendored InnerTune innertube). */
    val streaming: StreamingRepository = com.ferik.music.data.streaming.InnertubeStreamingRepository(
        isOnline = { com.ferik.music.data.streaming.isNetworkAvailable(context) },
    )

    /** Connected by MainActivity; kept alive so the service session stays published. */
    var mediaController: androidx.media3.session.MediaController? = null

    val playback = PlaybackController(
        context = context,
        resolveStream = { videoId -> streaming.resolveStream(videoId) },
        usbManagerProvider = { usb.manager },
    )
}
