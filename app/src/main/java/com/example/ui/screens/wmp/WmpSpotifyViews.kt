package com.example.ui.screens.wmp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.spotify.SpotifyAlbumItem
import com.example.spotify.SpotifyArtistItem
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyPlaylistItem
import com.example.spotify.SpotifyQuickPickKind
import com.example.spotify.SpotifyTrackItem
import com.example.spotify.SpotifyUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import java.text.NumberFormat
import java.util.Locale

private val WmpSpotifyCanvasBrush = Brush.verticalGradient(
    0f to Color.White,
    0.88f to Color.White,
    1f to Color(0xFFF3F8FE)
)

@Composable
internal fun WmpSpotifyHomeView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: SpotifyDiscoveryActions
) {
    val home = spotifyState.homeFeed
    LazyColumn(
        contentPadding = PaddingValues(
            top = topChromePadding + 10.dp,
            bottom = bottomChromePadding + 16.dp,
            start = 10.dp,
            end = 10.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_home")
    ) {
        if (home.needsScopeReconnect) {
            item(key = "wmp_home_reconnect") {
                WmpWin7ExplorerItemSurface(selected = true, onClick = actions.onReconnectSpotify) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reconnect Spotify for Recently Played & Top Picks",
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Win7Tokens.ControlPanelHeading
                            )
                            Text(
                                text = "Tap to re-authorize with updated Spotify permissions.",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                color = Win7Tokens.TextSecondary
                            )
                        }
                        WmpAeroGlossyButton(
                            label = "Reconnect",
                            selected = true,
                            palette = palette,
                            onClick = actions.onReconnectSpotify
                        )
                    }
                }
            }
        }

        if (home.isLoading && home.isEmpty) {
            item(key = "wmp_home_loading") {
                Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(28.dp))
                }
            }
        }

        if (home.quickPicks.isNotEmpty()) {
            item(key = "wmp_home_quick_picks") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    home.quickPicks.chunked(2).forEach { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowItems.forEach { pick ->
                                WmpWin7ExplorerItemSurface(
                                    selected = false,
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
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .padding(end = 8.dp)
                                    ) {
                                        if (pick.kind == SpotifyQuickPickKind.LIKED_SONGS) {
                                            Box(
                                                modifier = Modifier
                                                    .size(50.dp)
                                                    .background(
                                                        Brush.linearGradient(listOf(palette.deep, palette.glass))
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Favorite,
                                                    contentDescription = pick.title,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        } else {
                                            CadenceArtwork(
                                                artworkUrl = pick.imageUrl,
                                                contentDescription = pick.title,
                                                imageLoader = imageLoader,
                                                modifier = Modifier.size(50.dp),
                                                shape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp),
                                                fallbackLabel = pick.title
                                            )
                                        }
                                        Text(
                                            text = pick.title,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Win7Tokens.TextBody,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        if (home.jumpBackIn.isNotEmpty()) {
            item(key = "wmp_home_jbi") {
                WmpSpotifySectionTitle("Jump back in")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.jumpBackIn, key = { "wmp_jbi_${it.id}" }) { entry ->
                        WmpSpotifyTileCard(
                            title = entry.title,
                            subtitle = entry.subtitle,
                            imageUrl = entry.imageUrl,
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

        if (home.madeForYouPlaylists.isNotEmpty()) {
            item(key = "wmp_home_mfy") {
                WmpSpotifySectionTitle("Made For You")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.madeForYouPlaylists, key = { "wmp_mfy_${it.id}" }) { playlist ->
                        WmpSpotifyTileCard(
                            title = playlist.name,
                            subtitle = playlist.ownerName.ifBlank { "${playlist.totalTracks} tracks" },
                            imageUrl = playlist.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }

        if (home.radioAndMixPlaylists.isNotEmpty()) {
            item(key = "wmp_home_radio") {
                WmpSpotifySectionTitle("Recommended Radio")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.radioAndMixPlaylists, key = { "wmp_rad_${it.id}" }) { playlist ->
                        WmpSpotifyTileCard(
                            title = playlist.name,
                            subtitle = playlist.ownerName.ifBlank { "Spotify Radio" },
                            imageUrl = playlist.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(playlist) }
                        )
                    }
                }
            }
        }

        if (home.topArtists.isNotEmpty()) {
            item(key = "wmp_home_artists") {
                WmpSpotifySectionTitle("Your favorite artists")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(home.topArtists, key = { "wmp_ta_${it.id}" }) { artist ->
                        WmpSpotifyArtistTile(
                            artist = artist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenArtist(artist) }
                        )
                    }
                }
            }
        }

        if (home.newReleases.isNotEmpty()) {
            item(key = "wmp_home_releases") {
                WmpSpotifySectionTitle("New releases for you")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.newReleases, key = { "wmp_nr_${it.id}" }) { album ->
                        WmpSpotifyTileCard(
                            title = album.name,
                            subtitle = album.artists,
                            imageUrl = album.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        home.moreLikeShelves.forEachIndexed { shelfIdx, shelf ->
            if (!shelf.isEmpty) {
                item(key = "wmp_more_like_${shelfIdx}_${shelf.seedArtistName}") {
                    WmpSpotifySectionTitle("More like ${shelf.seedArtistName}")
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shelf.artists, key = { "wmp_mla_${shelfIdx}_${it.id}" }) { artist ->
                            WmpSpotifyArtistTile(
                                artist = artist,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenArtist(artist) }
                            )
                        }
                        items(shelf.albums, key = { "wmp_mlb_${shelfIdx}_${it.id}" }) { album ->
                            WmpSpotifyTileCard(
                                title = album.name,
                                subtitle = album.artists,
                                imageUrl = album.imageUrl,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenAlbum(album) }
                            )
                        }
                    }
                }
            }
        }

        if (home.topTracks.isNotEmpty()) {
            item(key = "wmp_home_top_carousel") {
                WmpSpotifySectionTitle("On repeat")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(
                        home.topTracks.take(12),
                        key = { idx, t -> "wmp_top_${idx}_${t.uri}" }
                    ) { idx, track ->
                        WmpSpotifyTileCard(
                            title = track.name,
                            subtitle = track.artists,
                            imageUrl = track.albumArtUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onPlayCatalogTracks(home.topTracks, idx, false) }
                        )
                    }
                }
            }
        }

        if (home.recentlyPlayedTracks.isNotEmpty()) {
            item(key = "wmp_home_recent_carousel") {
                WmpSpotifySectionTitle("Recently played")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(
                        home.recentlyPlayedTracks.take(12),
                        key = { idx, t -> "wmp_rec_${idx}_${t.uri}" }
                    ) { idx, track ->
                        WmpSpotifyTileCard(
                            title = track.name,
                            subtitle = track.artists,
                            imageUrl = track.albumArtUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onPlayCatalogTracks(home.recentlyPlayedTracks, idx, false) }
                        )
                    }
                }
            }
        }

        if (home.recentlySavedAlbums.isNotEmpty()) {
            item(key = "wmp_home_saved_albums") {
                WmpSpotifySectionTitle("From your library")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(home.recentlySavedAlbums, key = { "wmp_rsa_${it.id}" }) { album ->
                        WmpSpotifyTileCard(
                            title = album.name,
                            subtitle = album.artists,
                            imageUrl = album.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        if (!home.isLoading && home.isEmpty) {
            item(key = "wmp_home_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = home.errorMessage ?: "Your Spotify recommendations will appear here once Spotify finishes syncing.",
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        color = Win7Tokens.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    WmpAeroGlossyButton(
                        label = "Retry",
                        selected = true,
                        palette = palette,
                        onClick = actions.onRefreshHome
                    )
                }
            }
        }
    }
}

@Composable
internal fun WmpSpotifyPlaylistsView(
    playlists: List<SpotifyPlaylistItem>,
    searchQuery: String,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    onOpenPlaylist: (SpotifyPlaylistItem) -> Unit
) {
    val q = searchQuery.trim()
    val filtered = if (q.isEmpty()) playlists else playlists.filter {
        it.name.contains(q, ignoreCase = true) || it.ownerName.contains(q, ignoreCase = true)
    }

    if (filtered.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(WmpSpotifyCanvasBrush)
                .padding(top = topChromePadding + 24.dp, bottom = bottomChromePadding + 24.dp, start = 24.dp, end = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No saved Spotify playlists found yet.",
                fontFamily = OpenSansFamily,
                fontSize = 14.sp,
                color = Win7Tokens.TextSecondary,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_playlists")
    ) {
        val cols = when {
            maxWidth >= 780.dp -> 4
            maxWidth >= 540.dp -> 3
            else -> 2
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            contentPadding = PaddingValues(
                top = topChromePadding + 10.dp,
                bottom = bottomChromePadding + 16.dp,
                start = 8.dp,
                end = 8.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(filtered, key = { it.id }) { playlist ->
                WmpWin7ExplorerItemSurface(
                    selected = false,
                    onClick = { onOpenPlaylist(playlist) },
                    modifier = Modifier.testTag("wmp_playlist_${playlist.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = playlist.imageUrl,
                            contentDescription = playlist.name,
                            imageLoader = imageLoader,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            shape = RoundedCornerShape(3.dp),
                            fallbackLabel = playlist.name
                        )
                        Text(
                            text = playlist.name,
                            fontFamily = OpenSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Win7Tokens.TextBody,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${playlist.totalTracks} tracks" + if (playlist.ownerName.isNotBlank()) " • ${playlist.ownerName}" else "",
                            fontFamily = OpenSansFamily,
                            fontSize = 11.sp,
                            color = Win7Tokens.TextSecondary,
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
internal fun WmpSpotifyCatalogSearchView(
    query: String,
    localArtists: List<ArtistSummary>,
    localAlbums: List<AlbumSummary>,
    localTracks: List<TrackEntity>,
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: SpotifyDiscoveryActions,
    onOpenLocalArtist: (String) -> Unit,
    onOpenLocalAlbum: (String) -> Unit,
    onPlayLocalTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleLocalFavorite: (TrackEntity) -> Unit
) {
    val results = spotifyState.searchResults
    LazyColumn(
        contentPadding = PaddingValues(
            top = topChromePadding + 10.dp,
            bottom = bottomChromePadding + 16.dp,
            start = 10.dp,
            end = 10.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_search_results")
    ) {
        if (spotifyState.isSearchingCatalog) {
            item(key = "wmp_search_loading") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Searching Spotify catalog for \"$query\"…",
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = Win7Tokens.TextSecondary
                    )
                }
            }
        }

        if (results.artists.isNotEmpty()) {
            item(key = "wmp_sp_artists") {
                WmpSpotifySectionTitle("Spotify Artists")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(results.artists, key = { "ws_a_${it.id}" }) { artist ->
                        WmpSpotifyArtistTile(
                            artist = artist,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenArtist(artist) }
                        )
                    }
                }
            }
        }

        if (results.tracks.isNotEmpty()) {
            item(key = "wmp_sp_tracks_h") {
                WmpSpotifySectionTitle("Spotify Songs")
            }
            itemsIndexed(results.tracks, key = { idx, t -> "ws_t_${idx}_${t.uri}" }) { idx, track ->
                WmpSpotifyTrackRow(
                    track = track,
                    isPlaying = track.uri == currentPlayingTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    onClick = { actions.onPlayCatalogTracks(results.tracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) }
                )
            }
        }

        if (results.albums.isNotEmpty()) {
            item(key = "wmp_sp_albums") {
                WmpSpotifySectionTitle("Spotify Albums")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(results.albums, key = { "ws_al_${it.id}" }) { album ->
                        WmpSpotifyTileCard(
                            title = album.name,
                            subtitle = album.artists,
                            imageUrl = album.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenAlbum(album) }
                        )
                    }
                }
            }
        }

        if (results.playlists.isNotEmpty()) {
            item(key = "wmp_sp_playlists") {
                WmpSpotifySectionTitle("Spotify Playlists")
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(results.playlists, key = { "ws_pl_${it.id}" }) { pl ->
                        WmpSpotifyTileCard(
                            title = pl.name,
                            subtitle = pl.ownerName.ifBlank { "${pl.totalTracks} tracks" },
                            imageUrl = pl.imageUrl,
                            imageLoader = imageLoader,
                            onClick = { actions.onOpenPlaylist(pl) }
                        )
                    }
                }
            }
        }

        if (localAlbums.isNotEmpty() || localTracks.isNotEmpty() || localArtists.isNotEmpty()) {
            item(key = "wmp_local_matches_h") {
                HorizontalDivider(color = Color(0xFFD5E2F0), modifier = Modifier.padding(vertical = 4.dp))
                WmpSpotifySectionTitle("In Your Library")
            }
            if (localAlbums.isNotEmpty()) {
                item(key = "wmp_local_albums_r") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(localAlbums.take(8), key = { "wl_al_${it.key}" }) { album ->
                            WmpSpotifyTileCard(
                                title = album.name,
                                subtitle = album.artist,
                                imageUrl = album.artworkUrl,
                                imageLoader = imageLoader,
                                onClick = { onOpenLocalAlbum(album.key) }
                            )
                        }
                    }
                }
            }
            itemsIndexed(localTracks.take(8), key = { _, t -> "wl_t_${t.fileId}" }) { idx, track ->
                WmpWin7ExplorerItemSurface(
                    selected = track.fileId == currentPlayingTrackId,
                    onClick = { onPlayLocalTracks(localTracks, idx, false) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Win7Tokens.TextBody,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${track.artist} • ${formatDuration(track.durationMs)}",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                color = Win7Tokens.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onToggleLocalFavorite(track) }) {
                            Icon(
                                imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite),
                                tint = if (track.isFavorite) Color(0xFFD63E5B) else Win7Tokens.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            if (localArtists.isNotEmpty() && localAlbums.isEmpty() && localTracks.isEmpty()) {
                items(localArtists.take(4), key = { "wl_ar_${it.name}" }) { artist ->
                    WmpWin7ExplorerItemSurface(selected = false, onClick = { onOpenLocalArtist(artist.name) }) {
                        Text(
                            text = artist.name,
                            fontFamily = OpenSansFamily,
                            fontSize = 13.sp,
                            color = Win7Tokens.TextBody,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WmpSpotifyArtistDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: SpotifyDiscoveryActions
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
    var selectedTypeFilter by remember(artist?.id) { mutableStateOf("ALL") }
    val studioAlbums = remember(albums) { albums.filter { it.albumType.equals("album", ignoreCase = true) } }
    val singles = remember(albums) { albums.filter { it.albumType.equals("single", ignoreCase = true) } }
    val compilations = remember(albums) { albums.filter { it.albumType.equals("compilation", ignoreCase = true) } }
    val visibleReleases = remember(albums, studioAlbums, singles, compilations, selectedTypeFilter) {
        when (selectedTypeFilter) {
            "ALBUMS" -> studioAlbums
            "SINGLES" -> singles
            "COMPILATIONS" -> compilations
            else -> albums
        }
    }
    val displayedPopular = remember(topTracks, showAllPopular) {
        if (showAllPopular) topTracks else topTracks.take(5)
    }
    val latestRelease = remember(albums) {
        albums.maxByOrNull { it.releaseDate.orEmpty() }
    }

    LazyColumn(
        contentPadding = PaddingValues(
            top = topChromePadding + 10.dp,
            bottom = bottomChromePadding + 16.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_artist_detail")
    ) {
        if (artist == null) {
            item { Text("No artist selected.", color = Win7Tokens.TextSecondary) }
            return@LazyColumn
        }

        // Rich WMP Aero Artist Hero Banner
        item(key = "wmp_sp_artist_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                CadenceArtwork(
                    artworkUrl = artist.imageUrl,
                    contentDescription = artist.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(8.dp),
                    fallbackLabel = artist.name
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.45f to Color.Black.copy(alpha = 0.25f),
                                1f to Color.Black.copy(alpha = 0.82f)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = artist.name,
                        fontFamily = OpenSansFamily,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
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
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // Action Bar: Play + Shuffle + Follow
        item(key = "wmp_sp_artist_actions") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (topTracks.isNotEmpty()) {
                    WmpAeroGlossyButton(
                        label = "Play",
                        leadingIcon = Icons.Filled.PlayArrow,
                        selected = true,
                        palette = palette,
                        onClick = { actions.onPlayCatalogTracks(topTracks, 0, false) },
                        modifier = Modifier.testTag("wmp_spotify_play_artist")
                    )
                    WmpAeroGlossyButton(
                        label = "Shuffle",
                        leadingIcon = Icons.Outlined.Shuffle,
                        selected = false,
                        palette = palette,
                        onClick = { actions.onPlayCatalogTracks(topTracks, 0, true) }
                    )
                }
                WmpAeroGlossyButton(
                    label = if (isFollowing) "Following" else "Follow",
                    leadingIcon = if (isFollowing) Icons.Filled.Check else Icons.Outlined.PersonAdd,
                    selected = isFollowing,
                    palette = palette,
                    onClick = { actions.onToggleFollowArtist(artist) },
                    modifier = Modifier.testTag("wmp_spotify_follow_artist")
                )
            }
        }

        if (spotifyState.isLoadingDetail && topTracks.isEmpty() && albums.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(26.dp))
                }
            }
        }

        if (topTracks.isNotEmpty()) {
            item { WmpSpotifySectionTitle("Popular") }
            itemsIndexed(displayedPopular, key = { idx, t -> "wmp_at_${idx}_${t.uri}" }) { idx, track ->
                WmpSpotifyTrackRow(
                    track = track,
                    isPlaying = track.uri == currentPlayingTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    onClick = { actions.onPlayCatalogTracks(topTracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) }
                )
            }
            if (topTracks.size > 5) {
                item(key = "wmp_artist_popular_toggle") {
                    WmpAeroGlossyButton(
                        label = if (showAllPopular) "Show less" else "See more (${topTracks.size})",
                        selected = false,
                        palette = palette,
                        onClick = { showAllPopular = !showAllPopular },
                        modifier = Modifier.testTag("wmp_spotify_popular_toggle")
                    )
                }
            }
        }

        if (albums.isNotEmpty() || spotifyState.isLoadingMoreArtistAlbums) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        WmpSpotifySectionTitle(
                            if (showFullDiscography) "Discography (${albums.size})" else "Popular releases"
                        )
                        if (spotifyState.isLoadingMoreArtistAlbums) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Text(
                                    text = "Syncing…",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary
                                )
                            }
                        } else if (visibleReleases.size > 4) {
                            WmpAeroGlossyButton(
                                label = if (showFullDiscography) "Compact" else "See discography",
                                selected = showFullDiscography,
                                palette = palette,
                                onClick = { showFullDiscography = !showFullDiscography },
                                modifier = Modifier.testTag("wmp_spotify_see_discography")
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val tabs = buildList {
                            add("ALL" to "All (${albums.size})")
                            if (studioAlbums.isNotEmpty()) add("ALBUMS" to "Albums (${studioAlbums.size})")
                            if (singles.isNotEmpty()) add("SINGLES" to "Singles & EPs (${singles.size})")
                            if (compilations.isNotEmpty()) add("COMPILATIONS" to "Compilations (${compilations.size})")
                        }
                        items(tabs, key = { it.first }) { (key, label) ->
                            WmpAeroGlossyButton(
                                label = label,
                                selected = selectedTypeFilter == key,
                                palette = palette,
                                onClick = { selectedTypeFilter = key }
                            )
                        }
                    }
                }
            }

            if (!showFullDiscography) {
                if (latestRelease != null && selectedTypeFilter == "ALL") {
                    item(key = "wmp_sp_latest_release") {
                        WmpWin7ExplorerItemSurface(
                            selected = false,
                            onClick = { actions.onOpenAlbum(latestRelease) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CadenceArtwork(
                                    artworkUrl = latestRelease.imageUrl,
                                    contentDescription = latestRelease.name,
                                    imageLoader = imageLoader,
                                    modifier = Modifier.size(54.dp),
                                    shape = RoundedCornerShape(4.dp),
                                    fallbackLabel = latestRelease.name
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "LATEST RELEASE",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = palette.deep
                                    )
                                    Text(
                                        text = latestRelease.name,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Win7Tokens.TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            latestRelease.releaseYear,
                                            latestRelease.albumType?.replaceFirstChar { it.uppercase() }
                                        ).joinToString(" • "),
                                        fontFamily = OpenSansFamily,
                                        fontSize = 11.sp,
                                        color = Win7Tokens.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "wmp_sp_releases_carousel") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visibleReleases.take(16), key = { "wmp_aac_${it.id}" }) { album ->
                            WmpSpotifyTileCard(
                                title = album.name,
                                subtitle = listOfNotNull(
                                    album.releaseYear,
                                    album.albumType?.replaceFirstChar { it.uppercase() }
                                ).joinToString(" • "),
                                imageUrl = album.imageUrl,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenAlbum(album) }
                            )
                        }
                    }
                }
            } else {
                items(visibleReleases, key = { "wmp_aa_${it.id}" }) { album ->
                    val isSaved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    WmpWin7ExplorerItemSurface(
                        selected = false,
                        onClick = { actions.onOpenAlbum(album) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 58.dp)
                                .padding(start = 8.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CadenceArtwork(
                                artworkUrl = album.imageUrl,
                                contentDescription = album.name,
                                imageLoader = imageLoader,
                                modifier = Modifier.size(46.dp),
                                shape = RoundedCornerShape(3.dp),
                                fallbackLabel = album.name
                            )
                            Column(modifier = Modifier.weight(1f)) {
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
                                    text = listOfNotNull(album.releaseYear, album.albumType?.replaceFirstChar { it.uppercase() }).joinToString(" • "),
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = Win7Tokens.TextSecondary,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { actions.onToggleSaveAlbum(album, album.inlineTracks) }) {
                                Icon(
                                    imageVector = if (isSaved) Icons.Filled.Check else Icons.Outlined.Add,
                                    contentDescription = stringResource(R.string.cd_spotify_save_library),
                                    tint = if (isSaved) palette.deep else Win7Tokens.TextSecondary,
                                    modifier = Modifier.size(20.dp)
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
internal fun WmpSpotifyAlbumDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: SpotifyDiscoveryActions
) {
    val album = spotifyState.selectedAlbum
    val tracks = spotifyState.selectedAlbumTracks
    val isSaved = album != null && (
        spotifyState.isUriSaved(album.uri) ||
            spotifyState.savedAlbums.any { it.id == album.id }
        )

    LazyColumn(
        contentPadding = PaddingValues(
            top = topChromePadding + 12.dp,
            bottom = bottomChromePadding + 16.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_album_detail")
    ) {
        if (album == null) {
            item { Text("No album selected.", color = Win7Tokens.TextSecondary) }
            return@LazyColumn
        }

        item(key = "wmp_sp_album_hero") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                CadenceArtwork(
                    artworkUrl = album.imageUrl,
                    contentDescription = album.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(92.dp),
                    shape = RoundedCornerShape(4.dp),
                    fallbackLabel = album.name
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        text = album.artists + (album.releaseYear?.let { " • $it" }.orEmpty()),
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = Win7Tokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WmpAeroGlossyButton(
                            label = "Play",
                            leadingIcon = Icons.Filled.PlayArrow,
                            selected = true,
                            palette = palette,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) }
                        )
                        WmpAeroGlossyButton(
                            label = if (isSaved) "In Library" else "Add Album",
                            leadingIcon = if (isSaved) Icons.Filled.Check else Icons.Outlined.Add,
                            selected = isSaved,
                            palette = palette,
                            onClick = { actions.onToggleSaveAlbum(album, tracks) },
                            modifier = Modifier.testTag("wmp_spotify_save_album")
                        )
                    }
                }
            }
        }

        if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(26.dp))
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
                item(key = "wmp_sp_disc_$discNum") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 6.dp,
                                end = 6.dp,
                                top = if (discIdx == 0) 2.dp else 10.dp,
                                bottom = 2.dp
                            ),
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

            items(discTracks, key = { "wmp_alt_${it.index}_${it.value.uri}" }) { indexed ->
                val idx = indexed.index
                val track = indexed.value
                WmpSpotifyTrackRow(
                    track = track,
                    isPlaying = track.uri == currentPlayingTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    imageLoader = imageLoader,
                    showArtwork = false,
                    trackIndex = track.trackNumber.takeIf { it > 0 } ?: (idx + 1),
                    onClick = { actions.onPlayCatalogTracks(orderedTracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) }
                )
            }
        }
    }
}

@Composable
internal fun WmpSpotifyPlaylistDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    actions: SpotifyDiscoveryActions
) {
    val playlist = spotifyState.selectedPlaylist
    val tracks = spotifyState.selectedPlaylistTracks

    LazyColumn(
        contentPadding = PaddingValues(
            top = topChromePadding + 12.dp,
            bottom = bottomChromePadding + 16.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(WmpSpotifyCanvasBrush)
            .testTag("wmp_spotify_playlist_detail")
    ) {
        if (playlist == null) {
            item { Text("No playlist selected.", color = Win7Tokens.TextSecondary) }
            return@LazyColumn
        }

        item(key = "wmp_sp_pl_hero") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                CadenceArtwork(
                    artworkUrl = playlist.imageUrl,
                    contentDescription = playlist.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(88.dp),
                    shape = RoundedCornerShape(4.dp),
                    fallbackLabel = playlist.name
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = playlist.name,
                        fontFamily = OpenSansFamily,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Win7Tokens.ControlPanelHeading,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            if (playlist.ownerName.isNotBlank()) append("${playlist.ownerName} • ")
                            append("${tracks.size.takeIf { it > 0 } ?: playlist.totalTracks} tracks")
                        },
                        fontFamily = OpenSansFamily,
                        fontSize = 12.sp,
                        color = Win7Tokens.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WmpAeroGlossyButton(
                            label = "Play",
                            leadingIcon = Icons.Filled.PlayArrow,
                            selected = true,
                            palette = palette,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) }
                        )
                        WmpAeroGlossyButton(
                            label = "Shuffle",
                            leadingIcon = Icons.Outlined.Shuffle,
                            selected = false,
                            palette = palette,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, true) }
                        )
                    }
                }
            }
        }

        if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = palette.deep, modifier = Modifier.size(26.dp))
                }
            }
        }

        itemsIndexed(tracks, key = { idx, t -> "wmp_plt_${idx}_${t.uri}" }) { idx, track ->
            WmpSpotifyTrackRow(
                track = track,
                isPlaying = track.uri == currentPlayingTrackId,
                isLiked = spotifyState.isUriSaved(track.uri),
                imageLoader = imageLoader,
                onClick = { actions.onPlayCatalogTracks(tracks, idx, false) },
                onToggleLike = { actions.onToggleLikeTrack(track) }
            )
        }
    }
}

@Composable
private fun WmpSpotifySectionTitle(title: String) {
    Text(
        text = title,
        fontFamily = OpenSansFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Win7Tokens.ControlPanelHeading
    )
}

@Composable
private fun WmpSpotifyArtistTile(
    artist: SpotifyArtistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    WmpWin7ExplorerItemSurface(
        selected = false,
        onClick = onClick,
        modifier = Modifier.width(126.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
        ) {
            CadenceArtwork(
                artworkUrl = artist.imageUrl,
                contentDescription = artist.name,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = CircleShape,
                fallbackLabel = artist.name
            )
            Text(
                text = artist.name,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Win7Tokens.TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Artist",
                fontFamily = OpenSansFamily,
                fontSize = 11.sp,
                color = Win7Tokens.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WmpSpotifyTileCard(
    title: String,
    subtitle: String,
    imageUrl: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    WmpWin7ExplorerItemSurface(
        selected = false,
        onClick = onClick,
        modifier = Modifier.width(126.dp)
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CadenceArtwork(
                artworkUrl = imageUrl,
                contentDescription = title,
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(3.dp),
                fallbackLabel = title
            )
            Text(
                text = title,
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Win7Tokens.TextBody,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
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
private fun WmpSpotifyTrackRow(
    track: SpotifyTrackItem,
    isPlaying: Boolean,
    isLiked: Boolean,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    showArtwork: Boolean = true,
    trackIndex: Int? = null
) {
    WmpWin7ExplorerItemSurface(
        selected = isPlaying,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (trackIndex != null && !showArtwork) {
                Text(
                    text = trackIndex.toString(),
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    color = Win7Tokens.TextSecondary,
                    modifier = Modifier.width(22.dp),
                    textAlign = TextAlign.Center
                )
            } else if (isPlaying) {
                Icon(
                    imageVector = Icons.Filled.Equalizer,
                    contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                    tint = Color(0xFF1766C2),
                    modifier = Modifier.size(20.dp)
                )
            } else if (showArtwork) {
                CadenceArtwork(
                    artworkUrl = track.albumArtUrl,
                    contentDescription = track.name,
                    imageLoader = imageLoader,
                    modifier = Modifier.size(38.dp),
                    shape = RoundedCornerShape(2.dp),
                    fallbackLabel = track.name
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    fontFamily = OpenSansFamily,
                    fontSize = 13.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isPlaying) Color(0xFF104A8E) else Win7Tokens.TextBody,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artists} • ${formatDuration(track.durationMs)}",
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    color = Win7Tokens.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onToggleLike) {
                Icon(
                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (isLiked) Color(0xFFD63E5B) else Win7Tokens.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
