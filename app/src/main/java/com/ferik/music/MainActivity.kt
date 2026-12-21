package com.ferik.music

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ferik.music.playback.PlaybackService
import com.ferik.music.ui.FerikMusicApp
import com.ferik.music.ui.theme.FerikMusicTheme
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as FerikApplication).container

        // Connect a MediaController to the playback service session only once
        // something is queued: binding the service creates the ExoPlayer and
        // publishes a media session, which must not happen at cold start
        // (design Decision 2: the player is created lazily on first play).
        // The controller is also what makes Media3 show the media notification
        // and call startForeground for the service started by playTracks().
        lifecycleScope.launch {
            container.playback.state.first { it.queue.isNotEmpty() }
            connectController(container)
        }

        setContent {
            val themeMode by container.prefs.themeMode.collectAsState()
            FerikMusicTheme(mode = themeMode) {
                FerikMusicApp(container)
            }
        }
    }

    private fun connectController(container: com.ferik.music.di.AppContainer) {
        if (controllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        controllerFuture = future
        future.addListener(
            { container.mediaController = future.get() },
            ContextCompat.getMainExecutor(this),
        )
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onDestroy()
    }
}
