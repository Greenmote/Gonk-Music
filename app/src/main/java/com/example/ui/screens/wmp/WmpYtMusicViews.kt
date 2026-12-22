package com.example.ui.screens.wmp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.ui.components.CadenceArtwork
import com.example.ui.theme.OpenSansFamily
import com.example.ytmusic.YtMusicAlbumItem
import com.example.ytmusic.YtMusicArtistItem
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicLibrarySubTab
import com.example.ytmusic.YtMusicPlaylistItem
import com.example.ytmusic.YtMusicSearchFilter
import com.example.ytmusic.YtMusicShelfItem
import com.example.ytmusic.YtMusicTrackItem
import androidx.compose.foundation.border
import com.example.ytmusic.YtMusicUiState

private val WmpYtmSurfaceBg = Color(0xFFF6F9FC)
private val WmpYtmTileCardShape = RoundedCornerShape(3.dp)
private val WmpYtmCoverBorderColor = Color(0xFFB8CBE0)
private val WmpYtmTileBorderColor = Color(0xFFD5E1EE)
private val WmpYtmGroupRuleBrush = Brush.horizontalGradient(
    colors = listOf(Color(0xFFB8CCE4), Color(0x33B8CCE4), Color.Transparent)
)

@Composable
private fun WmpYtmActionButton(
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (selected) Win7Tokens.SelectMidTop else Win7Tokens.BtnDefaultTop
    val border = if (selected) Win7Tokens.SelectBorderFocused else Win7Tokens.BtnDefaultBorder
    Box(
        modifier = Modifier
            .background(bg, RoundedCornerShape(3.dp))
            .border(1.dp, border, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = OpenSansFamily,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = Win7Tokens.TextBody
        )
    }
}

private sealed interface WmpYtmHomeRow {
    val key: String
    val contentType: String

    data class Header(
        override val key: String,
        val title: String,
        val itemCount: Int
    ) : WmpYtmHomeRow {
        override val contentType: String get() = "wmp_ytm_header"
    }

    data class ExplorerTilePairRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : WmpYtmHomeRow {
        override val contentType: String get() = "wmp_ytm_tile_pair"
    }

    data class CoverQuadRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : WmpYtmHomeRow {
        override val contentType: String get() = "wmp_ytm_cover_quad"
    }

    data class Toggle(
        override val key: String,
        val shelfKey: String,
        val remainingCount: Int,
        val isExpanded: Boolean
    ) : WmpYtmHomeRow {
        override val contentType: String get() = "wmp_ytm_toggle"
    }
}

@Composable
internal fun WmpYtMusicHomeView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    val home = state.homeFeed
    when {
        home.isLoading && home.isEmpty -> {
            WmpYtmStatusPane(
                label = "Loading YouTube Music…",
                isLoading = true,
                topChromePadding = topChromePadding,
                bottomChromePadding = bottomChromePadding
            )
        }
        home.errorMessage != null && home.isEmpty -> {
            WmpYtmStatusPane(
                label = home.errorMessage,
                isLoading = false,
                actionLabel = "Retry",
                onAction = actions.onRefreshHome,
                topChromePadding = topChromePadding,
                bottomChromePadding = bottomChromePadding
            )
        }
        else -> {
            val context = LocalContext.current
            val listState = rememberLazyListState()
            var expandedShelfKeys by remember { mutableStateOf(emptySet<String>()) }

            // Flatten each shelf into row-level LazyColumn items for smooth virtualized scrolling
            // with full contentType slot recycling.
            val rows = remember(home.shelves, expandedShelfKeys) {
                buildList<WmpYtmHomeRow> {
                    home.shelves.forEachIndexed { shelfIdx, shelf ->
                        if (shelf.items.isEmpty()) return@forEachIndexed
                        val shelfKey = "${shelfIdx}_${shelf.title}_${shelf.items.firstOrNull()?.id}"
                        val hasMore = shelf.items.size > 8
                        val isExpanded = shelfKey in expandedShelfKeys
                        val visibleItems = if (hasMore && !isExpanded) shelf.items.take(8) else shelf.items
                        val isTrackShelf = visibleItems.count { it is YtMusicShelfItem.Track } >= (visibleItems.size + 1) / 2

                        add(
                            WmpYtmHomeRow.Header(
                                key = "hdr_$shelfKey",
                                title = shelf.title,
                                itemCount = shelf.items.size
                            )
                        )
                        if (isTrackShelf) {
                            visibleItems.chunked(2).forEachIndexed { rowIdx, pair ->
                                add(
                                    WmpYtmHomeRow.ExplorerTilePairRow(
                                        key = "tp_${shelfKey}_${rowIdx}_${pair.first().id}",
                                        items = pair
                                    )
                                )
                            }
                        } else {
                            visibleItems.chunked(4).forEachIndexed { rowIdx, quad ->
                                add(
                                    WmpYtmHomeRow.CoverQuadRow(
                                        key = "qd_${shelfKey}_${rowIdx}_${quad.first().id}",
                                        items = quad
                                    )
                                )
                            }
                        }
                        if (hasMore) {
                            add(
                                WmpYtmHomeRow.Toggle(
                                    key = "tog_$shelfKey",
                                    shelfKey = shelfKey,
                                    remainingCount = shelf.items.size - 8,
                                    isExpanded = isExpanded
                                )
                            )
                        }
                    }
                }
            }

            val shouldLoadMore by remember(home.continuation, home.isLoadingMore) {
                derivedStateOf {
                    if (home.continuation == null || home.isLoadingMore) return@derivedStateOf false
                    val layoutInfo = listState.layoutInfo
                    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    val total = layoutInfo.totalItemsCount
                    total > 0 && lastVisible >= total - 4
                }
            }
            LaunchedEffect(shouldLoadMore, home.continuation) {
                if (shouldLoadMore) {
                    actions.onLoadMoreHome()
                }
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    top = topChromePadding + 8.dp,
                    bottom = bottomChromePadding + 18.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .background(WmpYtmSurfaceBg)
            ) {
                items(
                    items = rows,
                    key = { it.key },
                    contentType = { it.contentType }
                ) { row ->
                    when (row) {
                        is WmpYtmHomeRow.Header -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = row.title,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Win7Tokens.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "(${row.itemCount})",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(1.dp)
                                        .background(WmpYtmGroupRuleBrush)
                                )
                            }
                        }

                        is WmpYtmHomeRow.ExplorerTilePairRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.items.forEach { item ->
                                    WmpYtmExplorerHorizontalTile(
                                        item = item,
                                        imageLoader = imageLoader,
                                        context = context,
                                        onClick = { handleWmpYtmItemClick(item, actions) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.items.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        is WmpYtmHomeRow.CoverQuadRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.items.forEach { item ->
                                    WmpYtmCard(
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank {
                                            when (item) {
                                                is YtMusicShelfItem.Artist -> "Artist"
                                                is YtMusicShelfItem.Playlist -> "Playlist"
                                                else -> ""
                                            }
                                        },
                                        imageUrl = item.thumbnailUrl,
                                        imageLoader = imageLoader,
                                        circular = item is YtMusicShelfItem.Artist,
                                        onClick = { handleWmpYtmItemClick(item, actions) },
                                        decodeSizePx = 192,
                                        context = context,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(4 - row.items.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        is WmpYtmHomeRow.Toggle -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (row.isExpanded) "Show less ▴" else "See more (${row.remainingCount}) ▾",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Win7Tokens.ControlPanelHeading,
                                    modifier = Modifier
                                        .clickable {
                                            expandedShelfKeys = if (row.isExpanded) {
                                                expandedShelfKeys - row.shelfKey
                                            } else {
                                                expandedShelfKeys + row.shelfKey
                                            }
                                        }
                                        .padding(vertical = 3.dp)
                                )
                            }
                        }
                    }
                }

                if (home.isLoadingMore) {
                    item(key = "wmp_ytm_loading_more", contentType = "wmp_ytm_loader") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun handleWmpYtmItemClick(
    item: YtMusicShelfItem,
    actions: YtMusicDiscoveryActions
) {
    when (item) {
        is YtMusicShelfItem.Track -> actions.onPlayTrack(item.track, null)
        is YtMusicShelfItem.Album -> actions.onOpenAlbum(item.album.browseId)
        is YtMusicShelfItem.Artist -> actions.onOpenArtist(item.artist.browseId)
        is YtMusicShelfItem.Playlist -> actions.onOpenPlaylist(item.playlist.playlistId)
    }
}

@Composable
private fun WmpYtmExplorerHorizontalTile(
    item: YtMusicShelfItem,
    imageLoader: ImageLoader,
    context: android.content.Context,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(WmpYtmTileCardShape)
            .background(Color.White)
            .border(1.dp, WmpYtmTileBorderColor, WmpYtmTileCardShape)
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val artShape = if (item is YtMusicShelfItem.Artist) CircleShape else WmpYtmTileCardShape
        CadenceArtwork(
            artworkUrl = item.thumbnailUrl,
            contentDescription = item.title,
            imageLoader = imageLoader,
            modifier = Modifier
                .size(44.dp)
                .border(1.dp, WmpYtmCoverBorderColor, artShape),
            shape = artShape,
            fallbackLabel = item.title,
            decodeSizePx = 144,
            context = context
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = item.title,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Win7Tokens.TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    fontFamily = OpenSansFamily,
                    fontSize = 10.sp,
                    color = Win7Tokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun WmpYtMusicPodcastsView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    val lib = state.library
    LaunchedEffect(Unit) {
        if (lib.podcastShelves.isEmpty() && !lib.isLoadingPodcasts) {
            actions.onRefreshPodcasts()
        }
    }
    when {
        lib.isLoadingPodcasts && lib.podcastShelves.isEmpty() -> WmpYtmStatusPane(
            label = "Loading podcasts…",
            isLoading = true,
            topChromePadding = topChromePadding,
            bottomChromePadding = bottomChromePadding
        )
        lib.podcastShelves.isEmpty() -> WmpYtmStatusPane(
            label = if (state.session.isAuthenticated) {
                "No followed podcasts yet."
            } else {
                "Sign in to YouTube Music to see followed podcasts."
            },
            isLoading = false,
            actionLabel = "Refresh",
            onAction = actions.onRefreshPodcasts,
            topChromePadding = topChromePadding,
            bottomChromePadding = bottomChromePadding
        )
        else -> {
            val podItems = lib.podcastShelves.flatMap { it.items }
            LazyColumn(
                contentPadding = PaddingValues(top = topChromePadding, bottom = bottomChromePadding + 16.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .background(WmpYtmSurfaceBg)
            ) {
                items(podItems, key = { "wmp_top_pod_${it.id}" }) { item ->
                    when (item) {
                        is YtMusicShelfItem.Track -> WmpYtmTrackRow(item.track, imageLoader) { actions.onPlayTrack(item.track, null) }
                        is YtMusicShelfItem.Playlist -> WmpYtmPlaylistRow(item.playlist, imageLoader) { actions.onOpenPlaylist(item.playlist.playlistId) }
                        is YtMusicShelfItem.Album -> WmpYtmAlbumRow(item.album, imageLoader) { actions.onOpenAlbum(item.album.browseId) }
                        is YtMusicShelfItem.Artist -> WmpYtmArtistRow(item.artist, imageLoader) { actions.onOpenArtist(item.artist.browseId) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicPlaylistsView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    val lib = state.library
    if (!state.session.isAuthenticated) {
        WmpYtmStatusPane(
            label = "Sign in to YouTube Music to view your playlists.",
            isLoading = false,
            actionLabel = "Open Setup",
            onAction = actions.onOpenSetup,
            topChromePadding = topChromePadding,
            bottomChromePadding = bottomChromePadding
        )
        return
    }
    when {
        lib.isLoading && lib.playlists.isEmpty() -> {
            WmpYtmStatusPane("Loading playlists…", isLoading = true, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        }
        lib.playlists.isEmpty() -> {
            WmpYtmStatusPane(
                label = "No playlists found.",
                isLoading = false,
                actionLabel = "Refresh",
                onAction = actions.onRefreshLibrary,
                topChromePadding = topChromePadding,
                bottomChromePadding = bottomChromePadding
            )
        }
        else -> {
            LazyColumn(
                contentPadding = PaddingValues(
                    top = topChromePadding + 10.dp,
                    bottom = bottomChromePadding + 16.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .background(WmpYtmSurfaceBg)
            ) {
                items(lib.playlists, key = { it.playlistId }) { pl ->
                    WmpYtmPlaylistRow(pl, imageLoader) { actions.onOpenPlaylist(pl.playlistId) }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicLibraryView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    val lib = state.library
    if (!state.session.isAuthenticated) {
        WmpYtmStatusPane(
            label = "Sign in to YouTube Music to view your liked songs, playlists, albums, and artists.",
            isLoading = false,
            actionLabel = "Open Setup",
            onAction = actions.onOpenSetup,
            topChromePadding = topChromePadding,
            bottomChromePadding = bottomChromePadding
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WmpYtmSurfaceBg)
            .padding(top = topChromePadding)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YtMusicLibrarySubTab.entries.forEach { tab ->
                WmpYtmActionButton(
                    label = tab.label,
                    selected = lib.selectedTab == tab,
                    onClick = { actions.onSelectLibraryTab(tab) }
                )
            }
        }
        HorizontalDivider(color = Win7Tokens.DividerLight)

        when {
            lib.isLoading -> WmpYtmStatusPane("Loading library…", isLoading = true, topChromePadding = 0.dp, bottomChromePadding = bottomChromePadding)
            lib.errorMessage != null -> WmpYtmStatusPane(
                label = lib.errorMessage,
                isLoading = false,
                actionLabel = "Retry",
                onAction = actions.onRefreshLibrary,
                topChromePadding = 0.dp,
                bottomChromePadding = bottomChromePadding
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(bottom = bottomChromePadding + 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                when (lib.selectedTab) {
                    YtMusicLibrarySubTab.LIKED_SONGS -> itemsIndexed(lib.likedSongs) { idx, track ->
                        WmpYtmTrackRow(track, imageLoader) { actions.onPlayTracks(lib.likedSongs, idx, false) }
                    }
                    YtMusicLibrarySubTab.PLAYLISTS -> items(lib.playlists) { pl ->
                        WmpYtmPlaylistRow(pl, imageLoader) { actions.onOpenPlaylist(pl.playlistId) }
                    }
                    YtMusicLibrarySubTab.ALBUMS -> items(lib.albums) { album ->
                        WmpYtmAlbumRow(album, imageLoader) { actions.onOpenAlbum(album.browseId) }
                    }
                    YtMusicLibrarySubTab.ARTISTS -> items(lib.artists) { artist ->
                        WmpYtmArtistRow(artist, imageLoader) { actions.onOpenArtist(artist.browseId) }
                    }
                    YtMusicLibrarySubTab.PODCASTS -> {
                        val podItems = lib.podcastShelves.flatMap { it.items }
                        items(podItems, key = { "wmp_pod_${it.id}" }) { item ->
                            when (item) {
                                is YtMusicShelfItem.Track -> WmpYtmTrackRow(item.track, imageLoader) { actions.onPlayTrack(item.track, null) }
                                is YtMusicShelfItem.Playlist -> WmpYtmPlaylistRow(item.playlist, imageLoader) { actions.onOpenPlaylist(item.playlist.playlistId) }
                                is YtMusicShelfItem.Album -> WmpYtmAlbumRow(item.album, imageLoader) { actions.onOpenAlbum(item.album.browseId) }
                                is YtMusicShelfItem.Artist -> WmpYtmArtistRow(item.artist, imageLoader) { actions.onOpenArtist(item.artist.browseId) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicSearchResultsView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    val results = state.searchResults
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val dismissKeyboard = {
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WmpYtmSurfaceBg)
            .padding(top = topChromePadding)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YtMusicSearchFilter.entries.forEach { filter ->
                WmpYtmActionButton(
                    label = filter.label,
                    selected = state.searchFilter == filter,
                    onClick = { actions.onSelectSearchFilter(filter) }
                )
            }
        }
        if (state.searchSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.searchSuggestions.take(12).forEach { suggestion ->
                    WmpYtmActionButton(
                        label = suggestion,
                        selected = false,
                        onClick = {
                            dismissKeyboard()
                            actions.onSubmitSearch(suggestion)
                        }
                    )
                }
            }
        }
        HorizontalDivider(color = Win7Tokens.DividerLight)

        when {
            results.isLoading -> WmpYtmStatusPane("Searching YouTube Music…", isLoading = true, topChromePadding = 0.dp, bottomChromePadding = bottomChromePadding)
            results.errorMessage != null -> WmpYtmStatusPane(
                label = results.errorMessage,
                isLoading = false,
                actionLabel = "Retry",
                onAction = { actions.onSubmitSearch(state.searchQuery) },
                topChromePadding = 0.dp,
                bottomChromePadding = bottomChromePadding
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(bottom = bottomChromePadding + 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(results.items, key = { it.id }) { item ->
                    when (item) {
                        is YtMusicShelfItem.Track -> WmpYtmTrackRow(item.track, imageLoader) {
                            dismissKeyboard()
                            actions.onPlayTrack(item.track, null)
                        }
                        is YtMusicShelfItem.Album -> WmpYtmAlbumRow(item.album, imageLoader) {
                            dismissKeyboard()
                            actions.onOpenAlbum(item.album.browseId)
                        }
                        is YtMusicShelfItem.Artist -> WmpYtmArtistRow(item.artist, imageLoader) {
                            dismissKeyboard()
                            actions.onOpenArtist(item.artist.browseId)
                        }
                        is YtMusicShelfItem.Playlist -> WmpYtmPlaylistRow(item.playlist, imageLoader) {
                            dismissKeyboard()
                            actions.onOpenPlaylist(item.playlist.playlistId)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicArtistDetailView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    when {
        state.isLoadingDetail -> WmpYtmStatusPane("Loading artist…", true, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.detailError != null -> WmpYtmStatusPane(state.detailError, false, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.selectedArtist != null -> {
            val artist = state.selectedArtist
            LazyColumn(
                contentPadding = PaddingValues(
                    top = topChromePadding + 12.dp,
                    bottom = bottomChromePadding + 16.dp,
                    start = 12.dp,
                    end = 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().background(WmpYtmSurfaceBg)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = artist.bestThumbnailUrl,
                            contentDescription = artist.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(84.dp),
                            shape = CircleShape,
                            fallbackLabel = artist.name
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(artist.name, fontFamily = OpenSansFamily, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary)
                            artist.subscriberCountText?.let {
                                Text(it, fontFamily = OpenSansFamily, fontSize = 12.sp, color = Win7Tokens.TextSecondary)
                            }
                            if (artist.topSongs.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WmpYtmActionButton(
                                        label = "Play Top Songs",
                                        onClick = { actions.onPlayTracks(artist.topSongs, 0, false) }
                                    )
                                    WmpYtmActionButton(
                                        label = "Shuffle",
                                        onClick = { actions.onPlayTracks(artist.topSongs, 0, true) }
                                    )
                                }
                            }
                        }
                    }
                }
                val topFive = artist.topSongs.take(5)
                if (topFive.isNotEmpty()) {
                    item { Text("Top Songs", fontFamily = OpenSansFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary) }
                    itemsIndexed(topFive) { idx, track ->
                        WmpYtmTrackRow(track, imageLoader) { actions.onPlayTracks(topFive, idx, false) }
                    }
                }
                if (artist.albums.isNotEmpty()) {
                    item { Text("Albums", fontFamily = OpenSansFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(artist.albums, key = { it.browseId }) { album ->
                                WmpYtmCard(
                                    title = album.title,
                                    subtitle = album.year ?: "Album",
                                    imageUrl = album.bestThumbnailUrl,
                                    imageLoader = imageLoader,
                                    circular = false,
                                    onClick = { actions.onOpenAlbum(album.browseId) }
                                )
                            }
                        }
                    }
                }
                if (artist.singles.isNotEmpty()) {
                    item { Text("Singles & EPs", fontFamily = OpenSansFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(artist.singles, key = { it.browseId }) { single ->
                                WmpYtmCard(
                                    title = single.title,
                                    subtitle = single.year ?: "Single",
                                    imageUrl = single.bestThumbnailUrl,
                                    imageLoader = imageLoader,
                                    circular = false,
                                    onClick = { actions.onOpenAlbum(single.browseId) }
                                )
                            }
                        }
                    }
                }
                if (artist.relatedArtists.isNotEmpty()) {
                    item { Text("Fans might also like", fontFamily = OpenSansFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary) }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(artist.relatedArtists, key = { it.browseId }) { rel ->
                                WmpYtmCard(
                                    title = rel.name,
                                    subtitle = rel.subscriberCountText ?: "Artist",
                                    imageUrl = rel.bestThumbnailUrl,
                                    imageLoader = imageLoader,
                                    circular = true,
                                    onClick = { actions.onOpenArtist(rel.browseId) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicAlbumDetailView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    when {
        state.isLoadingDetail -> WmpYtmStatusPane("Loading album…", true, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.detailError != null -> WmpYtmStatusPane(state.detailError, false, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.selectedAlbum != null -> {
            val album = state.selectedAlbum
            LazyColumn(
                contentPadding = PaddingValues(
                    top = topChromePadding + 12.dp,
                    bottom = bottomChromePadding + 16.dp,
                    start = 12.dp,
                    end = 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize().background(WmpYtmSurfaceBg)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = album.bestThumbnailUrl,
                            contentDescription = album.title,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(96.dp),
                            shape = RoundedCornerShape(3.dp),
                            fallbackLabel = album.title
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(album.title, fontFamily = OpenSansFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary)
                            Text(
                                listOfNotNull(album.artist.takeIf { it.isNotBlank() }, album.releaseYear).joinToString(" • "),
                                fontFamily = OpenSansFamily, fontSize = 12.sp, color = Win7Tokens.TextSecondary
                            )
                            val isSaved = state.library.albums.any { it.browseId == album.browseId }
                            if (album.tracks.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WmpYtmActionButton("Play All") { actions.onPlayTracks(album.tracks, 0, false) }
                                    WmpYtmActionButton("Shuffle") { actions.onPlayTracks(album.tracks, 0, true) }
                                    if (state.session.isAuthenticated && !album.audioPlaylistId.isNullOrBlank()) {
                                        WmpYtmActionButton(
                                            label = if (isSaved) "Remove" else "Save",
                                            selected = isSaved
                                        ) {
                                            actions.onToggleSaveAlbum(album)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                itemsIndexed(album.tracks) { idx, track ->
                    WmpYtmTrackRow(track, imageLoader) { actions.onPlayTracks(album.tracks, idx, false) }
                }
            }
        }
    }
}

@Composable
internal fun WmpYtMusicPlaylistDetailView(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: YtMusicDiscoveryActions
) {
    when {
        state.isLoadingDetail -> WmpYtmStatusPane("Loading playlist…", true, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.detailError != null -> WmpYtmStatusPane(state.detailError, false, topChromePadding = topChromePadding, bottomChromePadding = bottomChromePadding)
        state.selectedPlaylist != null -> {
            val playlist = state.selectedPlaylist
            LazyColumn(
                contentPadding = PaddingValues(
                    top = topChromePadding + 12.dp,
                    bottom = bottomChromePadding + 16.dp,
                    start = 12.dp,
                    end = 12.dp
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize().background(WmpYtmSurfaceBg)
            ) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = playlist.bestThumbnailUrl,
                            contentDescription = playlist.title,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(96.dp),
                            shape = RoundedCornerShape(3.dp),
                            fallbackLabel = playlist.title
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(playlist.title, fontFamily = OpenSansFamily, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextPrimary)
                            Text(
                                listOfNotNull(playlist.author, playlist.trackCountText).joinToString(" • "),
                                fontFamily = OpenSansFamily, fontSize = 12.sp, color = Win7Tokens.TextSecondary
                            )
                            if (playlist.tracks.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    WmpYtmActionButton("Play All") { actions.onPlayTracks(playlist.tracks, 0, false) }
                                    WmpYtmActionButton("Shuffle") { actions.onPlayTracks(playlist.tracks, 0, true) }
                                }
                            }
                        }
                    }
                }
                itemsIndexed(playlist.tracks) { idx, track ->
                    WmpYtmTrackRow(track, imageLoader) { actions.onPlayTracks(playlist.tracks, idx, false) }
                }
                if (playlist.continuation != null) {
                    item {
                        WmpYtmActionButton(
                            label = if (state.isLoadingMorePlaylist) "Loading…" else "Load More Tracks",
                            onClick = { if (!state.isLoadingMorePlaylist) actions.onLoadMorePlaylist() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WmpYtmCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    imageLoader: ImageLoader,
    circular: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.width(128.dp),
    decodeSizePx: Int = 220,
    context: android.content.Context? = null
) {
    WmpWin7ExplorerItemSurface(selected = false, onClick = onClick, modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val artShape = if (circular) CircleShape else WmpYtmTileCardShape
            CadenceArtwork(
                artworkUrl = imageUrl,
                contentDescription = title,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .border(1.dp, WmpYtmCoverBorderColor, artShape),
                shape = artShape,
                fallbackLabel = title,
                decodeSizePx = decodeSizePx,
                context = context
            )
            Text(title, fontFamily = OpenSansFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Win7Tokens.TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontFamily = OpenSansFamily, fontSize = 10.sp, color = Win7Tokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WmpYtmTrackRow(track: YtMusicTrackItem, imageLoader: ImageLoader, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CadenceArtwork(track.bestThumbnailUrl, track.title, imageLoader, Modifier.size(40.dp), RoundedCornerShape(2.dp), track.title)
        Column(modifier = Modifier.weight(1f)) {
            Text(track.title, fontFamily = OpenSansFamily, fontSize = 13.sp, color = Win7Tokens.TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(track.artistDisplay, track.durationText).joinToString(" • "), fontFamily = OpenSansFamily, fontSize = 11.sp, color = Win7Tokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WmpYtmAlbumRow(album: YtMusicAlbumItem, imageLoader: ImageLoader, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CadenceArtwork(album.bestThumbnailUrl, album.title, imageLoader, Modifier.size(44.dp), RoundedCornerShape(2.dp), album.title)
        Column(modifier = Modifier.weight(1f)) {
            Text(album.title, fontFamily = OpenSansFamily, fontSize = 13.sp, color = Win7Tokens.TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(album.artistDisplay.takeIf { it.isNotBlank() }, album.year).joinToString(" • "), fontFamily = OpenSansFamily, fontSize = 11.sp, color = Win7Tokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WmpYtmArtistRow(artist: YtMusicArtistItem, imageLoader: ImageLoader, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CadenceArtwork(artist.bestThumbnailUrl, artist.name, imageLoader, Modifier.size(44.dp), CircleShape, artist.name)
        Column(modifier = Modifier.weight(1f)) {
            Text(artist.name, fontFamily = OpenSansFamily, fontSize = 13.sp, color = Win7Tokens.TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
            artist.subscriberCountText?.let {
                Text(it, fontFamily = OpenSansFamily, fontSize = 11.sp, color = Win7Tokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun WmpYtmPlaylistRow(playlist: YtMusicPlaylistItem, imageLoader: ImageLoader, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CadenceArtwork(playlist.bestThumbnailUrl, playlist.title, imageLoader, Modifier.size(44.dp), RoundedCornerShape(2.dp), playlist.title)
        Column(modifier = Modifier.weight(1f)) {
            Text(playlist.title, fontFamily = OpenSansFamily, fontSize = 13.sp, color = Win7Tokens.TextBody, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(playlist.author, playlist.trackCountText).joinToString(" • ").ifBlank { "Playlist" }, fontFamily = OpenSansFamily, fontSize = 11.sp, color = Win7Tokens.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WmpYtmStatusPane(
    label: String,
    isLoading: Boolean,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WmpYtmSurfaceBg)
            .padding(top = topChromePadding, bottom = bottomChromePadding, start = 24.dp, end = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isLoading) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
            Text(label, fontFamily = OpenSansFamily, fontSize = 13.sp, color = Win7Tokens.TextSecondary)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                WmpYtmActionButton(label = actionLabel, onClick = onAction)
            }
        }
    }
}
