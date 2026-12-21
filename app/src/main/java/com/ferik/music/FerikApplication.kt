package com.ferik.music

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.ferik.music.data.local.AlbumArtFetcher
import com.ferik.music.di.AppContainer

/** Process-wide container so the Activity and the playback service share one player. */
class FerikApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }

    /** Adds the embedded-picture fallback for album artwork (design Decision 4). */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(AlbumArtFetcher.Factory()) }
            .build()
}
