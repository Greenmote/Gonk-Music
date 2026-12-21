package com.example.ui.screens.spotify

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.spotify.SpotifyAlbumItem
import com.example.spotify.SpotifyArtistItem
import com.example.spotify.SpotifyBecauseYouListenShelf
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyJumpBackInItem
import com.example.spotify.SpotifyPlaylistItem
import com.example.spotify.SpotifyQuickPickItem
import com.example.spotify.SpotifyQuickPickKind
import com.example.spotify.SpotifyTrackItem
import com.example.spotify.SpotifyUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.CadenceMonoStyle
import java.text.NumberFormat
import java.util.Locale

private enum class SpotifyHomeFilter(val label: String) {
    ALL("All"),
    MUSIC("Music"),
    MIXES("Mixes"),
    ARTISTS("Artists")
}

private enum class ArtistDiscographyFilter(val label: String) {
    ALL("All"),
    ALBUMS("Albums"),
    SINGLES("Singles & EPs"),
    COMPILATIONS("Compilations")
}

@Composable
fun SpotifyHomeContent(
    spotifyState: SpotifyUiState,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    modifier: Modifier = Modifier
) {
    val home = spotifyState.homeFeed
    var selectedFilter by remember { mutableStateOf(SpotifyHomeFilter.ALL) }

    LazyColumn(
        contentPadding = PaddingValues(top = 6.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("spotify_home_feed")
    ) {
        // Spotify-style top category filter pills + refresh button
        item(key = "home_filter_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(SpotifyHomeFilter.entries, key = { it.name }) { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) },
                            shape = CircleShape,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("spotify_home_filter_${filter.name.lowercase()}")
                        )
                    }
                }
                IconButton(
                    onClick = actions.onRefreshHome,
                    modifier = Modifier.testTag("spotify_home_refresh")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.cd_spotify_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        if (home.needsScopeReconnect) {
            item(key = "scope_reconnect_banner") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unlock full Home recommendations",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Reconnect Spotify once to grant Recently Played, Top Picks, and Follow permissions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                            )
                        }
                        FilledTonalButton(
                            onClick = actions.onReconnectSpotify,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("spotify_home_reconnect")
                        ) {
                            Text("Reconnect")
                        }
                    }
                }
            }
        }

        if (home.isLoading && home.isEmpty) {
            item(key = "home_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }

        // Spotify's Iconic 2-Column Quick-Picks Grid (Top 8 shortcuts)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.quickPicks.isNotEmpty()
        ) {
            item(key = "quick_picks_grid") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("spotify_quick_picks_grid")
                ) {
                    home.quickPicks.chunked(2).forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowItems.forEach { pick ->
                                SpotifyQuickPickTile(
                                    item = pick,
                                    imageLoader = imageLoader,
                                    onClick = {
                                        when (pick.kind) {
                                            SpotifyQuickPickKind.LIKED_SONGS -> {
                                                if (spotifyState.likedSongs.isNotEmpty()) {
                                                    actions.onPlayCatalogTracks(spotifyState.likedSongs, 0, false)
                                                }
                                            }
                                            SpotifyQuickPickKind.PLAYLIST -> pick.playlist?.let(actions.onOpenPlaylist)
                                            SpotifyQuickPickKind.ALBUM -> pick.album?.let(actions.onOpenAlbum)
                                            SpotifyQuickPickKind.ARTIST -> pick.artist?.let(actions.onOpenArtist)
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Jump Back In (Horizontal carousel of recently played Albums & Playlists)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.jumpBackIn.isNotEmpty()
        ) {
            item(key = "jump_back_in_shelf") {
                SpotifySectionHeader(title = "Jump back in")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(home.jumpBackIn, key = { it.id }) { entry ->
                        SpotifyJumpBackInCard(
                            item = entry,
                            imageLoader = imageLoader,
                            onClick = {
                                entry.playlist?.let(actions.onOpenPlaylist)
                                    ?: entry.album?.let(actions.onOpenAlbum)
                                    ?: entry.artist?.let(actions.onOpenArtist)
                            }
                        )
                    }
                }
            }
        }

        // Made For [User Name] (Spotify mixes + "This Is" official playlists)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MIXES) &&
            home.madeForYouPlaylists.isNotEmpty()
        ) {
            item(key = "made_for_you") {
                SpotifySectionHeader(title = "Made For You")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(home.madeForYouPlaylists, key = { "mfy_${it.id}" }) { playlist ->
                        SpotifyPlaylistCard(
                            playlist = playlist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }

        // Popular Radio & Artist Mixes
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MIXES) &&
            home.radioAndMixPlaylists.isNotEmpty()
        ) {
            item(key = "radio_and_mixes") {
                SpotifySectionHeader(title = "Recommended Radio")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(home.radioAndMixPlaylists, key = { "rad_${it.id}" }) { playlist ->
                        SpotifyPlaylistCard(
                            playlist = playlist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }

        // Your Favorite Artists (Circular avatars)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.ARTISTS) &&
            home.topArtists.isNotEmpty()
        ) {
            item(key = "top_artists") {
                SpotifySectionHeader(title = "Your favorite artists")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(home.topArtists, key = { "ta_${it.id}" }) { artist ->
                        SpotifyArtistChipCard(
                            artist = artist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenArtist(artist) }
                        )
                    }
                }
            }
        }

        // New Releases For You
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.newReleases.isNotEmpty()
        ) {
            item(key = "new_releases") {
                SpotifySectionHeader(title = "New releases for you")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(home.newReleases, key = { "nr_${it.id}" }) { album ->
                        SpotifyAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        // "More like [Top Artist]" Personalized Discovery Shelves
        if (selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.ARTISTS || selectedFilter == SpotifyHomeFilter.MUSIC) {
            home.moreLikeShelves.forEachIndexed { shelfIdx, shelf ->
                if (!shelf.isEmpty) {
                    item(key = "more_like_${shelfIdx}_${shelf.seedArtistName}") {
                        SpotifyMoreLikeShelfSection(
                            shelf = shelf,
                            imageLoader = imageLoader,
                            actions = actions
                        )
                    }
                }
            }
        }

        // On Repeat (Horizontal square carousel — matching real Spotify Home)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.topTracks.isNotEmpty()
        ) {
            item(key = "top_tracks_carousel") {
                SpotifySectionHeader(title = "On repeat")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        home.topTracks.take(12),
                        key = { idx, t -> "top_${idx}_${t.uri}" }
                    ) { idx, track ->
                        SpotifyTrackShelfCard(
                            track = track,
                            isPlaying = track.uri == currentTrackId,
                            imageLoader = imageLoader,
                            onClick = { actions.onPlayCatalogTracks(home.topTracks, idx, false) }
                        )
                    }
                }
            }
        }

        // Recently Played (Horizontal square carousel — matching real Spotify Home)
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.recentlyPlayedTracks.isNotEmpty()
        ) {
            item(key = "recently_played_carousel") {
                SpotifySectionHeader(title = "Recently played")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(
                        home.recentlyPlayedTracks.take(12),
                        key = { idx, t -> "recent_${idx}_${t.uri}" }
                    ) { idx, track ->
                        SpotifyTrackShelfCard(
                            track = track,
                            isPlaying = track.uri == currentTrackId,
                            imageLoader = imageLoader,
                            onClick = { actions.onPlayCatalogTracks(home.recentlyPlayedTracks, idx, false) }
                        )
                    }
                }
            }
        }

        // Recently Saved Albums
        if ((selectedFilter == SpotifyHomeFilter.ALL || selectedFilter == SpotifyHomeFilter.MUSIC) &&
            home.recentlySavedAlbums.isNotEmpty()
        ) {
            item(key = "recently_saved_albums") {
                SpotifySectionHeader(title = "From your library")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(home.recentlySavedAlbums, key = { "rsa_${it.id}" }) { album ->
                        SpotifyAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        if (!home.isLoading && home.isEmpty) {
            item(key = "home_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = home.errorMessage ?: "Your Spotify recommendations will appear here as soon as Spotify finishes syncing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    FilledTonalButton(
                        onClick = actions.onRefreshHome,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("spotify_home_retry")
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyQuickPickTile(
    item: SpotifyQuickPickItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag("spotify_quick_pick_${item.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (item.kind == SpotifyQuickPickKind.LIKED_SONGS) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = item.title,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else {
                CadenceArtwork(
                    artworkUrl = item.imageUrl,
                    contentDescription = item.title,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
                    fallbackLabel = item.title
                )
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp)
            )
        }
    }
}

@Composable
private fun SpotifyJumpBackInCard(
    item: SpotifyJumpBackInItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("spotify_jbi_${item.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CadenceArtwork(
                artworkUrl = item.imageUrl,
                contentDescription = item.title,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(10.dp),
                fallbackLabel = item.title
            )
            Column {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
private fun SpotifyMoreLikeShelfSection(
    shelf: SpotifyBecauseYouListenShelf,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!shelf.seedArtistImageUrl.isNullOrBlank()) {
                CadenceArtwork(
                    artworkUrl = shelf.seedArtistImageUrl,
                    contentDescription = shelf.seedArtistName,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(38.dp),
                    shape = CircleShape,
                    fallbackLabel = shelf.seedArtistName
                )
            }
            Column {
                Text(
                    text = "MORE LIKE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = shelf.seedArtistName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(shelf.artists, key = { "ml_art_${shelf.seedArtistName}_${it.id}" }) { artist ->
                SpotifyArtistChipCard(
                    artist = artist,
                    imageLoader = imageLoader,
                    onClick = { actions.onOpenArtist(artist) }
                )
            }
            items(shelf.albums, key = { "ml_alb_${shelf.seedArtistName}_${it.id}" }) { album ->
                SpotifyAlbumCard(
                    album = album,
                    imageLoader = imageLoader,
                    onClick = { actions.onOpenAlbum(album) }
                )
            }
        }
    }
}

@Composable
fun SpotifyPlaylistsContent(
    playlists: List<SpotifyPlaylistItem>,
    query: String,
    imageLoader: ImageLoader,
    onOpenPlaylist: (SpotifyPlaylistItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val filtered = if (query.isBlank()) {
        playlists
    } else {
        playlists.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.ownerName.contains(query, ignoreCase = true)
        }
    }

    if (filtered.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.library_empty_playlists),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 108.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("spotify_playlists_grid")
    ) {
        items(filtered, key = { it.id }) { playlist ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpenPlaylist(playlist) }
                    .testTag("spotify_playlist_card_${playlist.id}")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = playlist.imageUrl,
                        contentDescription = playlist.name,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        shape = RoundedCornerShape(8.dp),
                        fallbackLabel = playlist.name
                    )
                    Column {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = buildString {
                            if (playlist.ownerName.isNotBlank()) append("${playlist.ownerName} • ")
                            append("${playlist.totalTracks} track${if (playlist.totalTracks == 1) "" else "s"}")
                        }
                        Text(
                            text = meta,
                            style = CadenceMonoStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SpotifyCatalogSearchResultsView(
    query: String,
    localArtists: List<ArtistSummary>,
    localAlbums: List<AlbumSummary>,
    localSongs: List<TrackEntity>,
    spotifyState: SpotifyUiState,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onOpenLocalArtist: (String) -> Unit,
    onOpenLocalAlbum: (String) -> Unit,
    onPlayLocalTracks: (List<TrackEntity>, Int) -> Unit,
    onToggleLocalFavorite: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val results = spotifyState.searchResults

    LazyColumn(
        contentPadding = PaddingValues(top = 8.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("spotify_catalog_search_results")
    ) {
        if (spotifyState.isSearchingCatalog) {
            item(key = "search_loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Searching Spotify catalog for \"$query\"…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (!results.errorMessage.isNullOrBlank()) {
            item(key = "search_error") {
                Text(
                    text = results.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // Spotify Artists
        if (results.artists.isNotEmpty()) {
            item(key = "sp_artists") {
                SpotifySectionHeader(title = "Spotify Artists")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(results.artists, key = { "sa_${it.id}" }) { artist ->
                        SpotifyArtistChipCard(
                            artist = artist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenArtist(artist) }
                        )
                    }
                }
            }
        }

        // Spotify Songs
        if (results.tracks.isNotEmpty()) {
            item(key = "sp_tracks_header") {
                SpotifySectionHeader(title = "Spotify Songs")
            }
            itemsIndexed(results.tracks, key = { idx, t -> "st_${idx}_${t.uri}" }) { idx, track ->
                SpotifyCatalogTrackRow(
                    track = track,
                    isPlayingCurrent = track.uri == currentTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    onClick = { actions.onPlayCatalogTracks(results.tracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        // Spotify Albums
        if (results.albums.isNotEmpty()) {
            item(key = "sp_albums") {
                SpotifySectionHeader(title = "Spotify Albums")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(results.albums, key = { "sal_${it.id}" }) { album ->
                        SpotifyAlbumCard(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        // Spotify Playlists
        if (results.playlists.isNotEmpty()) {
            item(key = "sp_playlists") {
                SpotifySectionHeader(title = "Spotify Playlists")
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(results.playlists, key = { "spl_${it.id}" }) { playlist ->
                        SpotifyPlaylistCard(
                            playlist = playlist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }

        // Matching Local / Saved Library Items
        if (localArtists.isNotEmpty() || localAlbums.isNotEmpty() || localSongs.isNotEmpty()) {
            item(key = "local_matches_header") {
                SpotifySectionHeader(title = "In Your Library")
            }
            if (localAlbums.isNotEmpty()) {
                item(key = "local_albums_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(localAlbums.take(10), key = { "la_${it.key}" }) { album ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .width(136.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenLocalAlbum(album.key) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CadenceArtwork(
                                        artworkUrl = album.artworkUrl,
                                        contentDescription = album.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f),
                                        shape = RoundedCornerShape(8.dp),
                                        fallbackLabel = album.name
                                    )
                                    Text(
                                        text = album.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = album.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
            itemsIndexed(localSongs.take(8), key = { _, t -> "ls_${t.fileId}" }) { idx, track ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPlayLocalTracks(localSongs, idx) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = track.artworkUrl,
                            contentDescription = track.title,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(42.dp),
                            shape = RoundedCornerShape(8.dp),
                            fallbackLabel = track.title
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.artist} • ${formatDuration(track.durationMs)}",
                                style = CadenceMonoStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onToggleLocalFavorite(track) }) {
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite),
                                tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            if (localArtists.isNotEmpty() && localAlbums.isEmpty() && localSongs.isEmpty()) {
                items(localArtists.take(5), key = { "lar_${it.name}" }) { artist ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenLocalArtist(artist.name) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = artist.artworkUrl,
                                contentDescription = artist.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                fallbackLabel = artist.name
                            )
                            Text(text = artist.name, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }

        if (!spotifyState.isSearchingCatalog && results.isEmpty &&
            localArtists.isEmpty() && localAlbums.isEmpty() && localSongs.isEmpty()
        ) {
            item(key = "no_search_results") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No results found for \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SpotifyTrackShelfCard(
    track: SpotifyTrackItem,
    isPlaying: Boolean,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .width(136.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
        ) {
            CadenceArtwork(
                artworkUrl = track.albumArtUrl,
                contentDescription = track.name,
                imageLoader = imageLoader,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(10.dp),
                fallbackLabel = track.name
            )
            if (isPlaying) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF1DB954),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Equalizer,
                            contentDescription = "Playing",
                            tint = Color.Black,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Text(
            text = track.name,
            style = MaterialTheme.typography.titleSmall,
            color = if (isPlaying) Color(0xFF1DB954) else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artists,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SpotifyArtistDetailScreen(
    spotifyState: SpotifyUiState,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val artist = spotifyState.selectedArtist
    val topTracks = spotifyState.selectedArtistTopTracks
    val albums = spotifyState.selectedArtistAlbums
    val isFollowing = artist != null && (
        spotifyState.isUriSaved(artist.uri) ||
            spotifyState.followedArtists.any { it.id == artist.id }
        )
    var showAllPopular by remember(artist?.id) { mutableStateOf(false) }
    var showFullDiscography by remember(artist?.id) { mutableStateOf(false) }
    var selectedDiscographyFilter by remember(artist?.id) { mutableStateOf(ArtistDiscographyFilter.ALL) }
    val studioAlbums = remember(albums) { albums.filter { it.albumType.equals("album", ignoreCase = true) } }
    val singles = remember(albums) { albums.filter { it.albumType.equals("single", ignoreCase = true) } }
    val compilations = remember(albums) { albums.filter { it.albumType.equals("compilation", ignoreCase = true) } }
    val visibleReleases = remember(albums, studioAlbums, singles, compilations, selectedDiscographyFilter) {
        when (selectedDiscographyFilter) {
            ArtistDiscographyFilter.ALL -> albums
            ArtistDiscographyFilter.ALBUMS -> studioAlbums
            ArtistDiscographyFilter.SINGLES -> singles
            ArtistDiscographyFilter.COMPILATIONS -> compilations
        }
    }
    val displayedPopular = remember(topTracks, showAllPopular) {
        if (showAllPopular) topTracks else topTracks.take(5)
    }
    val latestRelease = remember(albums) {
        albums.maxByOrNull { it.releaseDate.orEmpty() }
    }
    val spotifyGreen = Color(0xFF1DB954)

    if (artist == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .statusBarsPadding()
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("spotify_artist_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Select an artist to view their Spotify catalog.")
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Authentic Spotify full-bleed edge-to-edge artist banner hero
        item(key = "artist_hero_banner") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(296.dp)
            ) {
                CadenceArtwork(
                    artworkUrl = artist.imageUrl,
                    contentDescription = artist.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(0.dp),
                    fallbackLabel = artist.name
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.35f),
                                0.45f to Color.Transparent,
                                0.82f to Color.Black.copy(alpha = 0.72f),
                                1.0f to MaterialTheme.colorScheme.surface
                            )
                        )
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 12.dp, top = 8.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("spotify_artist_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = Color.White
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        if (artist.followers > 0) {
                            append("${NumberFormat.getIntegerInstance(Locale.US).format(artist.followers)} followers")
                        }
                        if (artist.genres.isNotEmpty()) {
                            if (isNotEmpty()) append(" • ")
                            append(artist.genres.take(2).joinToString(", "))
                        }
                    }
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Authentic Spotify Action Bar: Follow pill on left, Shuffle + Spotify Green Play circle on right
        item(key = "artist_action_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (isFollowing) {
                    FilledTonalButton(
                        onClick = { actions.onToggleFollowArtist(artist) },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("spotify_artist_follow_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Following")
                    }
                } else {
                    OutlinedButton(
                        onClick = { actions.onToggleFollowArtist(artist) },
                        shape = CircleShape,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("spotify_artist_follow_button")
                    ) {
                        Text("Follow", fontWeight = FontWeight.SemiBold)
                    }
                }

                if (topTracks.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { actions.onPlayCatalogTracks(topTracks, 0, true) },
                            modifier = Modifier.testTag("spotify_artist_shuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shuffle,
                                contentDescription = "Shuffle artist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = spotifyGreen,
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .clickable { actions.onPlayCatalogTracks(topTracks, 0, false) }
                                .testTag("spotify_artist_play_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play artist",
                                    tint = Color.Black,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (spotifyState.isLoadingDetail && topTracks.isEmpty() && albums.isEmpty()) {
            item(key = "artist_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }

        // Popular: Top 5 songs by default (real Spotify layout) with "See more" toggle for 6-10
        if (topTracks.isNotEmpty()) {
            item(key = "top_songs_header") {
                SpotifySectionHeader(title = "Popular")
            }
            itemsIndexed(displayedPopular, key = { idx, t -> "att_${idx}_${t.uri}" }) { idx, track ->
                SpotifyCatalogTrackRow(
                    track = track,
                    indexNumber = idx + 1,
                    isPlayingCurrent = track.uri == currentTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    onClick = { actions.onPlayCatalogTracks(topTracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            if (topTracks.size > 5) {
                item(key = "popular_see_more") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        OutlinedButton(
                            onClick = { showAllPopular = !showAllPopular },
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("spotify_artist_popular_toggle")
                        ) {
                            Text(if (showAllPopular) "Show less" else "See more (${topTracks.size})")
                        }
                    }
                }
            }
        }

        // Popular Releases & Compact Discography (horizontal shelf by default, expandable to full list)
        if (albums.isNotEmpty() || spotifyState.isLoadingMoreArtistAlbums) {
            item(key = "artist_releases_header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (showFullDiscography) "Discography (${albums.size})" else "Popular releases",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (spotifyState.isLoadingMoreArtistAlbums) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Syncing…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (visibleReleases.size > 4) {
                            OutlinedButton(
                                onClick = { showFullDiscography = !showFullDiscography },
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("spotify_artist_see_discography")
                            ) {
                                Text(if (showFullDiscography) "Compact view" else "See discography")
                            }
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val chips = buildList {
                            add(ArtistDiscographyFilter.ALL to albums.size)
                            if (studioAlbums.isNotEmpty()) add(ArtistDiscographyFilter.ALBUMS to studioAlbums.size)
                            if (singles.isNotEmpty()) add(ArtistDiscographyFilter.SINGLES to singles.size)
                            if (compilations.isNotEmpty()) add(ArtistDiscographyFilter.COMPILATIONS to compilations.size)
                        }
                        items(chips, key = { it.first.name }) { (filter, count) ->
                            FilterChip(
                                selected = selectedDiscographyFilter == filter,
                                onClick = { selectedDiscographyFilter = filter },
                                label = { Text("${filter.label} ($count)") },
                                shape = CircleShape,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("spotify_artist_discography_${filter.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (!showFullDiscography) {
                // Compact Spotify view: Latest release highlight + horizontal Popular releases carousel
                if (latestRelease != null && selectedDiscographyFilter == ArtistDiscographyFilter.ALL) {
                    item(key = "artist_latest_release") {
                        val albumSaved = spotifyState.isUriSaved(latestRelease.uri) ||
                            spotifyState.savedAlbums.any { it.id == latestRelease.id }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { actions.onOpenAlbum(latestRelease) }
                                .testTag("spotify_artist_latest_release")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CadenceArtwork(
                                    artworkUrl = latestRelease.imageUrl,
                                    contentDescription = latestRelease.name,
                                    imageLoader = imageLoader,
                                    modifier = Modifier.size(64.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    fallbackLabel = latestRelease.name
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "LATEST RELEASE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = spotifyGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = latestRelease.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            latestRelease.releaseYear,
                                            latestRelease.albumType?.replaceFirstChar { it.uppercase() }
                                        ).joinToString(" • "),
                                        style = CadenceMonoStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                IconButton(
                                    onClick = { actions.onToggleSaveAlbum(latestRelease, latestRelease.inlineTracks) }
                                ) {
                                    Icon(
                                        imageVector = if (albumSaved) Icons.Filled.Check else Icons.Outlined.Add,
                                        contentDescription = stringResource(R.string.cd_spotify_save_library),
                                        tint = if (albumSaved) spotifyGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "artist_releases_carousel") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visibleReleases.take(16), key = { "aac_${it.id}" }) { album ->
                            SpotifyAlbumCard(
                                album = album,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenAlbum(album) }
                            )
                        }
                    }
                }
            } else {
                items(visibleReleases, key = { "aal_${it.id}" }) { album ->
                    val albumSaved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { actions.onOpenAlbum(album) }
                            .testTag("spotify_artist_album_${album.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = album.imageUrl,
                                contentDescription = album.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(56.dp),
                                shape = RoundedCornerShape(8.dp),
                                fallbackLabel = album.name
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = album.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = buildString {
                                    album.releaseYear?.let { append(it) }
                                    album.albumType?.let { t ->
                                        if (isNotEmpty()) append(" • ")
                                        append(t.replaceFirstChar { it.uppercase() })
                                    }
                                    if (album.totalTracks > 0) {
                                        if (isNotEmpty()) append(" • ")
                                        append("${album.totalTracks} track${if (album.totalTracks == 1) "" else "s"}")
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    style = CadenceMonoStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { actions.onToggleSaveAlbum(album, album.inlineTracks) },
                                modifier = Modifier.testTag("spotify_artist_album_save_${album.id}")
                            ) {
                                Icon(
                                    imageVector = if (albumSaved) Icons.Filled.Check else Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.cd_spotify_save_library),
                                    tint = if (albumSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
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
fun SpotifyAlbumDetailScreen(
    spotifyState: SpotifyUiState,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val album = spotifyState.selectedAlbum
    val tracks = spotifyState.selectedAlbumTracks
    val isSaved = album != null && (
        spotifyState.isUriSaved(album.uri) ||
            spotifyState.savedAlbums.any { it.id == album.id }
        )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("spotify_album_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
            Text(
                text = album?.name ?: "Spotify Album",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        if (album == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Select an album to view its tracks.")
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "album_hero") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = album.imageUrl,
                        contentDescription = album.name,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .widthIn(max = 220.dp)
                            .fillMaxWidth(0.58f)
                            .aspectRatio(1f),
                        shape = RoundedCornerShape(16.dp),
                        fallbackLabel = album.name
                    )
                    Text(
                        text = album.name,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = buildString {
                            append(album.artists)
                            album.releaseYear?.let { append(" • $it") }
                            if (tracks.isNotEmpty() || album.totalTracks > 0) {
                                val count = tracks.size.takeIf { it > 0 } ?: album.totalTracks
                                append(" • $count track${if (count == 1) "" else "s"}")
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Button(
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) },
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("spotify_album_play_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.album_action_play))
                        }

                        if (isSaved) {
                            FilledTonalButton(
                                onClick = { actions.onToggleSaveAlbum(album, tracks) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("spotify_album_save_button")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("In Library")
                            }
                        } else {
                            OutlinedButton(
                                onClick = { actions.onToggleSaveAlbum(album, tracks) },
                                shape = CircleShape,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("spotify_album_save_button")
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add Album")
                            }
                        }
                    }
                }
            }

            if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
                item(key = "album_loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            val orderedTracks = tracks.sortedWith(
                compareBy<SpotifyTrackItem> { it.discNumber.takeIf { d -> d > 0 } ?: 1 }
                    .thenBy { it.trackNumber.takeIf { n -> n > 0 } ?: Int.MAX_VALUE }
            )
            val discGroups = orderedTracks
                .withIndex()
                .groupBy { it.value.discNumber.takeIf { d -> d > 0 } ?: 1 }
            val showDiscHeaders = discGroups.size > 1 || discGroups.keys.any { it > 1 }

            discGroups.entries.forEachIndexed { discIdx, (discNum, discTracks) ->
                if (showDiscHeaders) {
                    item(key = "sp_disc_header_$discNum") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = if (discIdx == 0) 4.dp else 14.dp,
                                    bottom = 4.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Album,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Disc $discNum",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }

                items(discTracks, key = { "alt_${it.index}_${it.value.uri}" }) { indexed ->
                    val idx = indexed.index
                    val track = indexed.value
                    SpotifyCatalogTrackRow(
                        track = track,
                        indexNumber = track.trackNumber.takeIf { it > 0 } ?: (idx + 1),
                        isPlayingCurrent = track.uri == currentTrackId,
                        isLiked = spotifyState.isUriSaved(track.uri),
                        imageLoader = imageLoader,
                        showArtwork = false,
                        onClick = { actions.onPlayCatalogTracks(orderedTracks, idx, false) },
                        onToggleLike = { actions.onToggleLikeTrack(track) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SpotifyPlaylistDetailScreen(
    spotifyState: SpotifyUiState,
    currentTrackId: String?,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlist = spotifyState.selectedPlaylist
    val tracks = spotifyState.selectedPlaylistTracks

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("spotify_playlist_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
            Text(
                text = playlist?.name ?: "Spotify Playlist",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        if (playlist == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Select a playlist to view its tracks.")
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "playlist_hero") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = playlist.imageUrl,
                        contentDescription = playlist.name,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .widthIn(max = 200.dp)
                            .fillMaxWidth(0.52f)
                            .aspectRatio(1f),
                        shape = RoundedCornerShape(16.dp),
                        fallbackLabel = playlist.name
                    )
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    val meta = buildString {
                        if (playlist.ownerName.isNotBlank()) append("By ${playlist.ownerName} • ")
                        val count = tracks.size.takeIf { it > 0 } ?: playlist.totalTracks
                        append("$count track${if (count == 1) "" else "s"}")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) },
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("spotify_playlist_play_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.album_action_play))
                        }
                        FilledTonalButton(
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, true) },
                            enabled = tracks.isNotEmpty(),
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("spotify_playlist_shuffle_button")
                        ) {
                            Icon(Icons.Outlined.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.album_action_shuffle))
                        }
                    }
                }
            }

            if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
                item(key = "playlist_loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            itemsIndexed(tracks, key = { idx, t -> "plt_${idx}_${t.uri}" }) { idx, track ->
                SpotifyCatalogTrackRow(
                    track = track,
                    isPlayingCurrent = track.uri == currentTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    onClick = { actions.onPlayCatalogTracks(tracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun SpotifySectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SpotifyArtistChipCard(
    artist: SpotifyArtistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .width(108.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
            .testTag("spotify_artist_card_${artist.id}")
    ) {
        CadenceArtwork(
            artworkUrl = artist.imageUrl,
            contentDescription = artist.name,
            imageLoader = imageLoader,
            modifier = Modifier.size(92.dp),
            shape = CircleShape,
            fallbackLabel = artist.name
        )
        Text(
            text = artist.name,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SpotifyAlbumCard(
    album: SpotifyAlbumItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("spotify_album_card_${album.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CadenceArtwork(
                artworkUrl = album.imageUrl,
                contentDescription = album.name,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(8.dp),
                fallbackLabel = album.name
            )
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = album.artists,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SpotifyPlaylistCard(
    playlist: SpotifyPlaylistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("spotify_home_playlist_${playlist.id}")
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CadenceArtwork(
                artworkUrl = playlist.imageUrl,
                contentDescription = playlist.name,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(8.dp),
                fallbackLabel = playlist.name
            )
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (playlist.ownerName.isNotBlank()) playlist.ownerName else "${playlist.totalTracks} tracks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SpotifyCatalogTrackRow(
    track: SpotifyTrackItem,
    isPlayingCurrent: Boolean,
    isLiked: Boolean,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    indexNumber: Int? = null,
    showArtwork: Boolean = true
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isPlayingCurrent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("spotify_track_row_${track.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (indexNumber != null && !showArtwork) {
                Text(
                    text = indexNumber.toString(),
                    style = CadenceMonoStyle,
                    color = if (isPlayingCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(24.dp),
                    textAlign = TextAlign.Center
                )
            } else if (isPlayingCurrent) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Equalizer,
                        contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else if (showArtwork) {
                CadenceArtwork(
                    artworkUrl = track.albumArtUrl,
                    contentDescription = track.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(8.dp),
                    fallbackLabel = track.name
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isPlayingCurrent) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artists} • ${formatDuration(track.durationMs)}",
                    style = CadenceMonoStyle,
                    color = if (isPlayingCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleLike,
                modifier = Modifier.testTag("spotify_track_like_${track.id}")
            ) {
                Icon(
                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (isLiked) {
                        MaterialTheme.colorScheme.primary
                    } else if (isPlayingCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
