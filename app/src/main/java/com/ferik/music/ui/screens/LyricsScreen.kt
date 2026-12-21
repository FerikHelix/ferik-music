package com.ferik.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ferik.music.data.lyrics.LyricsRepository
import com.ferik.music.data.lyrics.LyricsState
import com.ferik.music.domain.Track
import com.ferik.music.lyrics.LrcParser

@Composable
fun LyricsScreen(
    track: Track?,
    positionMs: Long,
    repository: LyricsRepository,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (track == null) {
        CenteredMessage("Nothing playing", modifier)
        return
    }
    val state by produceState<LyricsState>(LyricsState.Loading, track.id) {
        value = repository.resolve(track)
    }
    Column(modifier.fillMaxSize()) {
        Text(
            track.title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )
        when (val current = state) {
            LyricsState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                CircularProgressIndicator()
            }
            LyricsState.NotFound -> CenteredMessage("No lyrics found for this track.")
            LyricsState.Instrumental -> CenteredMessage("Instrumental — no lyrics.")
            is LyricsState.Found -> {
                if (current.isSynced) {
                    SyncedLyrics(
                        lines = current.lines,
                        positionMs = positionMs,
                        onSeek = onSeek,
                    )
                } else {
                    val plain = current.lines.joinToString("\n") { it.text }
                    Text(
                        plain,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<com.ferik.music.lyrics.LyricLine>,
    positionMs: Long,
    onSeek: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val currentIndex = LrcParser.currentLineIndex(lines, positionMs)
    LaunchedEffect(currentIndex) {
        if (currentIndex >= 0) {
            // Keep the current line about a third of the way down, not glued to the top.
            val offset = -(listState.layoutInfo.viewportSize.height / 3)
            listState.animateScrollToItem(currentIndex, scrollOffset = offset)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "${line.timeMs}-$index" }) { index, line ->
            val isCurrent = index == currentIndex
            Text(
                line.text.ifBlank { " " },
                style = if (isCurrent) MaterialTheme.typography.titleLarge
                else MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = line.timeMs != null) {
                        line.timeMs?.let(onSeek)
                    }
                    .padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun CenteredMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
    }
}
