package com.ferik.music.ui.screens

import android.content.ContentResolver
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferik.music.playback.PlaybackUiState
import com.ferik.music.playback.RepeatMode
import com.ferik.music.ui.components.ArtworkImage
import com.ferik.music.ui.components.formatDuration
import com.ferik.music.ui.theme.ArtworkColorExtractor
import com.ferik.music.ui.theme.ArtworkPalette

@Composable
fun PlayerScreen(
    state: PlaybackUiState,
    durationMs: Long,
    darkTheme: Boolean,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleToggle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenOutput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resolver = LocalContext.current.contentResolver
    val track = state.currentTrack
    var seed by remember(track?.id) { mutableStateOf<Color?>(null) }
    LaunchedEffect(track?.id, track?.artworkUri) {
        seed = track?.artworkUri?.let { ArtworkColorExtractor.seedFromArtworkUri(resolver, it) }
    }
    val scheme = remember(seed, darkTheme) {
        seed?.let { ArtworkPalette.schemeForSeed(it, darkTheme) }
    }

    if (track == null) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing playing", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }

    if (scheme != null) {
        MaterialTheme(colorScheme = scheme) {
            PlayerBody(state, durationMs, onTogglePlayPause, onNext, onPrevious, onSeek, onShuffleToggle, onCycleRepeat, onOpenLyrics, onOpenOutput, modifier)
        }
    } else {
        PlayerBody(state, durationMs, onTogglePlayPause, onNext, onPrevious, onSeek, onShuffleToggle, onCycleRepeat, onOpenLyrics, onOpenOutput, modifier)
    }
}

@Composable
private fun PlayerBody(
    state: PlaybackUiState,
    durationMs: Long,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleToggle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenOutput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack ?: return
    var scrubbing by remember(track.id) { mutableStateOf<Float?>(null) }
    val shownPosition = scrubbing?.toLong() ?: state.positionMs

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ArtworkImage(
                artworkUri = track.artworkUri,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .size(280.dp),
                corner = 28.dp,
                contentDescription = track.album,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                track.title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "${state.currentIndex + 1} of ${state.queue.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            Slider(
                value = shownPosition.toFloat(),
                onValueChange = { scrubbing = it },
                onValueChangeFinished = {
                    scrubbing?.let { onSeek(it.toLong()) }
                    scrubbing = null
                },
                valueRange = 0f..durationMs.coerceAtLeast(1).toFloat(),
                enabled = durationMs > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatDuration(shownPosition), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(durationMs), style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onShuffleToggle, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = if (state.shuffleEnabled) "Shuffle on" else "Shuffle off",
                        tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous track")
                }
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(64.dp),
                ) {
                    if (state.isBuffering && !state.isPlaying) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    } else {
                        Icon(
                            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next track")
                }
                IconButton(onClick = onCycleRepeat, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = when (state.repeatMode) {
                            RepeatMode.OFF -> "Repeat off"
                            RepeatMode.ALL -> "Repeat all"
                            RepeatMode.ONE -> "Repeat one"
                        },
                        tint = if (state.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.padding(top = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onOpenLyrics) {
                    Icon(Icons.Filled.Lyrics, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Lyrics")
                }
                OutlinedButton(onClick = onOpenOutput) {
                    Icon(Icons.Filled.Headphones, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Audio output")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
