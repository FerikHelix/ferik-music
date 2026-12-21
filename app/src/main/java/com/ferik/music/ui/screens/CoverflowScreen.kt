package com.ferik.music.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ferik.music.domain.AlbumSummary
import com.ferik.music.domain.LibraryGrouping
import com.ferik.music.domain.Track
import com.ferik.music.ui.components.ArtworkImage
import com.ferik.music.ui.components.songCountLabel
import kotlin.math.absoluteValue

/**
 * Albums tab: 3D coverflow on top (centred album large/upright, neighbours
 * angled away, ±1 neighbour composed) with an indexed album list below so
 * long collections stay jumpable via the A–Z bar too.
 */
@Composable
fun AlbumsScreen(
    tracks: List<Track>,
    onAlbumClick: (album: AlbumSummary) -> Unit,
    modifier: Modifier = Modifier,
    /** Hoisted by the host so list/coverflow position survive opening an album. */
    listState: LazyListState = rememberLazyListState(),
    coverflowPage: Int = 0,
    onCoverflowPageChange: (Int) -> Unit = {},
) {
    val albums = remember(tracks) { LibraryGrouping.albums(tracks) }
    if (albums.isEmpty()) {
        EmptyLibraryText(modifier)
        return
    }
    Column(modifier.fillMaxSize()) {
        Coverflow(
            albums = albums,
            onAlbumTap = onAlbumClick,
            initialPage = coverflowPage,
            onPageSettled = onCoverflowPageChange,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
        HorizontalDivider()
        AlbumsList(
            tracks = tracks,
            onAlbumClick = onAlbumClick,
            listState = listState,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Coverflow(
    albums: List<AlbumSummary>,
    onAlbumTap: (AlbumSummary) -> Unit,
    initialPage: Int,
    onPageSettled: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, albums.lastIndex)) { albums.size }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { onPageSettled(it) }
    }
    val currentAlbum = albums[pagerState.currentPage.coerceIn(0, albums.lastIndex)]

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            contentPadding = PaddingValues(horizontal = 76.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            val album = albums[page]
            // Signed offset from centre: 0 for the centred page, ±1 for neighbours.
            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            // The click target is an untransformed outer Box: a clickable on the
            // same node as the 3D graphicsLayer never received taps on API 26
            // (verified on the emulator). Only the centred page is clickable and
            // its transform is ~identity, so the hit area matches what is drawn.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "${album.album} by ${album.artist}" }
                    .clickable(enabled = pagerState.currentPage == page) { onAlbumTap(album) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationY = pageOffset * -42f
                            cameraDistance = 14f * density
                            val scale = 1f - pageOffset.absoluteValue.coerceIn(0f, 1f) * 0.14f
                            scaleX = scale
                            scaleY = scale
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    ArtworkImage(
                        artworkUri = album.artworkUri,
                        modifier = Modifier.size(232.dp),
                        corner = 24.dp,
                        contentDescription = album.album,
                        placeholderLabel = album.album,
                    )
                }
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 24.dp),
        ) {
            Text(
                currentAlbum.album,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            val details = listOfNotNull(
                currentAlbum.artist.takeIf { it.isNotBlank() },
                currentAlbum.year?.toString(),
                songCountLabel(currentAlbum.trackCount),
            ).joinToString(" • ")
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
