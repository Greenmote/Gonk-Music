package com.example.ui.screens.zune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ytmusic.YtMusicUiState

@Composable
internal fun ZuneYtMusicPodcastsView(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lib = state.library
    LaunchedEffect(Unit) {
        if (lib.podcastShelves.isEmpty() && !lib.isLoadingPodcasts) {
            actions.onRefreshPodcasts()
        }
    }
    Column(modifier = modifier.fillMaxSize().background(ZuneColors.Background)) {
        ZuneYtmDetailHeader(title = "podcasts", onBack = onBack)
        when {
            lib.isLoadingPodcasts && lib.podcastShelves.isEmpty() -> ZuneYtMusicLoading(accentColor, "loading podcasts…")
            lib.podcastShelves.isEmpty() -> ZuneYtMusicError(
                message = if (state.session.isAuthenticated) {
                    "no followed podcasts yet."
                } else {
                    "sign in to youtube music to see followed podcasts."
                },
                accentColor = accentColor,
                onRetry = actions.onRefreshPodcasts
            )
            else -> {
                val podItems = lib.podcastShelves.flatMap { it.items }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(podItems, key = { "zune_top_pod_${it.id}" }) { item ->
                        when (item) {
                            is YtMusicShelfItem.Track -> ZuneYtmTrackRow(item.track, imageLoader) { actions.onPlayTrack(item.track, null) }
                            is YtMusicShelfItem.Playlist -> ZuneYtmPlaylistRow(item.playlist, imageLoader) { actions.onOpenPlaylist(item.playlist.playlistId) }
                            is YtMusicShelfItem.Album -> ZuneYtmAlbumRow(item.album, imageLoader) { actions.onOpenAlbum(item.album.browseId) }
                            is YtMusicShelfItem.Artist -> ZuneYtmArtistRow(item.artist, imageLoader) { actions.onOpenArtist(item.artist.browseId) }
                        }
                    }
                }
            }
        }
    }
}

private sealed interface ZuneYtmHomeRow {
    val key: String
    val contentType: String

    data class Header(
        override val key: String,
        val title: String,
        val itemCount: Int
    ) : ZuneYtmHomeRow {
        override val contentType: String get() = "zune_ytm_header"
    }

    data class TrackPairRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : ZuneYtmHomeRow {
        override val contentType: String get() = "zune_ytm_track_pair"
    }

    data class TileQuadRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : ZuneYtmHomeRow {
        override val contentType: String get() = "zune_ytm_tile_quad"
    }

    data class Toggle(
        override val key: String,
        val shelfKey: String,
        val remainingCount: Int,
        val isExpanded: Boolean
    ) : ZuneYtmHomeRow {
        override val contentType: String get() = "zune_ytm_toggle"
    }
}

@Composable
internal fun ZuneYtMusicHomePane(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val home = state.homeFeed
    when {
        home.isLoading && home.isEmpty -> {
            ZuneYtMusicLoading(accentColor = accentColor, label = "loading youtube music…", modifier = modifier)
        }
        home.errorMessage != null && home.isEmpty -> {
            ZuneYtMusicError(
                message = home.errorMessage,
                accentColor = accentColor,
                onRetry = actions.onRefreshHome,
                modifier = modifier
            )
        }
        else -> {
            val context = LocalContext.current
            val listState = rememberLazyListState()
            var expandedShelfKeys by remember { mutableStateOf(emptySet<String>()) }

            // Flatten all shelves into lightweight row-level LazyColumn entries so Compose
            // virtualizes and recycles 1 row (2-4 items) at a time instead of an entire 8-20 item shelf.
            val rows = remember(home.shelves, expandedShelfKeys) {
                buildList<ZuneYtmHomeRow> {
                    home.shelves.forEachIndexed { shelfIdx, shelf ->
                        if (shelf.items.isEmpty()) return@forEachIndexed
                        val shelfKey = "${shelfIdx}_${shelf.title}_${shelf.items.firstOrNull()?.id}"
                        val hasMore = shelf.items.size > 8
                        val isExpanded = shelfKey in expandedShelfKeys
                        val visibleItems = if (hasMore && !isExpanded) shelf.items.take(8) else shelf.items
                        val isTrackShelf = visibleItems.count { it is YtMusicShelfItem.Track } >= (visibleItems.size + 1) / 2

                        add(
                            ZuneYtmHomeRow.Header(
                                key = "hdr_$shelfKey",
                                title = shelf.title,
                                itemCount = shelf.items.size
                            )
                        )
                        if (isTrackShelf) {
                            visibleItems.chunked(2).forEachIndexed { rowIdx, pair ->
                                add(
                                    ZuneYtmHomeRow.TrackPairRow(
                                        key = "tr_${shelfKey}_${rowIdx}_${pair.first().id}",
                                        items = pair
                                    )
                                )
                            }
                        } else {
                            visibleItems.chunked(4).forEachIndexed { rowIdx, quad ->
                                add(
                                    ZuneYtmHomeRow.TileQuadRow(
                                        key = "qd_${shelfKey}_${rowIdx}_${quad.first().id}",
                                        items = quad
                                    )
                                )
                            }
                        }
                        if (hasMore) {
                            add(
                                ZuneYtmHomeRow.Toggle(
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

            // Trigger continuation smoothly when near the end without item-level LaunchedEffects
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
                modifier = modifier.fillMaxSize().background(ZuneColors.Background),
                contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp)
            ) {
                item(key = "zune_ytm_hero_title", contentType = "zune_ytm_hero") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 12.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Text(
                            text = "home",
                            fontFamily = OpenSansFamily,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = (-1.3).sp,
                            color = ZuneColors.TextPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clickable { actions.onRefreshHome() }
                                .padding(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Refresh YouTube Music Home",
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "REFRESH",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                                color = accentColor
                            )
                        }
                    }
                }

                items(
                    items = rows,
                    key = { it.key },
                    contentType = { it.contentType }
                ) { row ->
                    when (row) {
                        is ZuneYtmHomeRow.Header -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.title.lowercase(),
                                    fontFamily = OpenSansFamily,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${row.itemCount}",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ZuneColors.TextMuted,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }

                        is ZuneYtmHomeRow.TrackPairRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.items.forEach { item ->
                                    ZuneYtmCompactHorizontalTile(
                                        item = item,
                                        imageLoader = imageLoader,
                                        context = context,
                                        onClick = { handleZuneYtmItemClick(item, actions) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.items.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        is ZuneYtmHomeRow.TileQuadRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.items.forEach { item ->
                                    ZuneYtmTile(
                                        title = item.title,
                                        subtitle = item.subtitle.ifBlank {
                                            when (item) {
                                                is YtMusicShelfItem.Artist -> "artist"
                                                is YtMusicShelfItem.Playlist -> "playlist"
                                                else -> ""
                                            }
                                        },
                                        imageUrl = item.thumbnailUrl,
                                        imageLoader = imageLoader,
                                        circular = item is YtMusicShelfItem.Artist,
                                        onClick = { handleZuneYtmItemClick(item, actions) },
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

                        is ZuneYtmHomeRow.Toggle -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (row.isExpanded) "show less" else "see more (${row.remainingCount})",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.3.sp,
                                    color = accentColor,
                                    modifier = Modifier
                                        .clickable {
                                            expandedShelfKeys = if (row.isExpanded) {
                                                expandedShelfKeys - row.shelfKey
                                            } else {
                                                expandedShelfKeys + row.shelfKey
                                            }
                                        }
                                        .padding(vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (home.isLoadingMore) {
                    item(key = "zune_ytm_loading_more", contentType = "zune_ytm_loader") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            CircularProgressIndicator(
                                color = accentColor,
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

private fun handleZuneYtmItemClick(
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
private fun ZuneYtmCompactHorizontalTile(
    item: YtMusicShelfItem,
    imageLoader: ImageLoader,
    context: android.content.Context,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(ZuneColors.Surface, RectangleShape)
            .clickable(onClick = onClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CadenceArtwork(
            artworkUrl = item.thumbnailUrl,
            contentDescription = item.title,
            imageLoader = imageLoader,
            modifier = Modifier.size(50.dp),
            shape = if (item is YtMusicShelfItem.Artist) CircleShape else RectangleShape,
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
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    color = ZuneColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun ZuneYtMusicLibraryPane(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val lib = state.library
    Column(modifier = modifier.fillMaxSize().background(ZuneColors.Background)) {
        if (!state.session.isAuthenticated) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
            ) {
                Text(
                    text = "sign in to youtube music",
                    fontFamily = OpenSansFamily,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Light,
                    color = ZuneColors.TextPrimary
                )
                Text(
                    text = "Connect your cookies in Setup to load liked songs, playlists, albums, and artists.",
                    fontFamily = OpenSansFamily,
                    fontSize = 13.sp,
                    color = ZuneColors.TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "open setup",
                    fontFamily = OpenSansFamily,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    modifier = Modifier.clickable { actions.onOpenSetup() }.padding(vertical = 6.dp)
                )
            }
            return
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            YtMusicLibrarySubTab.entries.forEach { tab ->
                val selected = lib.selectedTab == tab
                Text(
                    text = tab.label.lowercase(),
                    fontFamily = OpenSansFamily,
                    fontSize = 18.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Light,
                    color = if (selected) accentColor else ZuneColors.TextSecondary,
                    modifier = Modifier.clickable { actions.onSelectLibraryTab(tab) }
                )
            }
        }

        when {
            lib.isLoading -> ZuneYtMusicLoading(accentColor = accentColor, label = "syncing library…")
            lib.errorMessage != null -> ZuneYtMusicError(
                message = lib.errorMessage,
                accentColor = accentColor,
                onRetry = actions.onRefreshLibrary
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                when (lib.selectedTab) {
                    YtMusicLibrarySubTab.LIKED_SONGS -> {
                        itemsIndexed(lib.likedSongs) { idx, track ->
                            ZuneYtmTrackRow(
                                track = track,
                                imageLoader = imageLoader,
                                onClick = { actions.onPlayTracks(lib.likedSongs, idx, false) }
                            )
                        }
                    }
                    YtMusicLibrarySubTab.PLAYLISTS -> {
                        items(lib.playlists) { pl ->
                            ZuneYtmPlaylistRow(pl, imageLoader) { actions.onOpenPlaylist(pl.playlistId) }
                        }
                    }
                    YtMusicLibrarySubTab.ALBUMS -> {
                        items(lib.albums) { album ->
                            ZuneYtmAlbumRow(album, imageLoader) { actions.onOpenAlbum(album.browseId) }
                        }
                    }
                    YtMusicLibrarySubTab.ARTISTS -> {
                        items(lib.artists) { artist ->
                            ZuneYtmArtistRow(artist, imageLoader) { actions.onOpenArtist(artist.browseId) }
                        }
                    }
                    YtMusicLibrarySubTab.PODCASTS -> {
                        val podItems = lib.podcastShelves.flatMap { it.items }
                        items(podItems, key = { "zune_pod_${it.id}" }) { item ->
                            when (item) {
                                is YtMusicShelfItem.Track -> ZuneYtmTrackRow(item.track, imageLoader) { actions.onPlayTrack(item.track, null) }
                                is YtMusicShelfItem.Playlist -> ZuneYtmPlaylistRow(item.playlist, imageLoader) { actions.onOpenPlaylist(item.playlist.playlistId) }
                                is YtMusicShelfItem.Album -> ZuneYtmAlbumRow(item.album, imageLoader) { actions.onOpenAlbum(item.album.browseId) }
                                is YtMusicShelfItem.Artist -> ZuneYtmArtistRow(item.artist, imageLoader) { actions.onOpenArtist(item.artist.browseId) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZuneYtMusicSearchPane(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val results = state.searchResults
    Column(modifier = modifier.fillMaxSize().background(ZuneColors.Background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            YtMusicSearchFilter.entries.forEach { filter ->
                val selected = state.searchFilter == filter
                Text(
                    text = filter.label.lowercase(),
                    fontFamily = OpenSansFamily,
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Light,
                    color = if (selected) accentColor else ZuneColors.TextSecondary,
                    modifier = Modifier.clickable { actions.onSelectSearchFilter(filter) }
                )
            }
        }

        if (state.searchSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.searchSuggestions.take(12).forEach { suggestion ->
                    val keyboardController = LocalSoftwareKeyboardController.current
                    val focusManager = LocalFocusManager.current
                    Text(
                        text = suggestion,
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = ZuneColors.TextPrimary,
                        modifier = Modifier
                            .background(ZuneColors.Surface, RoundedCornerShape(4.dp))
                            .clickable {
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                                actions.onSubmitSearch(suggestion)
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        val keyboardController = LocalSoftwareKeyboardController.current
        val focusManager = LocalFocusManager.current
        val dismissKeyboard = {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
        when {
            results.isLoading -> ZuneYtMusicLoading(accentColor = accentColor, label = "searching…")
            results.errorMessage != null -> ZuneYtMusicError(
                message = results.errorMessage,
                accentColor = accentColor,
                onRetry = { actions.onSubmitSearch(state.searchQuery) }
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(results.items, key = { it.id }) { item ->
                    when (item) {
                        is YtMusicShelfItem.Track -> ZuneYtmTrackRow(item.track, imageLoader) {
                            dismissKeyboard()
                            actions.onPlayTrack(item.track, null)
                        }
                        is YtMusicShelfItem.Album -> ZuneYtmAlbumRow(item.album, imageLoader) {
                            dismissKeyboard()
                            actions.onOpenAlbum(item.album.browseId)
                        }
                        is YtMusicShelfItem.Artist -> ZuneYtmArtistRow(item.artist, imageLoader) {
                            dismissKeyboard()
                            actions.onOpenArtist(item.artist.browseId)
                        }
                        is YtMusicShelfItem.Playlist -> ZuneYtmPlaylistRow(item.playlist, imageLoader) {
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
internal fun ZuneYtMusicArtistDetailOverlay(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(ZuneColors.Background).statusBarsPadding()) {
        ZuneYtmDetailHeader(title = state.selectedArtist?.name ?: "artist", onBack = onBack)
        when {
            state.isLoadingDetail -> ZuneYtMusicLoading(accentColor, "loading artist…")
            state.detailError != null -> ZuneYtMusicError(state.detailError, accentColor, onBack)
            state.selectedArtist != null -> {
                val artist = state.selectedArtist
                LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            CadenceArtwork(
                                artworkUrl = artist.bestThumbnailUrl,
                                contentDescription = artist.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(120.dp),
                                shape = CircleShape,
                                fallbackLabel = artist.name
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = artist.name,
                                fontFamily = OpenSansFamily,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary
                            )
                            artist.subscriberCountText?.let {
                                Text(
                                    text = it,
                                    fontFamily = OpenSansFamily,
                                    fontSize = 13.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                            if (artist.topSongs.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    Text(
                                        text = "play top songs",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(artist.topSongs, 0, false)
                                        }
                                    )
                                    Text(
                                        text = "shuffle",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = ZuneColors.TextPrimary,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(artist.topSongs, 0, true)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    val topFive = artist.topSongs.take(5)
                    if (topFive.isNotEmpty()) {
                        item { ZuneYtmSectionHeader("top songs") }
                        itemsIndexed(topFive) { idx, track ->
                            ZuneYtmTrackRow(track, imageLoader) {
                                actions.onPlayTracks(topFive, idx, false)
                            }
                        }
                    }
                    if (artist.albums.isNotEmpty()) {
                        item { ZuneYtmSectionHeader("albums") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.albums, key = { it.browseId }) { album ->
                                    ZuneYtmTile(
                                        title = album.title,
                                        subtitle = album.year ?: "Album",
                                        imageUrl = album.bestThumbnailUrl,
                                        imageLoader = imageLoader,
                                        circular = false,
                                        onClick = { actions.onOpenAlbum(album.browseId) },
                                        modifier = Modifier.width(136.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (artist.singles.isNotEmpty()) {
                        item { ZuneYtmSectionHeader("singles & eps") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.singles, key = { it.browseId }) { single ->
                                    ZuneYtmTile(
                                        title = single.title,
                                        subtitle = single.year ?: "Single",
                                        imageUrl = single.bestThumbnailUrl,
                                        imageLoader = imageLoader,
                                        circular = false,
                                        onClick = { actions.onOpenAlbum(single.browseId) },
                                        modifier = Modifier.width(136.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (artist.relatedArtists.isNotEmpty()) {
                        item { ZuneYtmSectionHeader("fans might also like") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.relatedArtists, key = { it.browseId }) { rel ->
                                    ZuneYtmTile(
                                        title = rel.name,
                                        subtitle = rel.subscriberCountText ?: "Artist",
                                        imageUrl = rel.bestThumbnailUrl,
                                        imageLoader = imageLoader,
                                        circular = true,
                                        onClick = { actions.onOpenArtist(rel.browseId) },
                                        modifier = Modifier.width(136.dp)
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
internal fun ZuneYtMusicAlbumDetailOverlay(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(ZuneColors.Background).statusBarsPadding()) {
        ZuneYtmDetailHeader(title = state.selectedAlbum?.title ?: "album", onBack = onBack)
        when {
            state.isLoadingDetail -> ZuneYtMusicLoading(accentColor, "loading album…")
            state.detailError != null -> ZuneYtMusicError(state.detailError, accentColor, onBack)
            state.selectedAlbum != null -> {
                val album = state.selectedAlbum
                LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            CadenceArtwork(
                                artworkUrl = album.bestThumbnailUrl,
                                contentDescription = album.title,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(160.dp),
                                shape = RectangleShape,
                                fallbackLabel = album.title
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = album.title,
                                fontFamily = OpenSansFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary
                            )
                            Text(
                                text = listOfNotNull(album.artist.takeIf { it.isNotBlank() }, album.releaseYear).joinToString(" • "),
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary
                            )
                            val isSaved = state.library.albums.any { it.browseId == album.browseId }
                            if (album.tracks.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    Text(
                                        text = "play all",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(album.tracks, 0, false)
                                        }
                                    )
                                    Text(
                                        text = "shuffle",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = ZuneColors.TextPrimary,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(album.tracks, 0, true)
                                        }
                                    )
                                    if (state.session.isAuthenticated && !album.audioPlaylistId.isNullOrBlank()) {
                                        Text(
                                            text = if (isSaved) "remove" else "save",
                                            fontFamily = OpenSansFamily,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Normal,
                                            color = if (isSaved) ZuneColors.TextSecondary else accentColor,
                                            modifier = Modifier.clickable {
                                                actions.onToggleSaveAlbum(album)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    itemsIndexed(album.tracks) { idx, track ->
                        ZuneYtmTrackRow(track, imageLoader) {
                            actions.onPlayTracks(album.tracks, idx, false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZuneYtMusicPlaylistDetailOverlay(
    state: YtMusicUiState,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().background(ZuneColors.Background).statusBarsPadding()) {
        ZuneYtmDetailHeader(title = state.selectedPlaylist?.title ?: "playlist", onBack = onBack)
        when {
            state.isLoadingDetail -> ZuneYtMusicLoading(accentColor, "loading playlist…")
            state.detailError != null -> ZuneYtMusicError(state.detailError, accentColor, onBack)
            state.selectedPlaylist != null -> {
                val playlist = state.selectedPlaylist
                LazyColumn(contentPadding = PaddingValues(bottom = 120.dp)) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                            CadenceArtwork(
                                artworkUrl = playlist.bestThumbnailUrl,
                                contentDescription = playlist.title,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(160.dp),
                                shape = RectangleShape,
                                fallbackLabel = playlist.title
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = playlist.title,
                                fontFamily = OpenSansFamily,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary
                            )
                            Text(
                                text = listOfNotNull(playlist.author, playlist.trackCountText).joinToString(" • "),
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary
                            )
                            if (playlist.tracks.isNotEmpty()) {
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    Text(
                                        text = "play all",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentColor,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(playlist.tracks, 0, false)
                                        }
                                    )
                                    Text(
                                        text = "shuffle",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal,
                                        color = ZuneColors.TextPrimary,
                                        modifier = Modifier.clickable {
                                            actions.onPlayTracks(playlist.tracks, 0, true)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(playlist.tracks) { idx, track ->
                        ZuneYtmTrackRow(track, imageLoader) {
                            actions.onPlayTracks(playlist.tracks, idx, false)
                        }
                    }
                    if (playlist.continuation != null) {
                        item {
                            Text(
                                text = if (state.isLoadingMorePlaylist) "loading more…" else "load more tracks",
                                fontFamily = OpenSansFamily,
                                fontSize = 15.sp,
                                color = accentColor,
                                modifier = Modifier
                                    .clickable(enabled = !state.isLoadingMorePlaylist) {
                                        actions.onLoadMorePlaylist()
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZuneYtmDetailHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = ZuneColors.TextPrimary
            )
        }
        Text(
            text = title.lowercase(),
            fontFamily = OpenSansFamily,
            fontSize = 18.sp,
            fontWeight = FontWeight.Light,
            color = ZuneColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ZuneYtmSectionHeader(label: String) {
    Text(
        text = label,
        fontFamily = OpenSansFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.Light,
        color = ZuneColors.TextSecondary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
    )
}

@Composable
private fun ZuneYtmTile(
    title: String,
    subtitle: String,
    imageUrl: String?,
    imageLoader: ImageLoader,
    circular: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    decodeSizePx: Int = 220,
    context: android.content.Context? = null
) {
    Column(
        modifier = modifier.clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        CadenceArtwork(
            artworkUrl = imageUrl,
            contentDescription = title,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            shape = if (circular) CircleShape else RectangleShape,
            fallbackLabel = title,
            decodeSizePx = decodeSizePx,
            context = context
        )
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = ZuneColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            fontFamily = OpenSansFamily,
            fontSize = 11.sp,
            color = ZuneColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ZuneYtmTrackRow(
    track: YtMusicTrackItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CadenceArtwork(
            artworkUrl = track.bestThumbnailUrl,
            contentDescription = track.title,
            imageLoader = imageLoader,
            modifier = Modifier.size(44.dp),
            shape = RectangleShape,
            fallbackLabel = track.title
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontFamily = OpenSansFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(track.artistDisplay, track.durationText).joinToString(" • "),
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ZuneYtmAlbumRow(
    album: YtMusicAlbumItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CadenceArtwork(
            artworkUrl = album.bestThumbnailUrl,
            contentDescription = album.title,
            imageLoader = imageLoader,
            modifier = Modifier.size(48.dp),
            shape = RectangleShape,
            fallbackLabel = album.title
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = album.title,
                fontFamily = OpenSansFamily,
                fontSize = 15.sp,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(album.artistDisplay.takeIf { it.isNotBlank() }, album.year).joinToString(" • "),
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ZuneYtmArtistRow(
    artist: YtMusicArtistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CadenceArtwork(
            artworkUrl = artist.bestThumbnailUrl,
            contentDescription = artist.name,
            imageLoader = imageLoader,
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            fallbackLabel = artist.name
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = artist.name,
                fontFamily = OpenSansFamily,
                fontSize = 15.sp,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            artist.subscriberCountText?.let {
                Text(
                    text = it,
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    color = ZuneColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ZuneYtmPlaylistRow(
    playlist: YtMusicPlaylistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CadenceArtwork(
            artworkUrl = playlist.bestThumbnailUrl,
            contentDescription = playlist.title,
            imageLoader = imageLoader,
            modifier = Modifier.size(48.dp),
            shape = RectangleShape,
            fallbackLabel = playlist.title
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                fontFamily = OpenSansFamily,
                fontSize = 15.sp,
                color = ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(playlist.author, playlist.trackCountText).joinToString(" • ").ifBlank { "playlist" },
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ZuneYtMusicLoading(
    accentColor: Color,
    label: String,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize().background(ZuneColors.Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(color = accentColor, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            Text(
                text = label,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                color = ZuneColors.TextSecondary
            )
        }
    }
}

@Composable
private fun ZuneYtMusicError(
    message: String,
    accentColor: Color,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize().background(ZuneColors.Background).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = message,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                color = ZuneColors.TextSecondary
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .border(1.dp, accentColor, RectangleShape)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, tint = accentColor, modifier = Modifier.size(16.dp))
                Text("retry", fontFamily = OpenSansFamily, fontSize = 13.sp, color = accentColor)
            }
        }
    }
}
