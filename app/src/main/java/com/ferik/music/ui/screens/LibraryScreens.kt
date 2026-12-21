package com.ferik.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferik.music.domain.AlbumSummary
import com.ferik.music.domain.ArtistSummary
import com.ferik.music.domain.GenreSummary
import com.ferik.music.domain.LibraryGrouping
import com.ferik.music.domain.Track
import com.ferik.music.ui.components.AlphabeticIndexBar
import com.ferik.music.ui.components.AlphabeticalIndex
import com.ferik.music.ui.components.ArtworkImage
import com.ferik.music.ui.components.songCountLabel
import com.ferik.music.ui.components.TrackList
import kotlinx.coroutines.launch

@Composable
fun PermissionRationale(onRequestPermission: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Filled.LibraryMusic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(64.dp),
        )
        Text(
            "Ferik Music needs access to the music on this device to show your songs.",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(top = 16.dp, bottom = 20.dp),
        )
        Button(onClick = onRequestPermission) {
            Text("Allow music access")
        }
    }
}

@Composable
fun EmptyLibraryText(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            "No songs found on this device yet.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(24.dp),
        )
    }
}

@Composable
fun SongsScreen(
    tracks: List<Track>,
    isLoading: Boolean,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPlay: (track: Track, queue: List<Track>) -> Unit,
    modifier: Modifier = Modifier,
    /** Hoisted by the host so the scroll position survives opening a detail screen. */
    listState: LazyListState = rememberLazyListState(),
) {
    when {
        !hasPermission -> PermissionRationale(onRequestPermission, modifier)
        isLoading && tracks.isEmpty() -> Box(modifier.fillMaxSize(), Alignment.Center) {
            CircularProgressIndicator()
        }
        tracks.isEmpty() -> EmptyLibraryText(modifier)
        else -> TrackList(
            tracks = tracks,
            onPlay = onPlay,
            modifier = modifier,
            showIndexBar = true,
            listState = listState,
        )
    }
}

/** Artist / genre browse list with A–Z index bar (shared shape). */
@Composable
private fun SummaryIndexedList(
    titles: List<String>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    row: @Composable (index: Int) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val indexMap = remember(titles) { AlphabeticalIndex.build(titles) }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(end = 34.dp),
        ) {
            items(titles.size) { row(it) }
        }
        if (titles.isNotEmpty()) {
            AlphabeticIndexBar(
                indexMap = indexMap,
                onLetterSelected = { listIndex, _ ->
                    val maxIndex = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                    scope.launch { listState.scrollToItem(listIndex.coerceIn(0, maxIndex)) }
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
fun ArtistsScreen(
    tracks: List<Track>,
    onArtistClick: (artist: String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val artists = remember(tracks) { LibraryGrouping.artists(tracks) }
    SummaryIndexedList(titles = artists.map { it.name }, listState = listState, modifier = modifier) { index ->
        val artist: ArtistSummary = artists[index]
        ListItem(
            modifier = Modifier.clickable { onArtistClick(artist.name) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                ArtworkImage(artist.artworkUri, Modifier.size(56.dp), contentDescription = artist.name)
            },
            headlineContent = { Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Text(songCountLabel(artist.trackCount), style = MaterialTheme.typography.bodySmall)
            },
        )
    }
}

@Composable
fun GenresScreen(
    tracks: List<Track>,
    onGenreClick: (genre: String) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val genres = remember(tracks) { LibraryGrouping.genres(tracks) }
    SummaryIndexedList(titles = genres.map { it.name }, listState = listState, modifier = modifier) { index ->
        val genre: GenreSummary = genres[index]
        ListItem(
            modifier = Modifier.clickable { onGenreClick(genre.name) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            headlineContent = { Text(genre.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Text(songCountLabel(genre.trackCount), style = MaterialTheme.typography.bodySmall)
            },
        )
    }
}

/** Simple indexed album list (the Albums tab adds the coverflow above it). */
@Composable
fun AlbumsList(
    tracks: List<Track>,
    onAlbumClick: (album: AlbumSummary) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val albums = remember(tracks) { LibraryGrouping.albums(tracks) }
    SummaryIndexedList(titles = albums.map { it.album }, listState = listState, modifier = modifier) { index ->
        val album: AlbumSummary = albums[index]
        ListItem(
            modifier = Modifier.clickable { onAlbumClick(album) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                ArtworkImage(album.artworkUri, Modifier.size(56.dp), contentDescription = album.album)
            },
            headlineContent = { Text(album.album, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingContent = {
                Text(
                    listOf(album.artist, songCountLabel(album.trackCount)).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            },
        )
    }
}

/** Generic detail screen: play-all header + track list (artist/album/genre/stream). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackListScreen(
    title: String,
    subtitle: String?,
    tracks: List<Track>,
    artworkUri: String?,
    onPlay: (track: Track, queue: List<Track>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        if (tracks.isNotEmpty()) {
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ArtworkImage(artworkUri, Modifier.size(96.dp), corner = 16.dp, contentDescription = title)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        songCountLabel(tracks.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Button(
                onClick = { onPlay(tracks.first(), tracks) },
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text("Play all")
            }
        }
        TrackList(tracks = tracks, onPlay = onPlay, modifier = Modifier.weight(1f))
    }
}
