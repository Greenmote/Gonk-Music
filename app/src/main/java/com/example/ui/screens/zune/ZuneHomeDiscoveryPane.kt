package com.example.ui.screens.zune

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.screens.RecentlyPlayedEntry
import com.example.ui.theme.OpenSansFamily

private val ZuneRecentTileScrimBrush = Brush.verticalGradient(
    0.0f to Color(0x66000000),
    0.28f to Color.Transparent,
    0.50f to Color.Transparent,
    1f to Color(0xE6000000)
)

private val ZuneAlbumTileScrimBrush = Brush.verticalGradient(
    0.36f to Color.Transparent,
    1f to Color(0xDE000000)
)

/**
 * Zune HD Metro Home Discovery Pane (replaces Quickplay as the first panorama tab):
 * Oversized lowercase Light typography, pure OLED black canvas, signature Pink->Orange
 * Shuffle All hero tile, Recently Played (Songs, Albums, Artists), Random Albums, Random Artists,
 * Rediscover Songs, Explore Genres, Recently Added, and Saved Offline shelves.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ZuneHomeDiscoveryPane(
    libraryState: CadenceLibraryState,
    listState: LazyListState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit,
    onLongPressAlbum: (AlbumSummary) -> Unit,
    onReshuffleHome: () -> Unit = {}
) {
    val randomPicks = libraryState.homeRandomPicks
    val staticShelves = libraryState.homeStaticShelves
    val recentlyPlayedEntries = libraryState.recentlyPlayedEntries
    val rediscoverPreview = remember(randomPicks) {
        randomPicks.rediscoverTracks.take(4)
    }
    val heroBrush = remember(accentColor) { zuneSignatureBrush(accentColor) }
    val genreBorderColor = remember(accentColor) { accentColor.copy(alpha = 0.55f) }

    val recentlyPlayedRows = remember(recentlyPlayedEntries) { recentlyPlayedEntries.chunked(4) }
    val randomAlbumRows = remember(randomPicks.randomAlbums) { randomPicks.randomAlbums.chunked(4) }
    val randomArtistRows = remember(randomPicks.randomArtists) { randomPicks.randomArtists.chunked(4) }
    val genreRows = remember(staticShelves.featuredGenres) { staticShelves.featuredGenres.chunked(4) }
    val recentlyAddedRows = remember(staticShelves.recentlyAddedAlbums) { staticShelves.recentlyAddedAlbums.chunked(4) }
    val offlineAlbumRows = remember(staticShelves.offlineAlbums) { staticShelves.offlineAlbums.chunked(4) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 2.dp, bottom = 36.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("zune_home_discovery_pane")
    ) {
        // 1. Oversized lowercase title + Signature Zune Shuffle All hero tile
        item(key = "zune_home_hero", contentType = "hero") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 8.dp, bottom = 20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "home",
                        fontFamily = OpenSansFamily,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.3).sp,
                        color = ZuneColors.TextPrimary
                    )
                    if (libraryState.tracks.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onReshuffleHome)
                                .padding(horizontal = 8.dp)
                                .testTag("zune_home_reshuffle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reshuffle home picks",
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "RESHUFFLE",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                                color = accentColor
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (libraryState.tracks.isEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Text(
                            text = "your music collection is empty. scan local folders or connect a server in settings to populate home.",
                            fontFamily = OpenSansFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Light,
                            color = ZuneColors.TextSecondary
                        )
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .background(accentColor)
                                .clickable(onClick = onOpenSettings)
                                .padding(horizontal = 18.dp, vertical = 12.dp)
                                .testTag("zune_home_empty_settings"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "open settings",
                                fontFamily = OpenSansFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .background(heroBrush)
                            .clickable { onPlayTracks(libraryState.tracks, 0, true) }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("zune_home_shuffle_tile")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text(
                                    text = "shuffle all",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Light,
                                    color = Color.White
                                )
                                Text(
                                    text = "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.Shuffle,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }

        if (libraryState.tracks.isEmpty()) return@LazyColumn

        // 2. RECENTLY PLAYED (Songs, Albums, and Artists)
        if (recentlyPlayedEntries.isNotEmpty()) {
            item(key = "zune_home_recently_played_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "RECENTLY PLAYED",
                    actionLabel = "PLAY SONGS",
                    accentColor = accentColor,
                    onAction = { onPlayTracks(libraryState.recentlyPlayedTracks, 0, false) }
                )
            }
            itemsIndexed(
                items = recentlyPlayedRows,
                key = { idx, pair -> "zune_recent_pair_${idx}_${pair.first().key}" },
                contentType = { _, _ -> "zune_recent_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == recentlyPlayedRows.lastIndex) 20.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { entry ->
                        when (entry) {
                            is RecentlyPlayedEntry.Song -> {
                                val track = entry.track
                                val isCurrent = track.fileId == currentPlayingTrackId
                                ZuneRecentlyPlayedTile(
                                    artworkUrl = track.artworkUrl,
                                    fallbackLabel = track.album,
                                    typeTag = "SONG",
                                    title = track.title,
                                    subtitle = track.artist,
                                    isCurrent = isCurrent,
                                    accentColor = accentColor,
                                    imageLoader = imageLoader,
                                    onClick = { onPlayTracks(libraryState.recentlyPlayedTracks, entry.recentTrackIndex, false) },
                                    onLongClick = { onLongPressTrack(track) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            is RecentlyPlayedEntry.Album -> {
                                val album = entry.album
                                ZuneRecentlyPlayedTile(
                                    artworkUrl = album.artworkUrl,
                                    fallbackLabel = album.name,
                                    typeTag = "ALBUM",
                                    title = album.name,
                                    subtitle = album.artist,
                                    isCurrent = false,
                                    accentColor = accentColor,
                                    imageLoader = imageLoader,
                                    onClick = { onOpenAlbum(album.key) },
                                    onLongClick = { onLongPressAlbum(album) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            is RecentlyPlayedEntry.Artist -> {
                                val artist = entry.artist
                                ZuneRecentlyPlayedTile(
                                    artworkUrl = artist.artworkUrl,
                                    fallbackLabel = artist.name,
                                    typeTag = "ARTIST",
                                    title = artist.name.lowercase(),
                                    subtitle = "${artist.albumCount} albums",
                                    isCurrent = false,
                                    accentColor = accentColor,
                                    imageLoader = imageLoader,
                                    onClick = { onOpenArtist(artist.name) },
                                    onLongClick = {},
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. RANDOM ALBUMS
        if (randomPicks.randomAlbums.isNotEmpty()) {
            item(key = "zune_home_random_albums_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "RANDOM ALBUMS",
                    actionLabel = "RESHUFFLE",
                    accentColor = accentColor,
                    onAction = onReshuffleHome
                )
            }
            itemsIndexed(
                items = randomAlbumRows,
                key = { idx, pair -> "zune_rand_alb_pair_${idx}_${pair.first().key}" },
                contentType = { _, _ -> "zune_album_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == randomAlbumRows.lastIndex) 20.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { album ->
                        ZuneMetroAlbumTile(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 4. RANDOM ARTISTS
        if (randomPicks.randomArtists.isNotEmpty()) {
            item(key = "zune_home_random_artists_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "RANDOM ARTISTS",
                    actionLabel = "RESHUFFLE",
                    accentColor = accentColor,
                    onAction = onReshuffleHome
                )
            }
            itemsIndexed(
                items = randomArtistRows,
                key = { idx, pair -> "zune_rand_art_pair_${idx}_${pair.first().name}" },
                contentType = { _, _ -> "zune_artist_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == randomArtistRows.lastIndex) 20.dp else 14.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { artist ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenArtist(artist.name) }
                        ) {
                            CadenceArtwork(
                                artworkUrl = artist.artworkUrl,
                                contentDescription = artist.name,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f),
                                shape = RectangleShape,
                                fallbackLabel = artist.name,
                                decodeSizePx = 288
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = artist.name.lowercase(),
                                fontFamily = OpenSansFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = ZuneColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${artist.albumCount} albums",
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                color = ZuneColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 5. REDISCOVER SONGS (flattened directly into LazyColumn for smooth per-row virtualization)
        if (rediscoverPreview.isNotEmpty()) {
            item(key = "zune_home_rediscover_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "REDISCOVER",
                    actionLabel = "PLAY MIX",
                    accentColor = accentColor,
                    onAction = { onPlayTracks(randomPicks.rediscoverTracks, 0, false) }
                )
            }
            itemsIndexed(
                items = rediscoverPreview,
                key = { _, track -> "zune_redisc_${track.fileId}" },
                contentType = { _, _ -> "zune_rediscover_row" }
            ) { idx, track ->
                val isCurrent = track.fileId == currentPlayingTrackId
                val isLast = idx == rediscoverPreview.lastIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 8.dp,
                            bottom = if (isLast) 20.dp else 0.dp
                        )
                        .heightIn(min = 52.dp)
                        .combinedClickable(
                            onClick = { onPlayTracks(randomPicks.rediscoverTracks, idx, false) },
                            onLongClick = { onLongPressTrack(track) }
                        )
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = track.artworkUrl,
                        contentDescription = track.title,
                        imageLoader = imageLoader,
                        modifier = Modifier.size(40.dp),
                        shape = RectangleShape,
                        fallbackLabel = track.album,
                        decodeSizePx = 144
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            fontFamily = OpenSansFamily,
                            fontSize = 16.sp,
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Light,
                            color = if (isCurrent) accentColor else ZuneColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist.lowercase(),
                            fontFamily = OpenSansFamily,
                            fontSize = 12.sp,
                            color = ZuneColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(track) }) {
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (track.isFavorite) "Remove from Favourites" else "Add to Favourites",
                            tint = if (track.isFavorite) accentColor else ZuneColors.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // 6. EXPLORE GENRES
        if (staticShelves.featuredGenres.isNotEmpty()) {
            item(key = "zune_home_genres_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "GENRES",
                    accentColor = accentColor
                )
            }
            itemsIndexed(
                items = genreRows,
                key = { idx, pair -> "zune_genre_pair_${idx}_${pair.first().name}" },
                contentType = { _, _ -> "zune_genre_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == genreRows.lastIndex) 20.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { genre ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .background(Color(0xFF141414))
                                .border(1.dp, genreBorderColor, RectangleShape)
                                .clickable { onOpenGenre(genre.name) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                Text(
                                    text = genre.name.lowercase(),
                                    fontFamily = OpenSansFamily,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Light,
                                    color = ZuneColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${genre.trackCount} songs",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 11.sp,
                                    color = ZuneColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 7. RECENTLY ADDED
        if (staticShelves.recentlyAddedAlbums.isNotEmpty()) {
            item(key = "zune_home_recently_added_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "RECENTLY ADDED",
                    accentColor = accentColor
                )
            }
            itemsIndexed(
                items = recentlyAddedRows,
                key = { idx, pair -> "zune_recent_add_pair_${idx}_${pair.first().key}" },
                contentType = { _, _ -> "zune_album_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == recentlyAddedRows.lastIndex) 20.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { album ->
                        ZuneMetroAlbumTile(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // 8. SAVED OFFLINE
        if (staticShelves.offlineAlbums.isNotEmpty()) {
            item(key = "zune_home_offline_header", contentType = "section_header") {
                ZuneDiscoverySectionHeader(
                    title = "SAVED OFFLINE",
                    accentColor = accentColor
                )
            }
            itemsIndexed(
                items = offlineAlbumRows,
                key = { idx, pair -> "zune_offline_pair_${idx}_${pair.first().key}" },
                contentType = { _, _ -> "zune_album_grid_row" }
            ) { idx, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (idx == 0) 6.dp else 0.dp,
                            bottom = if (idx == offlineAlbumRows.lastIndex) 20.dp else 10.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { album ->
                        ZuneMetroAlbumTile(
                            album = album,
                            imageLoader = imageLoader,
                            onClick = { onOpenAlbum(album.key) },
                            onLongClick = { onLongPressAlbum(album) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(4 - pair.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZuneRecentlyPlayedTile(
    artworkUrl: String?,
    fallbackLabel: String,
    typeTag: String,
    title: String,
    subtitle: String,
    isCurrent: Boolean,
    accentColor: Color,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        CadenceArtwork(
            artworkUrl = artworkUrl,
            contentDescription = title,
            imageLoader = imageLoader,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    drawRect(ZuneRecentTileScrimBrush)
                },
            shape = RectangleShape,
            fallbackLabel = fallbackLabel,
            decodeSizePx = 288
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .background(Color(0xA6000000))
                .padding(horizontal = 5.dp, vertical = 2.dp)
        ) {
            Text(
                text = typeTag,
                fontFamily = OpenSansFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
        if (isCurrent) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(accentColor)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Equalizer,
                    contentDescription = "Now playing",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Text(
                text = title,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) accentColor else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontFamily = OpenSansFamily,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ZuneDiscoverySectionHeader(
    title: String,
    accentColor: Color,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ZuneSectionEyebrow(text = title)
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    fontFamily = OpenSansFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = accentColor
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ZuneMetroAlbumTile(
    album: AlbumSummary,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        CadenceArtwork(
            artworkUrl = album.artworkUrl,
            contentDescription = album.name,
            imageLoader = imageLoader,
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    drawRect(ZuneAlbumTileScrimBrush)
                },
            shape = RectangleShape,
            fallbackLabel = album.name,
            decodeSizePx = 288
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
        ) {
            Text(
                text = album.name,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = album.artist,
                fontFamily = OpenSansFamily,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
