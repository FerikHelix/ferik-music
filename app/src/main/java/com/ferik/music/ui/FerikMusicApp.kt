package com.ferik.music.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ferik.music.data.local.MediaPermissions
import com.ferik.music.di.AppContainer
import com.ferik.music.domain.AlbumSummary
import com.ferik.music.domain.LibraryGrouping
import com.ferik.music.domain.Track
import com.ferik.music.ui.screens.AlbumsList
import com.ferik.music.ui.screens.ArtistsScreen
import com.ferik.music.ui.screens.GenresScreen
import com.ferik.music.ui.screens.PermissionRationale
import com.ferik.music.ui.screens.SettingsScreen
import com.ferik.music.ui.screens.SongsScreen
import com.ferik.music.ui.screens.TrackListScreen

enum class Tab(val label: String, val icon: ImageVector) {
    SONGS("Songs", Icons.Filled.LibraryMusic),
    ALBUMS("Albums", Icons.Filled.Album),
    ARTISTS("Artists", Icons.Filled.Mic),
    GENRES("Genres", Icons.Filled.Label),
}

sealed interface Screen {
    val title: String

    data class Detail(
        override val title: String,
        val subtitle: String?,
        val tracks: List<Track>,
        val artworkUri: String?,
    ) : Screen

    data object Search : Screen { override val title = "Search" }
    data object Player : Screen { override val title = "Now Playing" }
    data object Lyrics : Screen { override val title = "Lyrics" }
    data object Output : Screen { override val title = "Audio output" }
    data object Settings : Screen { override val title = "Settings" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FerikMusicApp(container: AppContainer) {
    val context = LocalContext.current
    val tracks by container.library.tracks.collectAsState()
    val isLoading by container.library.isLoading.collectAsState()
    val themeMode by container.prefs.themeMode.collectAsState()
    val playbackState by container.playback.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Tells the system (and `am start -W` / logcat "Fully drawn") when the
    // library is actually browsable: the cold-start metric the spec measures.
    LaunchedEffect(tracks.isNotEmpty(), isLoading) {
        if (tracks.isNotEmpty() && !isLoading) {
            (context as? androidx.activity.ComponentActivity)?.reportFullyDrawn()
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* denial only hides the media notification actions, playback still works */ }
    LaunchedEffect(Unit) {
        container.playback.onFirstPlay = {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!granted) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    LaunchedEffect(playbackState.errorMessage) {
        playbackState.errorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            container.playback.clearError()
        }
    }

    var hasPermission by remember { mutableStateOf(MediaPermissions.hasPermission(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) container.library.start()
    }
    LaunchedEffect(Unit) {
        if (MediaPermissions.hasPermission(context)) {
            hasPermission = true
            container.library.start()
        } else {
            permissionLauncher.launch(MediaPermissions.required())
        }
    }

    // Scroll state is hoisted here (not inside each tab screen) so opening a
    // detail screen and pressing Back returns to the same place in the list.
    val songsListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val genresListState = rememberLazyListState()
    val albumsListState = rememberLazyListState()
    var coverflowPage by rememberSaveable { mutableIntStateOf(0) }

    var tab by rememberSaveable { mutableStateOf(Tab.SONGS) }
    var stack by remember { mutableStateOf<List<Screen>>(emptyList()) }
    val current = stack.lastOrNull()

    fun push(screen: Screen) { stack = stack + screen }
    fun pop() { stack = stack.dropLast(1) }
    fun goTab(newTab: Tab) { tab = newTab; stack = emptyList() }

    BackHandler(enabled = current != null) { pop() }

    val onPlay: (Track, List<Track>) -> Unit = { track, queue ->
        container.playback.playTracks(queue, track)
        if (current !is Screen.Player) push(Screen.Player)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (current == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { push(Screen.Search) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Search songs and YouTube Music",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                    IconButton(onClick = { push(Screen.Settings) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            } else {
                TopAppBar(
                    title = { Text(current.title, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = ::pop) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            }
        },
        bottomBar = {
            Column {
                if (playbackState.currentTrack != null &&
                    current !is Screen.Player && current !is Screen.Lyrics
                ) {
                    com.ferik.music.ui.components.MiniPlayer(
                        state = playbackState,
                        onTogglePlayPause = container.playback::togglePlayPause,
                        onNext = container.playback::next,
                        onClick = { push(Screen.Player) },
                    )
                }
                if (current == null) {
                    NavigationBar {
                        Tab.entries.forEach { destination ->
                            NavigationBarItem(
                                selected = tab == destination,
                                onClick = { goTab(destination) },
                                icon = { Icon(destination.icon, contentDescription = destination.label) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (val screen = current) {
                null -> {
                    if (!hasPermission) {
                        PermissionRationale(onRequestPermission = {
                            permissionLauncher.launch(MediaPermissions.required())
                        })
                    } else {
                        when (tab) {
                            Tab.SONGS -> SongsScreen(
                                tracks = tracks,
                                isLoading = isLoading,
                                hasPermission = hasPermission,
                                onRequestPermission = {
                                    permissionLauncher.launch(MediaPermissions.required())
                                },
                                onPlay = onPlay,
                                listState = songsListState,
                            )
                            Tab.ALBUMS -> com.ferik.music.ui.screens.AlbumsScreen(
                                tracks = tracks,
                                listState = albumsListState,
                                coverflowPage = coverflowPage,
                                onCoverflowPageChange = { coverflowPage = it },
                                onAlbumClick = { album: AlbumSummary ->
                                    push(
                                        Screen.Detail(
                                            title = album.album,
                                            subtitle = album.artist,
                                            tracks = LibraryGrouping.tracksByAlbum(tracks, album.key),
                                            artworkUri = album.artworkUri,
                                        )
                                    )
                                },
                            )
                            Tab.ARTISTS -> ArtistsScreen(
                                tracks = tracks,
                                listState = artistsListState,
                                onArtistClick = { artist ->
                                    push(
                                        Screen.Detail(
                                            title = artist,
                                            subtitle = null,
                                            tracks = LibraryGrouping.tracksByArtist(tracks, artist),
                                            artworkUri = LibraryGrouping.artists(tracks)
                                                .firstOrNull { it.name == artist }?.artworkUri,
                                        )
                                    )
                                },
                            )
                            Tab.GENRES -> GenresScreen(
                                tracks = tracks,
                                listState = genresListState,
                                onGenreClick = { genre ->
                                    push(
                                        Screen.Detail(
                                            title = genre,
                                            subtitle = null,
                                            tracks = LibraryGrouping.tracksByGenre(tracks, genre),
                                            artworkUri = null,
                                        )
                                    )
                                },
                            )
                        }
                    }
                }
                is Screen.Detail -> TrackListScreen(
                    title = screen.title,
                    subtitle = screen.subtitle,
                    tracks = screen.tracks,
                    artworkUri = screen.artworkUri,
                    onPlay = onPlay,
                )
                Screen.Settings -> SettingsScreen(
                    themeMode = themeMode,
                    onThemeModeChange = container.prefs::setThemeMode,
                    onOpenAudioOutput = { push(Screen.Output) },
                )
                Screen.Player -> com.ferik.music.ui.screens.PlayerScreen(
                    state = playbackState,
                    durationMs = container.playback.durationMs(),
                    darkTheme = when (themeMode) {
                        com.ferik.music.domain.ThemeMode.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
                        com.ferik.music.domain.ThemeMode.LIGHT -> false
                        com.ferik.music.domain.ThemeMode.DARK -> true
                    },
                    onTogglePlayPause = container.playback::togglePlayPause,
                    onNext = container.playback::next,
                    onPrevious = container.playback::previous,
                    onSeek = container.playback::seekTo,
                    onShuffleToggle = {
                        container.playback.setShuffle(!playbackState.shuffleEnabled)
                    },
                    onCycleRepeat = { container.playback.cycleRepeat() },
                    onOpenLyrics = { push(Screen.Lyrics) },
                    onOpenOutput = { push(Screen.Output) },
                )
                Screen.Lyrics -> com.ferik.music.ui.screens.LyricsScreen(
                    track = playbackState.currentTrack,
                    positionMs = playbackState.positionMs,
                    repository = container.lyrics,
                    onSeek = container.playback::seekTo,
                )
                Screen.Output -> com.ferik.music.ui.screens.OutputScreen(
                    usb = container.usb,
                    prefs = container.prefs,
                )
                Screen.Search -> com.ferik.music.ui.screens.SearchScreen(
                    localTracks = tracks,
                    streaming = container.streaming,
                    onPlay = onPlay,
                    onOpenDetail = { title, subtitle, detailTracks, artworkUri ->
                        push(
                            Screen.Detail(
                                title = title,
                                subtitle = subtitle,
                                tracks = detailTracks,
                                artworkUri = artworkUri,
                            )
                        )
                    },
                )
            }
        }
    }
}
