package com.example.ui.screens.ytmusic

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.ui.components.CadenceArtwork
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicLibrarySubTab
import com.example.ytmusic.YtMusicSearchFilter
import com.example.ytmusic.YtMusicShelfItem
import com.example.ytmusic.YtMusicTrackItem
import com.example.ytmusic.YtMusicUiState

private val YtmPillShape = RoundedCornerShape(12.dp)
private val YtmCardShape = RoundedCornerShape(10.dp)
private val YtmChipShape = RoundedCornerShape(999.dp)

private sealed interface AndroidYtmHomeRow {
    val key: String
    val contentType: String

    data class Header(
        override val key: String,
        val title: String,
        val itemCount: Int
    ) : AndroidYtmHomeRow {
        override val contentType: String get() = "android_ytm_header"
    }

    data class QuickPickPairRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : AndroidYtmHomeRow {
        override val contentType: String get() = "android_ytm_pill_pair"
    }

    data class CoverQuadRow(
        override val key: String,
        val items: List<YtMusicShelfItem>
    ) : AndroidYtmHomeRow {
        override val contentType: String get() = "android_ytm_cover_quad"
    }

    data class Toggle(
        override val key: String,
        val shelfKey: String,
        val remainingCount: Int,
        val isExpanded: Boolean
    ) : AndroidYtmHomeRow {
        override val contentType: String get() = "android_ytm_toggle"
    }
}

@Composable
fun YtMusicHomeContent(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val home = state.homeFeed
    when {
        home.isLoading && home.isEmpty -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Loading YouTube Music…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        home.errorMessage != null && home.isEmpty -> {
            YtMusicErrorState(
                message = home.errorMessage,
                onRetry = actions.onRefreshHome,
                modifier = modifier
            )
        }

        home.isEmpty -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "No YouTube Music shelves yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FilledTonalButton(onClick = actions.onRefreshHome) {
                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Load Home")
                    }
                }
            }
        }

        else -> {
            val context = LocalContext.current
            val listState = rememberLazyListState()
            var expandedShelfKeys by remember { mutableStateOf(emptySet<String>()) }

            // Pre-flatten shelves into individual row items so LazyColumn composes & recycles
            // 1 lightweight row at a time with full contentType reuse.
            val rows = remember(home.shelves, expandedShelfKeys) {
                buildList<AndroidYtmHomeRow> {
                    home.shelves.forEachIndexed { shelfIdx, shelf ->
                        if (shelf.items.isEmpty()) return@forEachIndexed
                        val shelfKey = "${shelfIdx}_${shelf.title}_${shelf.items.firstOrNull()?.id}"
                        val hasMore = shelf.items.size > 8
                        val isExpanded = shelfKey in expandedShelfKeys
                        val visibleItems = if (hasMore && !isExpanded) shelf.items.take(8) else shelf.items
                        val isTrackShelf = visibleItems.count { it is YtMusicShelfItem.Track } >= (visibleItems.size + 1) / 2

                        add(
                            AndroidYtmHomeRow.Header(
                                key = "hdr_$shelfKey",
                                title = shelf.title,
                                itemCount = shelf.items.size
                            )
                        )
                        if (isTrackShelf) {
                            visibleItems.chunked(2).forEachIndexed { rowIdx, pair ->
                                add(
                                    AndroidYtmHomeRow.QuickPickPairRow(
                                        key = "qp_${shelfKey}_${rowIdx}_${pair.first().id}",
                                        items = pair
                                    )
                                )
                            }
                        } else {
                            visibleItems.chunked(4).forEachIndexed { rowIdx, quad ->
                                add(
                                    AndroidYtmHomeRow.CoverQuadRow(
                                        key = "qd_${shelfKey}_${rowIdx}_${quad.first().id}",
                                        items = quad
                                    )
                                )
                            }
                        }
                        if (hasMore) {
                            add(
                                AndroidYtmHomeRow.Toggle(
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
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp, top = 4.dp)
            ) {
                items(
                    items = rows,
                    key = { it.key },
                    contentType = { it.contentType }
                ) { row ->
                    when (row) {
                        is AndroidYtmHomeRow.Header -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = YtmChipShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                                ) {
                                    Text(
                                        text = "${row.itemCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        is AndroidYtmHomeRow.QuickPickPairRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.items.forEach { item ->
                                    YtMusicQuickPickPillCard(
                                        item = item,
                                        imageLoader = imageLoader,
                                        context = context,
                                        onClick = { handleShelfItemClick(item, actions) },
                                        onLongClick = shelfLongClick(item, actions),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (row.items.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        is AndroidYtmHomeRow.CoverQuadRow -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                row.items.forEach { item ->
                                    YtMusicShelfCard(
                                        item = item,
                                        imageLoader = imageLoader,
                                        onClick = { handleShelfItemClick(item, actions) },
                                        onLongClick = shelfLongClick(item, actions),
                                        modifier = Modifier.weight(1f),
                                        decodeSizePx = 192,
                                        context = context
                                    )
                                }
                                repeat(4 - row.items.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        is AndroidYtmHomeRow.Toggle -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Surface(
                                    shape = YtmChipShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .clip(YtmChipShape)
                                        .clickable {
                                            expandedShelfKeys = if (row.isExpanded) {
                                                expandedShelfKeys - row.shelfKey
                                            } else {
                                                expandedShelfKeys + row.shelfKey
                                            }
                                        }
                                ) {
                                    Text(
                                        text = if (row.isExpanded) "Show less" else "See more (${row.remainingCount})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (home.isLoadingMore) {
                    item(key = "load_more_home_spinner", contentType = "android_ytm_loader") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YtMusicQuickPickPillCard(
    item: YtMusicShelfItem,
    imageLoader: ImageLoader,
    context: android.content.Context,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isArtist = item is YtMusicShelfItem.Artist
    Row(
        modifier = modifier
            .clip(YtmPillShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CadenceArtwork(
            artworkUrl = item.thumbnailUrl,
            contentDescription = item.title,
            imageLoader = imageLoader,
            modifier = Modifier.size(52.dp),
            shape = if (isArtist) CircleShape else YtmPillShape,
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
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun YtMusicSearchResultsContent(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    Column(modifier = modifier.fillMaxSize()) {
        // Filter pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YtMusicSearchFilter.entries.forEach { filter ->
                FilterChip(
                    selected = state.searchFilter == filter,
                    onClick = { actions.onSelectSearchFilter(filter) },
                    label = { Text(filter.label) }
                )
            }
        }

        // Prioritized suggestions row (kept visible so users can refine after results arrive)
        if (state.searchSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.searchSuggestions.take(12).forEach { suggestion ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                                actions.onSubmitSearch(suggestion)
                            }
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        val results = state.searchResults
        when {
            results.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            results.errorMessage != null -> {
                YtMusicErrorState(
                    message = results.errorMessage,
                    onRetry = { actions.onSubmitSearch(state.searchQuery) }
                )
            }

            results.isEmpty -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.searchQuery.isBlank()) {
                            "Search YouTube Music songs, videos, artists, albums, or playlists."
                        } else {
                            "No results found for \"${state.searchQuery}\"."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    items(results.items, key = { it.id }) { item ->
                        YtMusicUniformListRow(
                            item = item,
                            imageLoader = imageLoader,
                            onClick = {
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                                handleShelfItemClick(item, actions)
                            },
                            onLongClick = shelfLongClick(item, actions)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun YtMusicPlaylistsContent(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val lib = state.library
    if (!state.session.isAuthenticated) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "Sign in to view your YouTube Music playlists",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = actions.onOpenSetup,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = CircleShape
                ) {
                    Text("Sign in with YouTube")
                }
            }
        }
        return
    }

    when {
        lib.isLoading && lib.playlists.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
        lib.playlists.isEmpty() -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "No playlists found.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = actions.onRefreshLibrary) {
                        Text("Refresh")
                    }
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp)
            ) {
                items(lib.playlists, key = { it.playlistId }) { pl ->
                    YtMusicUniformListRow(
                        item = YtMusicShelfItem.Playlist(pl),
                        imageLoader = imageLoader,
                        onClick = { actions.onOpenPlaylist(pl.playlistId) }
                    )
                }
            }
        }
    }
}

@Composable
fun YtMusicLibraryContent(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val lib = state.library
    if (!state.session.isAuthenticated) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "Connect YouTube Music Library",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Sign in with your Google account to view your Liked Songs, Saved Playlists, Library Albums, Artists, and personalized mixes.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = actions.onOpenSetup,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                    shape = CircleShape
                ) {
                    Text("Sign in with YouTube")
                }
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YtMusicLibrarySubTab.entries.forEach { tab ->
                FilterChip(
                    selected = lib.selectedTab == tab,
                    onClick = { actions.onSelectLibraryTab(tab) },
                    label = { Text(tab.label) }
                )
            }
            TextButton(onClick = actions.onRefreshLibrary) {
                Text("Refresh")
            }
        }

        when {
            lib.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            lib.errorMessage != null -> {
                YtMusicErrorState(
                    message = lib.errorMessage,
                    onRetry = actions.onRefreshLibrary
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    when (lib.selectedTab) {
                        YtMusicLibrarySubTab.LIKED_SONGS -> {
                            if (lib.likedSongs.isEmpty()) {
                                item { YtMusicEmptyRow("No liked songs found.") }
                            } else {
                                itemsIndexed(lib.likedSongs, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                                    YtMusicTrackRow(
                                        track = track,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onPlayTracks(lib.likedSongs, idx, false) },
                                        onLongClick = { actions.onLongPressTrack(track) }
                                    )
                                }
                            }
                        }

                        YtMusicLibrarySubTab.PLAYLISTS -> {
                            if (lib.playlists.isEmpty()) {
                                item { YtMusicEmptyRow("No saved playlists found.") }
                            } else {
                                items(lib.playlists, key = { it.playlistId }) { playlist ->
                                    val shelfItem = YtMusicShelfItem.Playlist(playlist)
                                    YtMusicUniformListRow(
                                        item = shelfItem,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenPlaylist(playlist.playlistId) }
                                    )
                                }
                            }
                        }

                        YtMusicLibrarySubTab.ALBUMS -> {
                            if (lib.albums.isEmpty()) {
                                item { YtMusicEmptyRow("No saved albums found.") }
                            } else {
                                items(lib.albums, key = { it.browseId }) { album ->
                                    val shelfItem = YtMusicShelfItem.Album(album)
                                    YtMusicUniformListRow(
                                        item = shelfItem,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenAlbum(album.browseId) },
                                        onLongClick = { actions.onLongPressAlbum(album) }
                                    )
                                }
                            }
                        }

                        YtMusicLibrarySubTab.ARTISTS -> {
                            if (lib.artists.isEmpty()) {
                                item { YtMusicEmptyRow("No library artists found.") }
                            } else {
                                items(lib.artists, key = { it.browseId }) { artist ->
                                    val shelfItem = YtMusicShelfItem.Artist(artist)
                                    YtMusicUniformListRow(
                                        item = shelfItem,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenArtist(artist.browseId) }
                                    )
                                }
                            }
                        }

                        YtMusicLibrarySubTab.PODCASTS -> {
                            when {
                                lib.isLoadingPodcasts && lib.podcastShelves.isEmpty() -> {
                                    item {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                                lib.podcastShelves.isEmpty() -> {
                                    item { YtMusicEmptyRow("No podcasts found.") }
                                }
                                else -> {
                                    lib.podcastShelves.forEach { shelf ->
                                        item(key = "pod_hdr_${shelf.title}") {
                                            SectionHeader(shelf.title)
                                        }
                                        items(shelf.items, key = { "pod_${shelf.title}_${it.id}" }) { item ->
                                            YtMusicUniformListRow(
                                                item = item,
                                                imageLoader = imageLoader,
                                                onClick = { handleShelfItemClick(item, actions) },
                                                onLongClick = shelfLongClick(item, actions)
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
    }
}

@Composable
fun YtMusicPodcastsContent(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val lib = state.library
    LaunchedEffect(Unit) {
        if (lib.podcastShelves.isEmpty() && !lib.isLoadingPodcasts) {
            actions.onRefreshPodcasts()
        }
    }
    when {
        lib.isLoadingPodcasts && lib.podcastShelves.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
        lib.podcastShelves.isEmpty() -> {
            Column(
                modifier = modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (state.session.isAuthenticated) {
                        "No followed podcasts yet."
                    } else {
                        "Sign in to YouTube Music to see podcasts you follow."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(onClick = actions.onRefreshPodcasts) {
                    Text("Refresh")
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                lib.podcastShelves.forEach { shelf ->
                    item(key = "top_pod_hdr_${shelf.title}") {
                        SectionHeader(shelf.title)
                    }
                    items(shelf.items, key = { "top_pod_${shelf.title}_${it.id}" }) { item ->
                        YtMusicUniformListRow(
                            item = item,
                            imageLoader = imageLoader,
                            onClick = { handleShelfItemClick(item, actions) },
                            onLongClick = shelfLongClick(item, actions)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun YtMusicArtistDetailScreen(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        DetailTopBar(title = state.selectedArtist?.name ?: "Artist", onBack = onBack)
        when {
            state.isLoadingDetail -> LoadingBox()
            state.detailError != null -> YtMusicErrorState(message = state.detailError, onRetry = onBack)
            state.selectedArtist != null -> {
                val artist = state.selectedArtist
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = artist.bestThumbnailUrl,
                                contentDescription = artist.name,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(136.dp)
                                    .clip(CircleShape)
                            )
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            artist.subscriberCountText?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (artist.topSongs.isNotEmpty()) {
                                Button(
                                    onClick = { actions.onPlayTracks(artist.topSongs, 0, true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                    shape = CircleShape
                                ) {
                                    Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Shuffle Top Songs")
                                }
                            }
                        }
                    }

                    val topFive = artist.topSongs.take(5)
                    if (topFive.isNotEmpty()) {
                        item {
                            SectionHeader("Top Songs")
                        }
                        itemsIndexed(topFive, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                            YtMusicTrackRow(
                                track = track,
                                imageLoader = imageLoader,
                                onClick = { actions.onPlayTracks(topFive, idx, false) },
                                onLongClick = { actions.onLongPressTrack(track) }
                            )
                        }
                    }

                    if (artist.albums.isNotEmpty()) {
                        item { SectionHeader("Albums") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.albums, key = { it.browseId }) { album ->
                                    val item = YtMusicShelfItem.Album(album)
                                    YtMusicShelfCard(
                                        item = item,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenAlbum(album.browseId) },
                                        modifier = Modifier.width(148.dp),
                                        onLongClick = { actions.onLongPressAlbum(album) }
                                    )
                                }
                            }
                        }
                    }

                    if (artist.singles.isNotEmpty()) {
                        item { SectionHeader("Singles & EPs") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.singles, key = { it.browseId }) { single ->
                                    val item = YtMusicShelfItem.Album(single)
                                    YtMusicShelfCard(
                                        item = item,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenAlbum(single.browseId) },
                                        modifier = Modifier.width(148.dp),
                                        onLongClick = { actions.onLongPressAlbum(single) }
                                    )
                                }
                            }
                        }
                    }

                    if (artist.relatedArtists.isNotEmpty()) {
                        item { SectionHeader("Fans might also like") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artist.relatedArtists, key = { it.browseId }) { rel ->
                                    val item = YtMusicShelfItem.Artist(rel)
                                    YtMusicShelfCard(
                                        item = item,
                                        imageLoader = imageLoader,
                                        onClick = { actions.onOpenArtist(rel.browseId) },
                                        modifier = Modifier.width(148.dp)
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
fun YtMusicAlbumDetailScreen(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        DetailTopBar(title = state.selectedAlbum?.title ?: "Album", onBack = onBack)
        when {
            state.isLoadingDetail -> LoadingBox()
            state.detailError != null -> YtMusicErrorState(message = state.detailError, onRetry = onBack)
            state.selectedAlbum != null -> {
                val album = state.selectedAlbum
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = album.bestThumbnailUrl,
                                contentDescription = album.title,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(180.dp)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                            Text(
                                text = album.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = listOfNotNull(album.artist.takeIf { it.isNotBlank() }, album.releaseYear)
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val isSaved = state.library.albums.any { it.browseId == album.browseId }
                            if (album.tracks.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { actions.onPlayTracks(album.tracks, 0, false) },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                        shape = CircleShape
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play")
                                    }
                                    FilledTonalButton(
                                        onClick = { actions.onPlayTracks(album.tracks, 0, true) },
                                        shape = CircleShape
                                    ) {
                                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Shuffle")
                                    }
                                }
                            }
                            if (state.session.isAuthenticated && !album.audioPlaylistId.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { actions.onToggleSaveAlbum(album) },
                                    shape = CircleShape
                                ) {
                                    Text(if (isSaved) "Remove from Library" else "Add to Library")
                                }
                            }
                        }
                    }

                    itemsIndexed(album.tracks, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                        YtMusicTrackRow(
                            track = track,
                            imageLoader = imageLoader,
                            indexLabel = "${idx + 1}",
                            onClick = { actions.onPlayTracks(album.tracks, idx, false) },
                            onLongClick = { actions.onLongPressTrack(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun YtMusicPlaylistDetailScreen(
    state: YtMusicUiState,
    imageLoader: ImageLoader,
    actions: YtMusicDiscoveryActions,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        DetailTopBar(title = state.selectedPlaylist?.title ?: "Playlist", onBack = onBack)
        when {
            state.isLoadingDetail -> LoadingBox()
            state.detailError != null -> YtMusicErrorState(message = state.detailError, onRetry = onBack)
            state.selectedPlaylist != null -> {
                val playlist = state.selectedPlaylist
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 120.dp)
                ) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = playlist.bestThumbnailUrl,
                                contentDescription = playlist.title,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .size(164.dp)
                                    .clip(RoundedCornerShape(18.dp))
                            )
                            Text(
                                text = playlist.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = listOfNotNull(playlist.author, playlist.trackCountText)
                                    .joinToString(" • "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (playlist.tracks.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { actions.onPlayTracks(playlist.tracks, 0, false) },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
                                        shape = CircleShape
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play")
                                    }
                                    FilledTonalButton(
                                        onClick = { actions.onPlayTracks(playlist.tracks, 0, true) },
                                        shape = CircleShape
                                    ) {
                                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Shuffle")
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(playlist.tracks, key = { idx, t -> "${t.videoId}_$idx" }) { idx, track ->
                        YtMusicTrackRow(
                            track = track,
                            imageLoader = imageLoader,
                            onClick = { actions.onPlayTracks(playlist.tracks, idx, false) },
                            onLongClick = { actions.onLongPressTrack(track) }
                        )
                    }

                    if (playlist.continuation != null) {
                        item(key = "load_more_playlist") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.isLoadingMorePlaylist) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                } else {
                                    FilledTonalButton(onClick = actions.onLoadMorePlaylist, shape = CircleShape) {
                                        Text("Load more tracks")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YtMusicShelfCard(
    item: YtMusicShelfItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    decodeSizePx: Int = 220,
    context: android.content.Context? = null
) {
    val isArtist = item is YtMusicShelfItem.Artist
    Column(
        modifier = modifier
            .clip(YtmCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CadenceArtwork(
            artworkUrl = item.thumbnailUrl,
            contentDescription = item.title,
            imageLoader = imageLoader,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = if (isArtist) CircleShape else YtmCardShape,
            fallbackLabel = item.title,
            decodeSizePx = decodeSizePx,
            context = context
        )
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YtMusicUniformListRow(
    item: YtMusicShelfItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val isArtist = item is YtMusicShelfItem.Artist
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CadenceArtwork(
            artworkUrl = item.thumbnailUrl,
            contentDescription = item.title,
            imageLoader = imageLoader,
            modifier = Modifier
                .size(52.dp)
                .clip(if (isArtist) CircleShape else RoundedCornerShape(10.dp))
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val kindIcon = when (item) {
            is YtMusicShelfItem.Track -> Icons.Outlined.MusicNote
            is YtMusicShelfItem.Album -> Icons.Outlined.Album
            is YtMusicShelfItem.Artist -> Icons.Outlined.Person
            is YtMusicShelfItem.Playlist -> Icons.Outlined.QueueMusic
        }
        Icon(
            imageVector = kindIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YtMusicTrackRow(
    track: YtMusicTrackItem,
    imageLoader: ImageLoader,
    indexLabel: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (track.isPlayable) 1f else 0.45f)
            .combinedClickable(
                enabled = track.isPlayable,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (indexLabel != null) {
            Text(
                text = indexLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(24.dp),
                textAlign = TextAlign.Center
            )
        } else {
            CadenceArtwork(
                artworkUrl = track.bestThumbnailUrl,
                contentDescription = track.title,
                imageLoader = imageLoader,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = track.artistDisplay,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        track.durationText?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DetailTopBar(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
}

@Composable
private fun LoadingBox() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun YtMusicEmptyRow(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun YtMusicErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
            FilledTonalButton(onClick = onRetry, shape = CircleShape) {
                Text("Retry")
            }
        }
    }
}

private fun handleShelfItemClick(item: YtMusicShelfItem, actions: YtMusicDiscoveryActions) {
    when (item) {
        is YtMusicShelfItem.Track -> actions.onPlayTrack(item.track, null)
        is YtMusicShelfItem.Album -> actions.onOpenAlbum(item.album.browseId)
        is YtMusicShelfItem.Artist -> actions.onOpenArtist(item.artist.browseId)
        is YtMusicShelfItem.Playlist -> actions.onOpenPlaylist(item.playlist.playlistId)
    }
}

private fun shelfLongClick(item: YtMusicShelfItem, actions: YtMusicDiscoveryActions): (() -> Unit)? =
    when (item) {
        is YtMusicShelfItem.Track -> ({ actions.onLongPressTrack(item.track) })
        is YtMusicShelfItem.Album -> ({ actions.onLongPressAlbum(item.album) })
        else -> null
    }
