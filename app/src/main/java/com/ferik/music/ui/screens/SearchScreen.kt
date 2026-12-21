package com.ferik.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferik.music.data.streaming.StreamingRepository
import com.ferik.music.domain.Track
import com.ferik.music.ui.components.ArtworkImage
import com.ferik.music.ui.components.TrackRow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Local instant results plus signed-out YouTube Music search (songs,
 * albums, artists). Tapping a streamed album/artist loads its tracks and
 * hands them to the shared detail screen via [onOpenDetail].
 */
@Composable
fun SearchScreen(
    localTracks: List<Track>,
    streaming: StreamingRepository,
    onPlay: (track: Track, queue: List<Track>) -> Unit,
    onOpenDetail: (title: String, subtitle: String?, tracks: List<Track>, artworkUri: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var ytSongs by remember { mutableStateOf<List<Track>>(emptyList()) }
    var ytAlbums by remember { mutableStateOf<List<Track>>(emptyList()) }
    var ytArtists by remember { mutableStateOf<List<Track>>(emptyList()) }
    val scope = rememberCoroutineScope()

    fun runYoutubeSearch() {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || isSearching) return
        isSearching = true
        error = null
        scope.launch {
            // Concurrent: a dead network costs one timeout, not three in a row.
            val (songs, albums, artists) = coroutineScope {
                val songsCall = async { streaming.searchSongs(trimmed) }
                val albumsCall = async { streaming.searchAlbums(trimmed) }
                val artistsCall = async { streaming.searchArtists(trimmed) }
                Triple(songsCall.await(), albumsCall.await(), artistsCall.await())
            }
            ytSongs = songs.getOrElse { emptyList() }
            ytAlbums = albums.getOrElse { emptyList() }
            ytArtists = artists.getOrElse { emptyList() }
            error = songs.exceptionOrNull()?.let {
                "Could not search YouTube Music. Check your connection and try again."
            }
            isSearching = false
        }
    }

    val localResults = remember(query, localTracks) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else localTracks.filter {
            it.title.lowercase().contains(q) || it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }.take(20)
    }

    LazyColumn(modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search songs, artists, albums") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { runYoutubeSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                )
                Row(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { runYoutubeSearch() },
                        enabled = query.isNotBlank() && !isSearching,
                    ) {
                        Text("Search YouTube Music")
                    }
                    if (isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(start = 16.dp)
                                .size(20.dp),
                        )
                    }
                }
                error?.let { message ->
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        if (localResults.isNotEmpty()) {
            item { SectionHeader("On this device") }
            items(localResults, key = { it.id }) { track ->
                TrackRow(track = track, onClick = { onPlay(track, localResults) })
            }
        }

        if (ytSongs.isNotEmpty()) {
            item { SectionHeader("Songs — YouTube Music") }
            items(ytSongs, key = { it.id }) { track ->
                TrackRow(track = track, onClick = { onPlay(track, ytSongs) })
            }
        }

        if (ytAlbums.isNotEmpty()) {
            item { SectionHeader("Albums — YouTube Music") }
            items(ytAlbums, key = { it.id }) { album ->
                ListItem(
                    modifier = Modifier.clickable {
                        scope.launch {
                            streaming.albumTracks(album.browseId ?: return@launch)
                                .onSuccess { tracks ->
                                    if (tracks.isNotEmpty()) {
                                        onOpenDetail(album.title, album.artist, tracks, album.artworkUri)
                                    }
                                }
                        }
                    },
                    leadingContent = {
                        ArtworkImage(album.artworkUri, Modifier.size(56.dp), contentDescription = album.title)
                    },
                    headlineContent = { Text(album.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        Text(
                            listOfNotNull(album.artist, album.year?.toString()).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                        )
                    },
                    trailingContent = { Icon(Icons.Filled.Album, contentDescription = null) },
                )
            }
        }

        if (ytArtists.isNotEmpty()) {
            item { SectionHeader("Artists — YouTube Music") }
            items(ytArtists, key = { it.id }) { artist ->
                ListItem(
                    modifier = Modifier.clickable {
                        scope.launch {
                            streaming.artistTracks(artist.browseId ?: return@launch)
                                .onSuccess { tracks ->
                                    if (tracks.isNotEmpty()) {
                                        onOpenDetail(artist.title, null, tracks, artist.artworkUri)
                                    }
                                }
                        }
                    },
                    leadingContent = {
                        ArtworkImage(artist.artworkUri, Modifier.size(56.dp), contentDescription = artist.title)
                    },
                    headlineContent = { Text(artist.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = { Icon(Icons.Filled.Mic, contentDescription = null) },
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}
