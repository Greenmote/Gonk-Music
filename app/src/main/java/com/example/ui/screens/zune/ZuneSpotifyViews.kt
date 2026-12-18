package com.example.ui.screens.zune

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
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
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun ZuneSpotifyHomeView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit
) {
    val home = spotifyState.homeFeed
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_spotify_home")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("zune_spotify_home_back")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                ZuneSectionEyebrow(text = "SPOTIFY", color = accentColor)
            }
            IconButton(onClick = actions.onRefreshHome, modifier = Modifier.testTag("zune_spotify_home_refresh")) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = stringResource(R.string.cd_spotify_refresh),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "zune_sp_home_title") {
                Text(
                    text = "spotify home",
                    fontFamily = OpenSansFamily,
                    fontSize = 42.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-1.3).sp,
                    color = ZuneColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            if (home.needsScopeReconnect) {
                item(key = "zune_sp_reconnect") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .border(1.dp, accentColor, RectangleShape)
                            .clickable(onClick = actions.onReconnectSpotify)
                            .padding(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ZuneSectionEyebrow(text = "RECONNECT SPOTIFY", color = accentColor)
                            Text(
                                text = "tap to grant recently played, top picks & follow permissions.",
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary
                            )
                        }
                    }
                }
            }

            if (home.isLoading && home.isEmpty) {
                item(key = "zune_sp_loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor, modifier = Modifier.size(28.dp))
                    }
                }
            }

            if (home.quickPicks.isNotEmpty()) {
                item(key = "zune_sp_quick_picks") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                    ) {
                        home.quickPicks.chunked(2).forEach { rowItems ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                rowItems.forEach { pick ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(52.dp)
                                            .background(Color(0xFF141414))
                                            .border(1.dp, Color(0xFF282828), RectangleShape)
                                            .clickable {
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
                                            }
                                            .padding(end = 8.dp)
                                    ) {
                                        if (pick.kind == SpotifyQuickPickKind.LIKED_SONGS) {
                                            Box(
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .background(accentColor),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Favorite,
                                                    contentDescription = pick.title,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        } else {
                                            CadenceArtwork(
                                                artworkUrl = pick.imageUrl,
                                                contentDescription = pick.title,
                                                imageLoader = imageLoader,
                                                modifier = Modifier.size(52.dp),
                                                shape = RectangleShape,
                                                fallbackLabel = pick.title
                                            )
                                        }
                                        Text(
                                            text = pick.title,
                                            fontFamily = OpenSansFamily,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = ZuneColors.TextPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            if (home.jumpBackIn.isNotEmpty()) {
                item(key = "zune_sp_jbi") {
                    ZuneSectionEyebrow(
                        text = "JUMP BACK IN",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(home.jumpBackIn, key = { "zm_jbi_${it.id}" }) { entry ->
                            ZuneSpotifySquareTile(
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
                item(key = "zune_sp_mfy") {
                    val userName = spotifyState.session.userDisplayName.takeIf { it.isNotBlank() }
                    ZuneSectionEyebrow(
                        text = if (userName != null) "MADE FOR ${userName.uppercase()}" else "MADE FOR YOU",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(home.madeForYouPlaylists, key = { "zm_mfy_${it.id}" }) { playlist ->
                            ZuneSpotifySquareTile(
                                title = playlist.name,
                                subtitle = playlist.ownerName.ifBlank { "${playlist.totalTracks} songs" },
                                imageUrl = playlist.imageUrl,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenPlaylist(playlist) }
                            )
                        }
                    }
                }
            }

            if (home.radioAndMixPlaylists.isNotEmpty()) {
                item(key = "zune_sp_radio") {
                    ZuneSectionEyebrow(
                        text = "RECOMMENDED RADIO",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(home.radioAndMixPlaylists, key = { "zm_rad_${it.id}" }) { playlist ->
                            ZuneSpotifySquareTile(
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
                item(key = "zune_sp_artists") {
                    ZuneSectionEyebrow(
                        text = "YOUR FAVORITE ARTISTS",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(home.topArtists, key = { "zm_ta_${it.id}" }) { artist ->
                            ZuneSpotifyArtistTile(
                                artist = artist,
                                imageLoader = imageLoader,
                                onClick = { actions.onOpenArtist(artist) }
                            )
                        }
                    }
                }
            }

            if (home.newReleases.isNotEmpty()) {
                item(key = "zune_sp_releases") {
                    ZuneSectionEyebrow(
                        text = "NEW RELEASES FOR YOU",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(home.newReleases, key = { "zm_nr_${it.id}" }) { album ->
                            ZuneSpotifySquareTile(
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
                    item(key = "zune_more_like_${shelfIdx}_${shelf.seedArtistName}") {
                        ZuneSectionEyebrow(
                            text = "MORE LIKE ${shelf.seedArtistName.uppercase()}",
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(shelf.artists, key = { "zm_mla_${shelfIdx}_${it.id}" }) { artist ->
                                ZuneSpotifyArtistTile(
                                    artist = artist,
                                    imageLoader = imageLoader,
                                    onClick = { actions.onOpenArtist(artist) }
                                )
                            }
                            items(shelf.albums, key = { "zm_mlb_${shelfIdx}_${it.id}" }) { album ->
                                ZuneSpotifySquareTile(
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
                item(key = "zune_sp_top_h") {
                    ZuneSectionEyebrow(
                        text = "ON REPEAT",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
                itemsIndexed(
                    home.topTracks.take(8),
                    key = { idx, t -> "zm_top_${idx}_${t.uri}" }
                ) { idx, track ->
                    ZuneSpotifyTrackRow(
                        track = track,
                        isPlaying = track.uri == currentPlayingTrackId,
                        isLiked = spotifyState.isUriSaved(track.uri),
                        accentColor = accentColor,
                        onClick = { actions.onPlayCatalogTracks(home.topTracks, idx, false) },
                        onToggleLike = { actions.onToggleLikeTrack(track) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            if (home.recentlyPlayedTracks.isNotEmpty()) {
                item(key = "zune_sp_rec_h") {
                    ZuneSectionEyebrow(
                        text = "RECENTLY PLAYED",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
                itemsIndexed(
                    home.recentlyPlayedTracks.take(8),
                    key = { idx, t -> "zm_rec_${idx}_${t.uri}" }
                ) { idx, track ->
                    ZuneSpotifyTrackRow(
                        track = track,
                        isPlaying = track.uri == currentPlayingTrackId,
                        isLiked = spotifyState.isUriSaved(track.uri),
                        accentColor = accentColor,
                        onClick = { actions.onPlayCatalogTracks(home.recentlyPlayedTracks, idx, false) },
                        onToggleLike = { actions.onToggleLikeTrack(track) },
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                }
            }

            if (home.recentlySavedAlbums.isNotEmpty()) {
                item(key = "zune_sp_saved_albums") {
                    ZuneSectionEyebrow(
                        text = "FROM YOUR LIBRARY",
                        color = accentColor,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(home.recentlySavedAlbums, key = { "zm_rsa_${it.id}" }) { album ->
                            ZuneSpotifySquareTile(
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
    }
}

@Composable
internal fun ZuneSpotifyPlaylistsView(
    playlists: List<SpotifyPlaylistItem>,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenPlaylist: (SpotifyPlaylistItem) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_spotify_playlists")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("zune_playlists_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            ZuneSectionEyebrow(text = "SPOTIFY PLAYLISTS", color = accentColor)
        }

        Text(
            text = "playlists",
            fontFamily = OpenSansFamily,
            fontSize = 44.sp,
            fontWeight = FontWeight.Light,
            letterSpacing = (-1.3).sp,
            color = ZuneColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
        )

        if (playlists.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    text = "no saved spotify playlists found yet.",
                    fontFamily = OpenSansFamily,
                    fontSize = 15.sp,
                    color = ZuneColors.TextSecondary
                )
            }
            return
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(playlists, key = { it.id }) { pl ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clickable { onOpenPlaylist(pl) }
                        .testTag("zune_playlist_${pl.id}")
                ) {
                    CadenceArtwork(
                        artworkUrl = pl.imageUrl,
                        contentDescription = pl.name,
                        imageLoader = imageLoader,
                        modifier = Modifier.fillMaxSize(),
                        shape = RectangleShape,
                        fallbackLabel = pl.name
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000))
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = pl.name,
                            fontFamily = OpenSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${pl.totalTracks} songs",
                            fontFamily = OpenSansFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZuneSpotifyArtistDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit
) {
    val artist = spotifyState.selectedArtist
    val topTracks = spotifyState.selectedArtistTopTracks
    val albums = spotifyState.selectedArtistAlbums
    val isFollowing = artist != null && (
        spotifyState.isUriSaved(artist.uri) ||
            spotifyState.followedArtists.any { it.id == artist.id }
        )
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_spotify_artist_detail")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("zune_sp_artist_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            ZuneSectionEyebrow(text = "SPOTIFY ARTIST", color = accentColor)
        }

        if (artist == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("no artist selected", color = ZuneColors.TextSecondary)
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "zune_ar_hero") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = artist.imageUrl,
                            contentDescription = artist.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(84.dp),
                            shape = CircleShape,
                            fallbackLabel = artist.name
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name.lowercase(),
                                fontFamily = OpenSansFamily,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (artist.followers > 0) {
                                Text(
                                    text = "${NumberFormat.getIntegerInstance(Locale.US).format(artist.followers)} followers",
                                    fontFamily = OpenSansFamily,
                                    fontSize = 12.sp,
                                    color = ZuneColors.TextSecondary
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZuneActionChip(
                            label = if (isFollowing) "FOLLOWING" else "FOLLOW",
                            highlighted = isFollowing,
                            accentColor = accentColor,
                            onClick = { actions.onToggleFollowArtist(artist) },
                            testTag = "zune_sp_follow_artist"
                        )
                        if (topTracks.isNotEmpty()) {
                            ZuneActionChip(
                                label = "SHUFFLE",
                                highlighted = false,
                                accentColor = accentColor,
                                onClick = { actions.onPlayCatalogTracks(topTracks, 0, true) },
                                testTag = "zune_sp_shuffle_artist"
                            )
                        }
                    }
                }
            }

            if (spotifyState.isLoadingDetail && topTracks.isEmpty() && albums.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor, modifier = Modifier.size(26.dp))
                    }
                }
            }

            if (topTracks.isNotEmpty()) {
                item {
                    ZuneSectionEyebrow(text = "TOP SONGS", color = accentColor, modifier = Modifier.padding(top = 6.dp))
                }
                itemsIndexed(topTracks, key = { idx, t -> "z_att_${idx}_${t.uri}" }) { idx, track ->
                    ZuneSpotifyTrackRow(
                        track = track,
                        isPlaying = track.uri == currentPlayingTrackId,
                        isLiked = spotifyState.isUriSaved(track.uri),
                        accentColor = accentColor,
                        onClick = { actions.onPlayCatalogTracks(topTracks, idx, false) },
                        onToggleLike = { actions.onToggleLikeTrack(track) }
                    )
                }
            }

            if (albums.isNotEmpty() || spotifyState.isLoadingMoreArtistAlbums) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            ZuneSectionEyebrow(text = "DISCOGRAPHY (${albums.size})", color = accentColor)
                            if (spotifyState.isLoadingMoreArtistAlbums) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(color = accentColor, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = "loading all…",
                                        fontFamily = OpenSansFamily,
                                        fontSize = 12.sp,
                                        color = ZuneColors.TextSecondary
                                    )
                                }
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val tabs = buildList {
                                add("ALL" to "all (${albums.size})")
                                if (studioAlbums.isNotEmpty()) add("ALBUMS" to "albums (${studioAlbums.size})")
                                if (singles.isNotEmpty()) add("SINGLES" to "singles (${singles.size})")
                                if (compilations.isNotEmpty()) add("COMPILATIONS" to "compilations (${compilations.size})")
                            }
                            items(tabs, key = { it.first }) { (key, label) ->
                                val active = selectedTypeFilter == key
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable { selectedTypeFilter = key },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = OpenSansFamily,
                                        fontSize = 16.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Light,
                                        color = if (active) accentColor else ZuneColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
                items(visibleReleases, key = { "z_aal_${it.id}" }) { album ->
                    val isSaved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp)
                            .clickable { actions.onOpenAlbum(album) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = album.imageUrl,
                            contentDescription = album.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(50.dp),
                            shape = RectangleShape,
                            fallbackLabel = album.name
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = album.name,
                                fontFamily = OpenSansFamily,
                                fontSize = 16.sp,
                                color = ZuneColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(album.releaseYear, album.albumType).joinToString(" • ").lowercase(),
                                fontFamily = OpenSansFamily,
                                fontSize = 12.sp,
                                color = ZuneColors.TextSecondary
                            )
                        }
                        IconButton(onClick = { actions.onToggleSaveAlbum(album, album.inlineTracks) }) {
                            Icon(
                                imageVector = if (isSaved) Icons.Filled.Check else Icons.Outlined.Add,
                                contentDescription = stringResource(R.string.cd_spotify_save_library),
                                tint = if (isSaved) accentColor else ZuneColors.TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ZuneSpotifyAlbumDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit
) {
    val album = spotifyState.selectedAlbum
    val tracks = spotifyState.selectedAlbumTracks
    val isSaved = album != null && (
        spotifyState.isUriSaved(album.uri) ||
            spotifyState.savedAlbums.any { it.id == album.id }
        )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_spotify_album_detail")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("zune_sp_album_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            ZuneSectionEyebrow(text = "SPOTIFY ALBUM", color = accentColor)
        }

        if (album == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("no album selected", color = ZuneColors.TextSecondary)
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "zune_al_hero") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = album.imageUrl,
                            contentDescription = album.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(94.dp),
                            shape = RectangleShape,
                            fallbackLabel = album.name
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = album.name,
                                fontFamily = OpenSansFamily,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = (album.artists + (album.releaseYear?.let { " • $it" }.orEmpty())).lowercase(),
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZuneActionChip(
                            label = "PLAY",
                            highlighted = true,
                            accentColor = accentColor,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) },
                            testTag = "zune_sp_album_play"
                        )
                        ZuneActionChip(
                            label = if (isSaved) "IN LIBRARY" else "ADD ALBUM",
                            highlighted = isSaved,
                            accentColor = accentColor,
                            onClick = { actions.onToggleSaveAlbum(album, tracks) },
                            testTag = "zune_sp_album_save"
                        )
                    }
                }
            }

            if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor, modifier = Modifier.size(26.dp))
                    }
                }
            }

            itemsIndexed(tracks, key = { idx, t -> "z_alt_${idx}_${t.uri}" }) { idx, track ->
                ZuneSpotifyTrackRow(
                    track = track,
                    isPlaying = track.uri == currentPlayingTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    accentColor = accentColor,
                    onClick = { actions.onPlayCatalogTracks(tracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) }
                )
            }
        }
    }
}

@Composable
internal fun ZuneSpotifyPlaylistDetailView(
    spotifyState: SpotifyUiState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    imageLoader: ImageLoader,
    actions: SpotifyDiscoveryActions,
    onBack: () -> Unit
) {
    val playlist = spotifyState.selectedPlaylist
    val tracks = spotifyState.selectedPlaylistTracks

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .statusBarsPadding()
            .testTag("zune_spotify_playlist_detail")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 16.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("zune_sp_pl_back")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            ZuneSectionEyebrow(text = "SPOTIFY PLAYLIST", color = accentColor)
        }

        if (playlist == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("no playlist selected", color = ZuneColors.TextSecondary)
            }
            return
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "zune_pl_hero") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CadenceArtwork(
                            artworkUrl = playlist.imageUrl,
                            contentDescription = playlist.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.size(90.dp),
                            shape = RectangleShape,
                            fallbackLabel = playlist.name
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playlist.name,
                                fontFamily = OpenSansFamily,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Light,
                                color = ZuneColors.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (playlist.ownerName.isNotBlank()) append("${playlist.ownerName.lowercase()} • ")
                                    append("${tracks.size.takeIf { it > 0 } ?: playlist.totalTracks} songs")
                                },
                                fontFamily = OpenSansFamily,
                                fontSize = 13.sp,
                                color = ZuneColors.TextSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ZuneActionChip(
                            label = "PLAY",
                            highlighted = true,
                            accentColor = accentColor,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, false) },
                            testTag = "zune_sp_pl_play"
                        )
                        ZuneActionChip(
                            label = "SHUFFLE",
                            highlighted = false,
                            accentColor = accentColor,
                            onClick = { actions.onPlayCatalogTracks(tracks, 0, true) },
                            testTag = "zune_sp_pl_shuffle"
                        )
                    }
                }
            }

            if (spotifyState.isLoadingDetail && tracks.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor, modifier = Modifier.size(26.dp))
                    }
                }
            }

            itemsIndexed(tracks, key = { idx, t -> "z_plt_${idx}_${t.uri}" }) { idx, track ->
                ZuneSpotifyTrackRow(
                    track = track,
                    isPlaying = track.uri == currentPlayingTrackId,
                    isLiked = spotifyState.isUriSaved(track.uri),
                    accentColor = accentColor,
                    onClick = { actions.onPlayCatalogTracks(tracks, idx, false) },
                    onToggleLike = { actions.onToggleLikeTrack(track) }
                )
            }
        }
    }
}

@Composable
internal fun ZuneSpotifyTrackRow(
    track: SpotifyTrackItem,
    isPlaying: Boolean,
    isLiked: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isPlaying) {
            Icon(
                imageVector = Icons.Filled.Equalizer,
                contentDescription = stringResource(R.string.cd_now_playing_equalizer),
                tint = accentColor,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                fontFamily = OpenSansFamily,
                fontSize = 17.sp,
                fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isPlaying) accentColor else ZuneColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artists.lowercase()} • ${formatDuration(track.durationMs)}",
                fontFamily = OpenSansFamily,
                fontSize = 12.sp,
                color = ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleLike) {
            Icon(
                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = stringResource(R.string.cd_favorite),
                tint = if (isLiked) accentColor else ZuneColors.TextMuted,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun ZuneSpotifySquareTile(
    title: String,
    subtitle: String,
    imageUrl: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(134.dp)
            .clickable(onClick = onClick)
    ) {
        CadenceArtwork(
            artworkUrl = imageUrl,
            contentDescription = title,
            imageLoader = imageLoader,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            fallbackLabel = title
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000)))
        )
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
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle.lowercase(),
                fontFamily = OpenSansFamily,
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ZuneSpotifyArtistTile(
    artist: SpotifyArtistItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .width(96.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        CadenceArtwork(
            artworkUrl = artist.imageUrl,
            contentDescription = artist.name,
            imageLoader = imageLoader,
            modifier = Modifier.size(84.dp),
            shape = CircleShape,
            fallbackLabel = artist.name
        )
        Text(
            text = artist.name.lowercase(),
            fontFamily = OpenSansFamily,
            fontSize = 12.sp,
            color = ZuneColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ZuneActionChip(
    label: String,
    highlighted: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .background(if (highlighted) accentColor else Color.Transparent, RectangleShape)
            .border(1.5.dp, if (highlighted) accentColor else Color.White.copy(alpha = 0.7f), RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = OpenSansFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            color = Color.White
        )
    }
}
