package com.ferik.music.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferik.music.domain.Track
import kotlinx.coroutines.launch

/** One song row: 56dp artwork, title + artist/album, duration. Min 48dp targets. */
@Composable
fun TrackRow(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            ArtworkImage(
                artworkUri = track.artworkUri,
                modifier = Modifier.size(56.dp),
                contentDescription = track.album,
            )
        },
        headlineContent = {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" • "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
            )
        },
        trailingContent = {
            if (track.durationMs > 0) {
                Text(
                    formatDuration(track.durationMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

/**
 * A song list with an optional slideable A–Z index bar overlaid on the
 * right ([showIndexBar] computes the index from track titles).
 */
@Composable
fun TrackList(
    tracks: List<Track>,
    onPlay: (track: Track, queue: List<Track>) -> Unit,
    modifier: Modifier = Modifier,
    showIndexBar: Boolean = false,
    listState: LazyListState = rememberLazyListState(),
    header: @Composable (() -> Unit)? = null,
) {
    val indexMap = if (showIndexBar) {
        remember(tracks) { AlphabeticalIndex.build(tracks.map { it.title }) }
    } else {
        emptyMap()
    }
    val scope = rememberCoroutineScope()
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(end = if (showIndexBar) 34.dp else 0.dp),
        ) {
            if (header != null) {
                item { header() }
            }
            items(tracks, key = { it.id }) { track ->
                TrackRow(track = track, onClick = { onPlay(track, tracks) })
            }
        }
        if (showIndexBar && tracks.isNotEmpty()) {
            AlphabeticIndexBar(
                indexMap = indexMap,
                onLetterSelected = { listIndex, _ ->
                    // Map track index to LazyColumn item index (account for header).
                    val target = if (header != null) listIndex + 1 else listIndex
                    val maxIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                    scope.launch { listState.scrollToItem(target.coerceIn(0, maxIndex)) }
                },
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterEnd),
            )
        }
    }
}
