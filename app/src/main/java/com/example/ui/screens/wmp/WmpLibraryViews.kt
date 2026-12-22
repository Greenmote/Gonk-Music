package com.example.ui.screens.wmp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.data.repository.GenreSummary
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicUiState

internal enum class WmpLibraryCategory(val label: String) {
    HOME("Home"),
    ARTISTS("Artists"),
    ALBUMS("Albums"),
    SONGS("All music"),
    PLAYLISTS("Playlists"),
    PODCASTS("Podcasts"),
    FAVORITES("Favourites"),
    GENRES("Genres")
}

private val Win7ClientCanvasBrush = Brush.verticalGradient(
    0f to Color.White,
    0.88f to Color.White,
    1f to Color(0xFFF3F8FE)
)

/**
 * Authentic Windows 7 Explorer / Windows Media Player 12 Library browser:
 * Crisp pure white `#FFFFFF` client canvas, realistic CD jewel-case album artwork tiles,
 * and smooth 220ms Windows 7 sky-glass ListView hover/selection highlights with dual bevels.
 */
@Composable
internal fun WmpLibraryBrowser(
    category: WmpLibraryCategory,
    visibleCategories: List<WmpLibraryCategory>,
    searchQuery: String,
    libraryState: CadenceLibraryState,
    spotifyState: SpotifyUiState,
    isSpotifyActive: Boolean,
    spotifyActions: SpotifyDiscoveryActions,
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    isYtMusicActive: Boolean = false,
    ytMusicActions: YtMusicDiscoveryActions = YtMusicDiscoveryActions(),
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    homeListState: LazyListState,
    albumsGridState: LazyGridState,
    artistsListState: LazyListState,
    songsListState: LazyListState,
    favoritesListState: LazyListState,
    genresListState: LazyListState,
    onCategoryChanged: (WmpLibraryCategory) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    onReshuffleHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val q = searchQuery.trim().lowercase()
    val filteredAlbums = remember(libraryState.albums, q) {
        if (q.isEmpty()) libraryState.albums
        else libraryState.albums.filter { it.name.lowercase().contains(q) || it.artist.lowercase().contains(q) }
    }
    val filteredArtists = remember(libraryState.artists, q) {
        if (q.isEmpty()) libraryState.artists
        else libraryState.artists.filter { it.name.lowercase().contains(q) }
    }
    val filteredTracks = remember(libraryState.tracks, q) {
        if (q.isEmpty()) libraryState.tracks
        else libraryState.tracks.filter {
            it.title.lowercase().contains(q) ||
                it.artist.lowercase().contains(q) ||
                it.album.lowercase().contains(q)
        }
    }
    val filteredFavorites = remember(filteredTracks) {
        filteredTracks.filter { it.isFavorite }
    }
    val filteredGenres = remember(libraryState.genres, q) {
        if (q.isEmpty()) libraryState.genres
        else libraryState.genres.filter { it.name.lowercase().contains(q) }
    }

    val safeCategories = visibleCategories.ifEmpty { listOf(WmpLibraryCategory.ARTISTS) }
    val selectedIndex = safeCategories.indexOf(category).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { safeCategories.size }
    )
    val latestCategory by rememberUpdatedState(category)
    val latestOnCategoryChanged by rememberUpdatedState(onCategoryChanged)

    LaunchedEffect(selectedIndex, safeCategories.size) {
        if (pagerState.currentPage != selectedIndex && selectedIndex in 0 until safeCategories.size) {
            pagerState.animateScrollToPage(selectedIndex)
        }
    }

    LaunchedEffect(pagerState, safeCategories) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val cat = safeCategories.getOrNull(settled) ?: return@collect
                if (cat != latestCategory) {
                    latestOnCategoryChanged(cat)
                }
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Win7ClientCanvasBrush)
            .testTag("wmp_library_browser")
    ) {
        if (isSpotifyActive && q.length >= 2) {
            WmpSpotifyCatalogSearchView(
                query = searchQuery.trim(),
                localArtists = filteredArtists,
                localAlbums = filteredAlbums,
                localTracks = filteredTracks,
                spotifyState = spotifyState,
                currentPlayingTrackId = currentPlayingTrackId,
                palette = palette,
                imageLoader = imageLoader,
                topChromePadding = topChromePadding,
                bottomChromePadding = bottomChromePadding,
                actions = spotifyActions,
                onOpenLocalArtist = onOpenArtist,
                onOpenLocalAlbum = onOpenAlbum,
                onPlayLocalTracks = onPlayTracks,
                onToggleLocalFavorite = onToggleFavorite
            )
            return@Box
        }

        if (isYtMusicActive && q.length >= 2) {
            WmpYtMusicSearchResultsView(
                state = ytMusicState,
                imageLoader = imageLoader,
                topChromePadding = topChromePadding,
                bottomChromePadding = bottomChromePadding,
                actions = ytMusicActions
            )
            return@Box
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("wmp_library_pager")
        ) { pageIndex ->
            val pageCategory = safeCategories.getOrElse(pageIndex) { WmpLibraryCategory.HOME }

            if (pageCategory == WmpLibraryCategory.HOME) {
                if (isYtMusicActive) {
                    LaunchedEffect(Unit) {
                        if (!ytMusicState.homeFeed.hasLoaded && !ytMusicState.homeFeed.isLoading) {
                            ytMusicActions.onRefreshHome()
                        }
                    }
                    WmpYtMusicHomeView(
                        state = ytMusicState,
                        imageLoader = imageLoader,
                        topChromePadding = topChromePadding,
                        bottomChromePadding = bottomChromePadding,
                        actions = ytMusicActions
                    )
                } else {
                    WmpHomeView(
                        libraryState = libraryState,
                        spotifyState = spotifyState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyActions = spotifyActions,
                        currentPlayingTrackId = currentPlayingTrackId,
                        palette = palette,
                        imageLoader = imageLoader,
                        topChromePadding = topChromePadding,
                        bottomChromePadding = bottomChromePadding,
                        listState = homeListState,
                        onOpenArtist = onOpenArtist,
                        onOpenAlbum = onOpenAlbum,
                        onOpenGenre = onOpenGenre,
                        onOpenSettings = onOpenSettings,
                        onPlayTracks = onPlayTracks,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack,
                        onLongPressAlbum = onLongPressAlbum,
                        onReshuffleHome = onReshuffleHome
                    )
                }
                return@HorizontalPager
            }

            if (isSpotifyActive && pageCategory == WmpLibraryCategory.PLAYLISTS) {
                WmpSpotifyPlaylistsView(
                    playlists = spotifyState.playlists,
                    searchQuery = searchQuery,
                    imageLoader = imageLoader,
                    topChromePadding = topChromePadding,
                    bottomChromePadding = bottomChromePadding,
                    onOpenPlaylist = spotifyActions.onOpenPlaylist
                )
                return@HorizontalPager
            }

            if (isYtMusicActive && pageCategory == WmpLibraryCategory.PLAYLISTS) {
                WmpYtMusicPlaylistsView(
                    state = ytMusicState,
                    imageLoader = imageLoader,
                    topChromePadding = topChromePadding,
                    bottomChromePadding = bottomChromePadding,
                    actions = ytMusicActions
                )
                return@HorizontalPager
            }

            if (isYtMusicActive && pageCategory == WmpLibraryCategory.PODCASTS) {
                WmpYtMusicPodcastsView(
                    state = ytMusicState,
                    imageLoader = imageLoader,
                    topChromePadding = topChromePadding,
                    bottomChromePadding = bottomChromePadding,
                    actions = ytMusicActions
                )
                return@HorizontalPager
            }

            if (libraryState.tracks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = topChromePadding + 24.dp,
                            bottom = bottomChromePadding + 24.dp,
                            start = 24.dp,
                            end = 24.dp
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = Color(0xFF3E6A9E),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Your Windows Media Player library is empty",
                            fontFamily = OpenSansFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Win7Tokens.ControlPanelHeading,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Open Settings to scan local device music or add folders.",
                            fontFamily = OpenSansFamily,
                            fontSize = 13.sp,
                            color = Win7Tokens.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        WmpAeroGlossyButton(
                            label = "Open Settings",
                            selected = true,
                            palette = palette,
                            onClick = onOpenSettings
                        )
                    }
                }
                return@HorizontalPager
            }

            when (pageCategory) {
                WmpLibraryCategory.HOME,
                WmpLibraryCategory.PLAYLISTS,
                WmpLibraryCategory.PODCASTS,
                WmpLibraryCategory.ALBUMS -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val cols = when {
                            maxWidth >= 780.dp -> 4
                            maxWidth >= 540.dp -> 3
                            else -> 2
                        }
                        LazyVerticalGrid(
                            state = albumsGridState,
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(
                                top = topChromePadding + 10.dp,
                                bottom = bottomChromePadding + 16.dp,
                                start = 6.dp,
                                end = 6.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredAlbums, key = { it.key }) { album ->
                                WmpJewelCaseAlbumCard(
                                    album = album,
                                    imageLoader = imageLoader,
                                    onClick = { onOpenAlbum(album.key) },
                                    onLongClick = {
                                        if (album.tracks.any { it.isPlexTrack }) {
                                            onLongPressAlbum(album)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                WmpLibraryCategory.ARTISTS -> {
                    LazyColumn(
                        state = artistsListState,
                    contentPadding = PaddingValues(
                        top = topChromePadding + 8.dp,
                        bottom = bottomChromePadding + 14.dp,
                        start = 8.dp,
                        end = 8.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredArtists, key = { it.name }) { artist ->
                        val thumb = artist.artworkUrl?.takeIf { it.isNotBlank() }
                            ?: artist.albums.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
                        WmpWin7ExplorerItemSurface(
                            selected = false,
                            onClick = { onOpenArtist(artist.name) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("wmp_artist_${artist.name}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 54.dp)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CadenceArtwork(
                                    artworkUrl = thumb,
                                    contentDescription = artist.name,
                                    imageLoader = imageLoader,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .border(1.dp, Color(0xFFB5C7DC), RoundedCornerShape(2.dp)),
                                    shape = RoundedCornerShape(2.dp),
                                    fallbackLabel = artist.name
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = artist.name,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Win7Tokens.TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${artist.albumCount} album${if (artist.albumCount == 1) "" else "s"} • ${artist.trackCount} songs",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        color = Win7Tokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

                WmpLibraryCategory.SONGS -> {
                    LazyColumn(
                        state = songsListState,
                    contentPadding = PaddingValues(
                        top = topChromePadding + 8.dp,
                        bottom = bottomChromePadding + 14.dp,
                        start = 8.dp,
                        end = 8.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(filteredTracks, key = { _, t -> t.fileId }) { idx, track ->
                        WmpTrackRow(
                            track = track,
                            indexLabel = "${idx + 1}",
                            isPlaying = track.fileId == currentPlayingTrackId,
                            imageLoader = imageLoader,
                            showArt = true,
                            onClick = { onPlayTracks(filteredTracks, idx, false) },
                            onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                            onToggleFavorite = { onToggleFavorite(track) }
                        )
                    }
                }
            }

            WmpLibraryCategory.FAVORITES -> {
                if (filteredFavorites.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = topChromePadding + 24.dp,
                                bottom = bottomChromePadding + 24.dp,
                                start = 24.dp,
                                end = 24.dp
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = Color(0xFFD63B6A),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = stringResource(R.string.library_empty_favorites),
                                fontFamily = OpenSansFamily,
                                fontSize = 14.sp,
                                color = Win7Tokens.TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = favoritesListState,
                        contentPadding = PaddingValues(
                            top = topChromePadding + 8.dp,
                            bottom = bottomChromePadding + 14.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(filteredFavorites, key = { _, t -> t.fileId }) { idx, track ->
                            WmpTrackRow(
                                track = track,
                                indexLabel = "${idx + 1}",
                                isPlaying = track.fileId == currentPlayingTrackId,
                                imageLoader = imageLoader,
                                showArt = true,
                                onClick = { onPlayTracks(filteredFavorites, idx, false) },
                                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                                onToggleFavorite = { onToggleFavorite(track) }
                            )
                        }
                    }
                }
            }

                WmpLibraryCategory.GENRES -> {
                    LazyColumn(
                        state = genresListState,
                        contentPadding = PaddingValues(
                            top = topChromePadding + 8.dp,
                            bottom = bottomChromePadding + 14.dp,
                            start = 8.dp,
                            end = 8.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredGenres, key = { it.name }) { genre ->
                            WmpWin7ExplorerItemSurface(
                                selected = false,
                                onClick = { onOpenGenre(genre.name) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wmp_genre_${genre.name}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 50.dp)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = genre.name,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Win7Tokens.TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${genre.trackCount} songs",
                                        fontFamily = SplineSansMonoFamily,
                                        fontSize = 11.sp,
                                        color = Win7Tokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpArtistDetailView(
    artist: ArtistSummary?,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onOpenAlbum: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    if (artist == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.White)
                .padding(top = topChromePadding, bottom = bottomChromePadding),
            contentAlignment = Alignment.Center
        ) {
            Text("Artist not found", fontFamily = OpenSansFamily, color = Win7Tokens.TextSecondary)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(Win7ClientCanvasBrush),
        contentPadding = PaddingValues(
            top = topChromePadding,
            bottom = bottomChromePadding + 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = "artist_banner") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xFFF3F8FD),
                            1f to Color.White
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = artist.name,
                    fontFamily = OpenSansFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Win7Tokens.ControlPanelHeading
                )
                Text(
                    text = "${artist.albumCount} album${if (artist.albumCount == 1) "" else "s"} • ${artist.trackCount} songs",
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    color = Win7Tokens.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WmpAeroGlossyButton(
                        label = "Play all",
                        leadingIcon = Icons.Filled.PlayArrow,
                        selected = true,
                        palette = palette,
                        onClick = { onPlayTracks(artist.tracks, 0, false) }
                    )
                    WmpAeroGlossyButton(
                        label = "Shuffle",
                        leadingIcon = Icons.Outlined.Shuffle,
                        selected = false,
                        palette = palette,
                        onClick = { onPlayTracks(artist.tracks, 0, true) }
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
        }

        if (artist.albums.isNotEmpty()) {
            item(key = "artist_albums") {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Albums",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Win7Tokens.ControlPanelHeading
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(artist.albums, key = { it.key }) { album ->
                            WmpJewelCaseAlbumCard(
                                album = album,
                                imageLoader = imageLoader,
                                onClick = { onOpenAlbum(album.key) },
                                modifier = Modifier.width(164.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    thickness = 1.dp,
                    color = Win7Tokens.DividerLight
                )
            }
        }

        item(key = "artist_songs_title") {
            Text(
                text = "Songs",
                fontFamily = OpenSansFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Win7Tokens.ControlPanelHeading,
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp)
            )
        }

        itemsIndexed(artist.tracks, key = { _, t -> t.fileId }) { idx, track ->
            WmpTrackRow(
                track = track,
                indexLabel = "${idx + 1}",
                isPlaying = track.fileId == currentPlayingTrackId,
                imageLoader = imageLoader,
                showArt = true,
                onClick = { onPlayTracks(artist.tracks, idx, false) },
                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                onToggleFavorite = { onToggleFavorite(track) },
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
internal fun WmpAlbumDetailView(
    album: AlbumSummary?,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onOpenArtist: (String) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    if (album == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.White)
                .padding(top = topChromePadding, bottom = bottomChromePadding),
            contentAlignment = Alignment.Center
        ) {
            Text("Album not found", fontFamily = OpenSansFamily, color = Win7Tokens.TextSecondary)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(Win7ClientCanvasBrush),
        contentPadding = PaddingValues(
            top = topChromePadding,
            bottom = bottomChromePadding + 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = "album_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xFFF3F8FD),
                            1f to Color.White
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WmpJewelCaseArtworkFrame(
                        artworkUrl = album.artworkUrl,
                        contentDescription = album.name,
                        fallbackLabel = album.name,
                        imageLoader = imageLoader,
                        modifier = Modifier.size(136.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = album.name,
                            fontFamily = OpenSansFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Win7Tokens.ControlPanelHeading,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = album.artist,
                            fontFamily = OpenSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF0066CC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clickable { onOpenArtist(album.artist) }
                                .padding(vertical = 4.dp)
                        )
                        val meta = buildString {
                            album.year?.let { append("$it • ") }
                            if (album.discCount > 1) append("${album.discCount} discs • ")
                            append("${album.trackCount} songs")
                        }
                        Text(
                            text = meta,
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            color = Win7Tokens.TextSecondary
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WmpAeroGlossyButton(
                        label = "Play album",
                        leadingIcon = Icons.Filled.PlayArrow,
                        selected = true,
                        palette = palette,
                        onClick = { onPlayTracks(album.tracks, 0, false) }
                    )
                    WmpAeroGlossyButton(
                        label = "Shuffle",
                        leadingIcon = Icons.Outlined.Shuffle,
                        selected = false,
                        palette = palette,
                        onClick = { onPlayTracks(album.tracks, 0, true) }
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
            Spacer(Modifier.height(6.dp))
        }

        val discGroups = album.tracks
            .withIndex()
            .groupBy { it.value.discNumber?.takeIf { d -> d > 0 } ?: 1 }

        discGroups.entries.forEachIndexed { discIdx, (discNum, discTracks) ->
            if (album.showsDiscHeaders) {
                item(key = "wmp_disc_header_$discNum") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 14.dp,
                                end = 14.dp,
                                top = if (discIdx == 0) 2.dp else 12.dp,
                                bottom = 4.dp
                            )
                            .testTag("wmp_album_disc_header_$discNum"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Disc $discNum",
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Win7Tokens.ControlPanelHeading
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            thickness = 1.dp,
                            color = Win7Tokens.DividerLight
                        )
                    }
                }
            }

            items(discTracks, key = { it.value.fileId }) { indexed ->
                val idx = indexed.index
                val track = indexed.value
                WmpTrackRow(
                    track = track,
                    indexLabel = "${track.trackNumber ?: (idx + 1)}",
                    isPlaying = track.fileId == currentPlayingTrackId,
                    imageLoader = imageLoader,
                    showArt = false,
                    onClick = { onPlayTracks(album.tracks, idx, false) },
                    onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}

@Composable
internal fun WmpGenreDetailView(
    genre: GenreSummary?,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    if (genre == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.White)
                .padding(top = topChromePadding, bottom = bottomChromePadding),
            contentAlignment = Alignment.Center
        ) {
            Text("Genre not found", fontFamily = OpenSansFamily, color = Win7Tokens.TextSecondary)
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(Win7ClientCanvasBrush),
        contentPadding = PaddingValues(
            top = topChromePadding,
            bottom = bottomChromePadding + 14.dp
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        item(key = "genre_banner") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xFFF3F8FD),
                            1f to Color.White
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = genre.name,
                        fontFamily = OpenSansFamily,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Win7Tokens.ControlPanelHeading
                    )
                    Text(
                        text = "${genre.trackCount} songs",
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = Win7Tokens.TextSecondary
                    )
                }
                WmpAeroGlossyButton(
                    label = "Play all",
                    leadingIcon = Icons.Filled.PlayArrow,
                    selected = true,
                    palette = palette,
                    onClick = { onPlayTracks(genre.tracks, 0, false) }
                )
            }
            HorizontalDivider(thickness = 1.dp, color = Win7Tokens.DividerLight)
            Spacer(Modifier.height(6.dp))
        }

        itemsIndexed(genre.tracks, key = { _, t -> t.fileId }) { idx, track ->
            WmpTrackRow(
                track = track,
                indexLabel = "${idx + 1}",
                isPlaying = track.fileId == currentPlayingTrackId,
                imageLoader = imageLoader,
                showArt = true,
                onClick = { onPlayTracks(genre.tracks, idx, false) },
                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                onToggleFavorite = { onToggleFavorite(track) },
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/**
 * Exact Windows 7 Explorer ListView Item interactive container:
 * Borderless on crisp white when idle; smoothly crossfades (220ms) into Windows 7's
 * sky-glass beveled pill (`#EDF5FF -> #CDE2FC`, `#7DA2CE` outer + 1px inner white bevel)
 * when selected, hovered, or pressed!
 */
private val Win7ExplorerItemShape = RoundedCornerShape(3.dp)
private val Win7SelectedFillBrush = Brush.verticalGradient(
    0f to Win7Tokens.SelectTop,
    0.46f to Win7Tokens.SelectMidTop,
    0.52f to Win7Tokens.SelectMidBottom,
    1f to Win7Tokens.SelectBottom
)
private val Win7SelectedInnerHighlight = Color.White.copy(alpha = 0.88f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WmpWin7ExplorerItemSurface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(Win7ExplorerItemShape)
            .then(
                if (selected) {
                    Modifier.drawBehind {
                        val cornerPx = 3.dp.toPx()
                        val strokePx = 1.dp.toPx()
                        drawRoundRect(
                            brush = Win7SelectedFillBrush,
                            cornerRadius = CornerRadius(cornerPx)
                        )
                        drawWin7BevelBorder(
                            outerColor = Win7Tokens.SelectBorder,
                            innerHighlightColor = Win7SelectedInnerHighlight,
                            cornerRadiusPx = cornerPx,
                            strokePx = strokePx
                        )
                    }
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        content()
    }
}

/**
 * Authentic Windows Media Player 12 CD Jewel-Case Album Art frame:
 * Clear plastic left hinge spine with vertical molded light/shadow ridges,
 * crisp outer edge, subtle inner glass rim, and realistic drop shadow.
 */
@Composable
internal fun WmpJewelCaseArtworkFrame(
    artworkUrl: String?,
    contentDescription: String,
    fallbackLabel: String,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier = modifier
            .shadow(elevation = 4.dp, shape = shape, clip = false)
            .clip(shape)
    ) {
        CadenceArtwork(
            artworkUrl = artworkUrl,
            contentDescription = contentDescription,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            fallbackLabel = fallbackLabel
        )
        // Subtle translucent CD jewel-case spine & plastic bezel overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spineWidth = (size.width * 0.065f).coerceIn(5.dp.toPx(), 10.dp.toPx())
            val strokePx = 1.dp.toPx()

            // Clear plastic left jewel-case hinge band
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White.copy(alpha = 0.34f),
                    0.35f to Color.White.copy(alpha = 0.14f),
                    0.75f to Color.Black.copy(alpha = 0.14f),
                    1f to Color.White.copy(alpha = 0.42f)
                ),
                topLeft = Offset.Zero,
                size = Size(spineWidth, size.height)
            )
            // Crisp vertical ridge line separating the hinge spine from the album booklet
            drawLine(
                color = Color.Black.copy(alpha = 0.28f),
                start = Offset(spineWidth, 0f),
                end = Offset(spineWidth, size.height),
                strokeWidth = strokePx
            )
            drawLine(
                color = Color.White.copy(alpha = 0.38f),
                start = Offset(spineWidth + strokePx, 0f),
                end = Offset(spineWidth + strokePx, size.height),
                strokeWidth = strokePx
            )
            // Outer crisp plastic jewel-case bevel
            drawWin7BevelBorder(
                outerColor = Color(0xFF324354).copy(alpha = 0.44f),
                innerHighlightColor = Color.White.copy(alpha = 0.56f),
                cornerRadiusPx = 3.dp.toPx(),
                strokePx = strokePx
            )
        }
    }
}

/**
 * Windows Media Player 12 Album Grid Tile:
 * Clean borderless tile on crisp white Explorer canvas (no clunky grey card box!),
 * illuminating into Windows 7's translucent sky-glass selection highlight on hover/press.
 */
@Composable
internal fun WmpJewelCaseAlbumCard(
    album: AlbumSummary,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    WmpWin7ExplorerItemSurface(
        selected = false,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.testTag("wmp_album_${album.key}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            WmpJewelCaseArtworkFrame(
                artworkUrl = album.artworkUrl,
                contentDescription = album.name,
                fallbackLabel = album.name,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )
            Spacer(Modifier.height(7.dp))
            Text(
                text = album.name,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Win7Tokens.TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = album.artist,
                fontFamily = OpenSansFamily,
                fontSize = 11.sp,
                color = Win7Tokens.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun WmpTrackRow(
    track: TrackEntity,
    indexLabel: String,
    isPlaying: Boolean,
    imageLoader: ImageLoader,
    showArt: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    WmpWin7ExplorerItemSurface(
        selected = isPlaying,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Filled.Equalizer,
                    contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                    tint = Color(0xFF1465C0),
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(
                    text = indexLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    color = Win7Tokens.TextSecondary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(22.dp)
                )
            }

            if (showArt) {
                CadenceArtwork(
                    artworkUrl = track.artworkUrl,
                    contentDescription = track.title,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(44.dp)
                        .border(0.8.dp, Color(0xFFB4C8DE), RoundedCornerShape(2.dp)),
                    shape = RoundedCornerShape(2.dp),
                    fallbackLabel = track.album
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontFamily = OpenSansFamily,
                    fontSize = 13.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                    color = Win7Tokens.TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (track.isDownloadedPlexTrack) "${track.artist} • Offline" else track.artist,
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    color = Win7Tokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = formatDuration(track.durationMs),
                fontFamily = SplineSansMonoFamily,
                fontSize = 11.sp,
                color = Win7Tokens.TextSecondary
            )

            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (track.isFavorite) Color(0xFFD63B6A) else Color(0xFF7B90A8),
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}
