package com.example.ui.screens.wmp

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.screens.RecentlyPlayedEntry
import com.example.ui.theme.OpenSansFamily
import com.example.ui.theme.SplineSansMonoFamily

private enum class WmpHomeSubMode(val label: String) {
    LIBRARY("Library Home"),
    SPOTIFY("Spotify Home")
}

private val WmpHomeCanvasBrush = Brush.verticalGradient(
    0f to Color.White,
    0.88f to Color.White,
    1f to Color(0xFFF3F8FE)
)

@Composable
internal fun WmpHomeView(
    libraryState: CadenceLibraryState,
    spotifyState: SpotifyUiState,
    isSpotifyActive: Boolean,
    spotifyActions: SpotifyDiscoveryActions,
    currentPlayingTrackId: String?,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    topChromePadding: Dp,
    bottomChromePadding: Dp,
    listState: LazyListState,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit,
    onLongPressAlbum: (AlbumSummary) -> Unit,
    onReshuffleHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var subMode by rememberSaveable { mutableStateOf(WmpHomeSubMode.LIBRARY) }
    val effectiveSubMode = if (isSpotifyActive) subMode else WmpHomeSubMode.LIBRARY

    if (effectiveSubMode == WmpHomeSubMode.SPOTIFY && isSpotifyActive) {
        Column(modifier = modifier.fillMaxSize().background(WmpHomeCanvasBrush)) {
            WmpHomeSubModeBar(
                selected = effectiveSubMode,
                palette = palette,
                topPadding = topChromePadding,
                onSelect = { subMode = it }
            )
            Box(modifier = Modifier.weight(1f)) {
                WmpSpotifyHomeView(
                    spotifyState = spotifyState,
                    currentPlayingTrackId = currentPlayingTrackId,
                    palette = palette,
                    imageLoader = imageLoader,
                    topChromePadding = 4.dp,
                    bottomChromePadding = bottomChromePadding,
                    actions = spotifyActions
                )
            }
        }
        return
    }

    val randomPicks = libraryState.homeRandomPicks
    val staticShelves = libraryState.homeStaticShelves
    val recentlyPlayedEntries = libraryState.recentlyPlayedEntries

    if (libraryState.tracks.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(WmpHomeCanvasBrush)
        ) {
            if (isSpotifyActive) {
                WmpHomeSubModeBar(
                    selected = effectiveSubMode,
                    palette = palette,
                    topPadding = topChromePadding,
                    onSelect = { subMode = it }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isSpotifyActive) 16.dp else topChromePadding + 24.dp,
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
                    Text(
                        text = "Scan local music folders or connect a server in Settings to populate Recently Played, Random Albums, and Artists.",
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        color = Win7Tokens.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    WmpAeroGlossyButton(
                        label = "Open Settings",
                        selected = true,
                        palette = palette,
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("wmp_home_open_settings")
                    )
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            top = topChromePadding + 6.dp,
            bottom = bottomChromePadding + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(WmpHomeCanvasBrush)
            .testTag("wmp_home_list")
    ) {
        if (isSpotifyActive) {
            item(key = "wmp_home_submode") {
                WmpHomeSubModeBar(
                    selected = effectiveSubMode,
                    palette = palette,
                    topPadding = 2.dp,
                    onSelect = { subMode = it }
                )
            }
        }

        // 1. Compact Aero Quick Action Bar (no "Music Library Home" header)
        item(key = "wmp_home_quick_actions") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp)
            ) {
                WmpAeroGlossyButton(
                    label = "Shuffle All",
                    leadingIcon = Icons.Outlined.Shuffle,
                    selected = true,
                    palette = palette,
                    onClick = { onPlayTracks(libraryState.tracks, 0, true) },
                    modifier = Modifier.testTag("wmp_home_shuffle_all")
                )
                if (staticShelves.favoriteTracks.isNotEmpty()) {
                    WmpAeroGlossyButton(
                        label = "Favourites (${staticShelves.favoriteTracks.size})",
                        leadingIcon = Icons.Filled.Favorite,
                        selected = false,
                        palette = palette,
                        onClick = { onPlayTracks(staticShelves.favoriteTracks, 0, true) },
                        modifier = Modifier.testTag("wmp_home_play_favorites")
                    )
                } else if (randomPicks.randomAlbums.isNotEmpty()) {
                    WmpAeroGlossyButton(
                        label = "Surprise Album",
                        leadingIcon = Icons.Filled.PlayArrow,
                        selected = false,
                        palette = palette,
                        onClick = { onPlayTracks(randomPicks.randomAlbums.first().tracks, 0, false) }
                    )
                }
                Spacer(Modifier.weight(1f))
                WmpAeroGlossyButton(
                    label = "Reshuffle",
                    leadingIcon = Icons.Outlined.Refresh,
                    selected = false,
                    palette = palette,
                    onClick = onReshuffleHome,
                    modifier = Modifier.testTag("wmp_home_reshuffle_button")
                )
            }
        }

        // 2. Recently Played (Songs, Albums, and Artists)
        if (recentlyPlayedEntries.isNotEmpty()) {
            item(key = "wmp_home_recently_played") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WmpHomeSectionHeader(
                        title = "Recently Played",
                        actionLabel = "Play songs",
                        onAction = { onPlayTracks(libraryState.recentlyPlayedTracks, 0, false) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(recentlyPlayedEntries, key = { "wmp_${it.key}" }) { entry ->
                            when (entry) {
                                is RecentlyPlayedEntry.Album -> {
                                    val album = entry.album
                                    WmpWin7ExplorerItemSurface(
                                        selected = false,
                                        onClick = { onOpenAlbum(album.key) },
                                        onLongClick = { onLongPressAlbum(album) },
                                        modifier = Modifier.width(132.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(6.dp)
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
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = album.name,
                                                fontFamily = OpenSansFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Win7Tokens.TextBody,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Album • ${album.artist}",
                                                fontFamily = OpenSansFamily,
                                                fontSize = 10.5.sp,
                                                color = Win7Tokens.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                is RecentlyPlayedEntry.Artist -> {
                                    val artist = entry.artist
                                    WmpWin7ExplorerItemSurface(
                                        selected = false,
                                        onClick = { onOpenArtist(artist.name) },
                                        modifier = Modifier.width(132.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(6.dp)
                                        ) {
                                            WmpJewelCaseArtworkFrame(
                                                artworkUrl = artist.artworkUrl,
                                                contentDescription = artist.name,
                                                fallbackLabel = artist.name,
                                                imageLoader = imageLoader,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1f)
                                            )
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = artist.name,
                                                fontFamily = OpenSansFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Win7Tokens.TextBody,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Artist",
                                                fontFamily = OpenSansFamily,
                                                fontSize = 10.5.sp,
                                                color = Win7Tokens.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                is RecentlyPlayedEntry.Song -> {
                                    val track = entry.track
                                    val isCurrent = track.fileId == currentPlayingTrackId
                                    WmpWin7ExplorerItemSurface(
                                        selected = isCurrent,
                                        onClick = { onPlayTracks(libraryState.recentlyPlayedTracks, entry.recentTrackIndex, false) },
                                        onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                                        modifier = Modifier.width(132.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(1f)
                                            ) {
                                                CadenceArtwork(
                                                    artworkUrl = track.artworkUrl,
                                                    contentDescription = track.title,
                                                    imageLoader = imageLoader,
                                                    modifier = Modifier.fillMaxSize(),
                                                    shape = RoundedCornerShape(3.dp),
                                                    fallbackLabel = track.album
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(4.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(
                                                            if (isCurrent) palette.deep else Color(0xCC0D1B2A)
                                                        )
                                                        .padding(4.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isCurrent) Icons.Filled.Equalizer else Icons.Filled.PlayArrow,
                                                        contentDescription = if (isCurrent) "Now playing" else "Play song",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = track.title,
                                                fontFamily = OpenSansFamily,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isCurrent) palette.deep else Win7Tokens.TextBody,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Song • ${track.artist}",
                                                fontFamily = OpenSansFamily,
                                                fontSize = 10.5.sp,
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
                }
            }
        }

        // 3. Random Albums (CD Jewel-Case Tiles)
        if (randomPicks.randomAlbums.isNotEmpty()) {
            item(key = "wmp_home_random_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WmpHomeSectionHeader(
                        title = "Random Albums",
                        actionLabel = "Reshuffle",
                        onAction = onReshuffleHome
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(randomPicks.randomAlbums, key = { "wmp_rand_alb_${it.key}" }) { album ->
                            WmpJewelCaseAlbumCard(
                                album = album,
                                imageLoader = imageLoader,
                                onClick = { onOpenAlbum(album.key) },
                                onLongClick = { onLongPressAlbum(album) },
                                modifier = Modifier.width(136.dp)
                            )
                        }
                    }
                }
            }
        }

        // 4. Random Artists
        if (randomPicks.randomArtists.isNotEmpty()) {
            item(key = "wmp_home_random_artists") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WmpHomeSectionHeader(
                        title = "Random Artists",
                        actionLabel = "Reshuffle",
                        onAction = onReshuffleHome
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(randomPicks.randomArtists, key = { "wmp_rand_art_${it.name}" }) { artist ->
                            WmpWin7ExplorerItemSurface(
                                selected = false,
                                onClick = { onOpenArtist(artist.name) },
                                modifier = Modifier.width(136.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(6.dp)
                                ) {
                                    WmpJewelCaseArtworkFrame(
                                        artworkUrl = artist.artworkUrl,
                                        contentDescription = artist.name,
                                        fallbackLabel = artist.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = artist.name,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Win7Tokens.TextBody,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${artist.albumCount} albums",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 10.5.sp,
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
        }

        // 5. Explore Genres
        if (staticShelves.featuredGenres.isNotEmpty()) {
            item(key = "wmp_home_genres") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WmpHomeSectionHeader(title = "Explore Genres")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(staticShelves.featuredGenres, key = { "wmp_home_genre_${it.name}" }) { genre ->
                            WmpWin7ExplorerItemSurface(
                                selected = false,
                                onClick = { onOpenGenre(genre.name) },
                                modifier = Modifier.width(152.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CadenceArtwork(
                                        artworkUrl = genre.artworkUrl,
                                        contentDescription = genre.name,
                                        imageLoader = imageLoader,
                                        modifier = Modifier.size(40.dp),
                                        shape = RoundedCornerShape(3.dp),
                                        fallbackLabel = genre.name
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = genre.name,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Win7Tokens.TextBody,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${genre.trackCount} songs",
                                            fontFamily = SplineSansMonoFamily,
                                            fontSize = 10.sp,
                                            color = Win7Tokens.TextSecondary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Rediscover Songs
        if (randomPicks.rediscoverTracks.isNotEmpty()) {
            item(key = "wmp_home_rediscover") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    WmpHomeSectionHeader(
                        title = "Rediscover Songs",
                        actionLabel = "Play mix",
                        onAction = { onPlayTracks(randomPicks.rediscoverTracks, 0, false) }
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        randomPicks.rediscoverTracks.take(4).forEachIndexed { idx, track ->
                            WmpTrackRow(
                                track = track,
                                indexLabel = "${idx + 1}",
                                isPlaying = track.fileId == currentPlayingTrackId,
                                imageLoader = imageLoader,
                                showArt = true,
                                onClick = { onPlayTracks(randomPicks.rediscoverTracks, idx, false) },
                                onLongClick = { if (track.isPlexTrack || track.isYtMusicTrack) onLongPressTrack(track) },
                                onToggleFavorite = { onToggleFavorite(track) }
                            )
                        }
                    }
                }
            }
        }

        // 7. Recently Added Albums
        if (staticShelves.recentlyAddedAlbums.isNotEmpty()) {
            item(key = "wmp_home_recently_added") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WmpHomeSectionHeader(title = "Recently Added")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(staticShelves.recentlyAddedAlbums, key = { "wmp_recent_add_${it.key}" }) { album ->
                            WmpJewelCaseAlbumCard(
                                album = album,
                                imageLoader = imageLoader,
                                onClick = { onOpenAlbum(album.key) },
                                onLongClick = { onLongPressAlbum(album) },
                                modifier = Modifier.width(136.dp)
                            )
                        }
                    }
                }
            }
        }

        // 8. Saved Offline Albums
        if (staticShelves.offlineAlbums.isNotEmpty()) {
            item(key = "wmp_home_offline") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DownloadDone,
                            contentDescription = null,
                            tint = Win7Tokens.ControlPanelHeading,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Saved Offline",
                            fontFamily = OpenSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Win7Tokens.ControlPanelHeading
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(staticShelves.offlineAlbums, key = { "wmp_offline_${it.key}" }) { album ->
                            WmpJewelCaseAlbumCard(
                                album = album,
                                imageLoader = imageLoader,
                                onClick = { onOpenAlbum(album.key) },
                                onLongClick = { onLongPressAlbum(album) },
                                modifier = Modifier.width(136.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WmpHomeSubModeBar(
    selected: WmpHomeSubMode,
    palette: WmpAeroPalette,
    topPadding: Dp,
    onSelect: (WmpHomeSubMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPadding + 6.dp, bottom = 4.dp, start = 14.dp, end = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WmpHomeSubMode.entries.forEach { mode ->
            WmpAeroGlossyButton(
                label = mode.label,
                selected = selected == mode,
                palette = palette,
                onClick = { onSelect(mode) },
                modifier = Modifier.testTag("wmp_home_submode_${mode.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun WmpHomeSectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Win7Tokens.ControlPanelHeading
        )
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = OpenSansFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF0066CC)
                )
            }
        }
    }
}
