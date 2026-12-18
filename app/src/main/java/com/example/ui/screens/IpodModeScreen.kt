package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.data.local.AppInterfaceMode
import com.example.data.local.IpodChassisColor
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.repository.RepeatMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.formatDuration
import com.example.ui.theme.InstrumentSansFamily
import com.example.ui.theme.SplineSansMonoFamily
import kotlinx.coroutines.delay

private sealed interface IpodPage {
    data object Home : IpodPage
    data object SpotifyHome : IpodPage
    data object SpotifyPlaylists : IpodPage
    data object SpotifyPlaylistTracks : IpodPage
    data object SpotifySearch : IpodPage
    data object SpotifyArtist : IpodPage
    data object SpotifyAlbum : IpodPage
    data object CoverFlow : IpodPage
    data object Artists : IpodPage
    data class ArtistAlbums(val artistName: String) : IpodPage
    data object Albums : IpodPage
    data class AlbumTracks(val albumKey: String, val albumTitle: String) : IpodPage
    data object Songs : IpodPage
    data object Genres : IpodPage
    data object Favorites : IpodPage
    data class GenreTracks(val genreName: String) : IpodPage
    data object NowPlaying : IpodPage
    data object Settings : IpodPage
    data object InterfacePicker : IpodPage
    data object ChassisColorPicker : IpodPage
    data object SpotifyQualityPicker : IpodPage
}

private fun IpodPage.isSpotifyOnlyPage(): Boolean = when (this) {
    IpodPage.SpotifyHome,
    IpodPage.SpotifyPlaylists,
    IpodPage.SpotifyPlaylistTracks,
    IpodPage.SpotifySearch,
    IpodPage.SpotifyArtist,
    IpodPage.SpotifyAlbum -> true
    else -> false
}

private data class IpodMenuEntry(
    val id: String,
    val label: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
    val showArtwork: Boolean = false,
    val swatchColor: Color? = null,
    val trailingValue: String? = null,
    val showChevron: Boolean = true,
    val isLikedAction: Boolean? = null,
    val onToggleLike: (() -> Unit)? = null,
    val onSelect: () -> Unit
)

@Composable
fun IpodModeScreen(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    chassisColor: IpodChassisColor,
    isDarkMode: Boolean,
    darkThemeOverride: Boolean?,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectChassisColor: (IpodChassisColor) -> Unit,
    onCycleDarkMode: () -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onRescanLocalLibrary: () -> Unit,
    onPickLocalFolder: () -> Unit,
    onRequestLocalAudioPermission: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val isSpotifyActive = libraryState.settings.spotifyEnabled && spotifyConnected
    val pageStack = remember { mutableStateListOf<IpodPage>(IpodPage.Home) }
    val selectedIndexStack = remember { mutableStateListOf(0) }
    // Keeps each page's last highlighted row so outgoing screens stay intact during slide transitions
    val lastSelectionByPage = remember { mutableMapOf<IpodPage, Int>() }
    // +1 = push forward (slide in from right), -1 = pop back (slide in from left)
    var navDirection by remember { mutableIntStateOf(1) }
    var spotifySearchQuery by remember { mutableStateOf("") }

    // Cover Flow flip & track selection state
    var coverFlowFlipped by remember { mutableStateOf(false) }
    var coverFlowTrackIndex by remember { mutableIntStateOf(0) }

    // Classic iPod Now Playing middle-button Favourite overlay (similar to iPod star rating mode)
    var nowPlayingFavoriteMode by remember { mutableStateOf(false) }
    LaunchedEffect(playbackState.currentTrack?.fileId) {
        nowPlayingFavoriteMode = false
    }

    // Strictly exit Spotify-only screens if Spotify is switched off or disconnected
    LaunchedEffect(isSpotifyActive) {
        if (!isSpotifyActive) {
            spotifySearchQuery = ""
            while (pageStack.size > 1 && pageStack.last().isSpotifyOnlyPage()) {
                pageStack.removeAt(pageStack.lastIndex)
                if (selectedIndexStack.size > 1) {
                    selectedIndexStack.removeAt(selectedIndexStack.lastIndex)
                }
            }
        }
    }

    val currentPage = pageStack.lastOrNull() ?: IpodPage.Home
    val currentSelection = selectedIndexStack.lastOrNull() ?: 0

    fun pushPage(page: IpodPage) {
        nowPlayingFavoriteMode = false
        if (page == IpodPage.CoverFlow) {
            coverFlowFlipped = false
            coverFlowTrackIndex = 0
        }
        val initialIdx = when (page) {
            IpodPage.ChassisColorPicker -> IpodChassisColor.entries.indexOf(chassisColor).coerceAtLeast(0)
            IpodPage.InterfacePicker -> AppInterfaceMode.entries.indexOf(libraryState.settings.interfaceMode).coerceAtLeast(0)
            else -> 0
        }
        lastSelectionByPage[currentPage] = currentSelection
        navDirection = 1
        pageStack.add(page)
        selectedIndexStack.add(initialIdx)
        lastSelectionByPage[page] = initialIdx
    }

    fun popPage() {
        if (currentPage == IpodPage.NowPlaying && nowPlayingFavoriteMode) {
            nowPlayingFavoriteMode = false
            return
        }
        if (currentPage == IpodPage.CoverFlow && coverFlowFlipped) {
            coverFlowFlipped = false
            coverFlowTrackIndex = 0
            return
        }
        nowPlayingFavoriteMode = false
        if (pageStack.size > 1) {
            lastSelectionByPage[currentPage] = currentSelection
            navDirection = -1
            pageStack.removeAt(pageStack.lastIndex)
            selectedIndexStack.removeAt(selectedIndexStack.lastIndex)
        } else if (playbackState.currentTrack != null && currentPage != IpodPage.NowPlaying) {
            pushPage(IpodPage.NowPlaying)
        }
    }

    fun setSelection(nextIndex: Int, size: Int) {
        if (size <= 0 || selectedIndexStack.isEmpty()) return
        val clamped = nextIndex.coerceIn(0, size - 1)
        selectedIndexStack[selectedIndexStack.lastIndex] = clamped
        lastSelectionByPage[currentPage] = clamped
    }

    fun stepSelection(delta: Int, size: Int) {
        if (size <= 0 || selectedIndexStack.isEmpty()) return
        val current = selectedIndexStack.last()
        val clamped = (current + delta).coerceIn(0, size - 1)
        selectedIndexStack[selectedIndexStack.lastIndex] = clamped
        lastSelectionByPage[currentPage] = clamped
    }

    BackHandler(
        enabled = pageStack.size > 1 ||
            (currentPage == IpodPage.CoverFlow && coverFlowFlipped) ||
            (currentPage == IpodPage.NowPlaying && nowPlayingFavoriteMode)
    ) {
        popPage()
    }

    fun menuItemsForPage(page: IpodPage): List<IpodMenuEntry> = when (page) {
        IpodPage.Home -> buildList {
            val favoritesCount = libraryState.tracks.count { it.isFavorite }
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry("spotify_home", "Spotify Home") {
                        if (spotifyState.homeFeed.isEmpty && !spotifyState.homeFeed.isLoading) {
                            spotifyActions.onRefreshHome()
                        }
                        pushPage(IpodPage.SpotifyHome)
                    }
                )
            }
            add(IpodMenuEntry("cover_flow", "Cover Flow", trailingValue = "${libraryState.albums.size}") { pushPage(IpodPage.CoverFlow) })
            add(IpodMenuEntry("artists", "Artists", trailingValue = "${libraryState.artists.size}") { pushPage(IpodPage.Artists) })
            add(IpodMenuEntry("albums", "Albums", trailingValue = "${libraryState.albums.size}") { pushPage(IpodPage.Albums) })
            add(IpodMenuEntry("songs", "Songs", trailingValue = "${libraryState.tracks.size}") { pushPage(IpodPage.Songs) })
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry(
                        id = "spotify_playlists",
                        label = "Playlists",
                        trailingValue = "${spotifyState.playlists.size}"
                    ) {
                        pushPage(IpodPage.SpotifyPlaylists)
                    }
                )
            }
            add(IpodMenuEntry("genres", "Genres", trailingValue = "${libraryState.genres.size}") { pushPage(IpodPage.Genres) })
            add(IpodMenuEntry("favorites", "Favourites", trailingValue = "$favoritesCount") { pushPage(IpodPage.Favorites) })
            if (isSpotifyActive) {
                add(
                    IpodMenuEntry("spotify_search", "Search Spotify") {
                        pushPage(IpodPage.SpotifySearch)
                    }
                )
            }
            add(
                IpodMenuEntry("shuffle", "Shuffle Songs", showChevron = false) {
                    if (libraryState.tracks.isNotEmpty()) {
                        onPlayTracks(libraryState.tracks, 0, true)
                        pushPage(IpodPage.NowPlaying)
                    }
                }
            )
            if (playbackState.currentTrack != null) {
                add(IpodMenuEntry("now_playing", "Now Playing") { pushPage(IpodPage.NowPlaying) })
            }
            add(IpodMenuEntry("settings", "Settings") { pushPage(IpodPage.Settings) })
        }
        IpodPage.SpotifyHome -> buildList {
            val home = spotifyState.homeFeed
            if (home.needsScopeReconnect) {
                add(
                    IpodMenuEntry(
                        id = "sp_home_reconnect",
                        label = "Reconnect Spotify",
                        subtitle = "Enable personalized Home history & top artists",
                        showChevron = true,
                        onSelect = spotifyActions.onReconnectSpotify
                    )
                )
            }
            add(
                IpodMenuEntry(
                    id = "sp_home_refresh",
                    label = if (home.isLoading) "Refreshing Home…" else "Refresh Recommendations",
                    showChevron = false,
                    onSelect = spotifyActions.onRefreshHome
                )
            )
            home.jumpBackIn.take(8).forEach { entry ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_jbi_${entry.id}",
                        label = entry.title,
                        subtitle = "Jump Back In • ${entry.subtitle}",
                        artworkUrl = entry.imageUrl,
                        showArtwork = true
                    ) {
                        when {
                            entry.playlist != null -> {
                                spotifyActions.onOpenPlaylist(entry.playlist)
                                pushPage(IpodPage.SpotifyPlaylistTracks)
                            }
                            entry.album != null -> {
                                spotifyActions.onOpenAlbum(entry.album)
                                pushPage(IpodPage.SpotifyAlbum)
                            }
                            entry.artist != null -> {
                                spotifyActions.onOpenArtist(entry.artist)
                                pushPage(IpodPage.SpotifyArtist)
                            }
                        }
                    }
                )
            }
            home.madeForYouPlaylists.take(10).forEach { pl ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_mfy_${pl.id}",
                        label = pl.name,
                        subtitle = "Made For You • ${pl.totalTracks} tracks",
                        artworkUrl = pl.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenPlaylist(pl)
                        pushPage(IpodPage.SpotifyPlaylistTracks)
                    }
                )
            }
            home.radioAndMixPlaylists.take(6).forEach { pl ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_rad_${pl.id}",
                        label = pl.name,
                        subtitle = "Recommended Radio",
                        artworkUrl = pl.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenPlaylist(pl)
                        pushPage(IpodPage.SpotifyPlaylistTracks)
                    }
                )
            }
            home.topArtists.take(10).forEach { artist ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_artist_${artist.id}",
                        label = artist.name,
                        subtitle = "Favorite Artist",
                        artworkUrl = artist.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenArtist(artist)
                        pushPage(IpodPage.SpotifyArtist)
                    }
                )
            }
            home.newReleases.take(10).forEach { album ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_album_${album.id}",
                        label = album.name,
                        subtitle = "New Release • ${album.artists}",
                        artworkUrl = album.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenAlbum(album)
                        pushPage(IpodPage.SpotifyAlbum)
                    }
                )
            }
            home.moreLikeShelves.forEachIndexed { shelfIdx, shelf ->
                shelf.artists.take(5).forEach { artist ->
                    add(
                        IpodMenuEntry(
                            id = "sp_home_mla_${shelfIdx}_${artist.id}",
                            label = artist.name,
                            subtitle = "More like ${shelf.seedArtistName}",
                            artworkUrl = artist.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenArtist(artist)
                            pushPage(IpodPage.SpotifyArtist)
                        }
                    )
                }
            }
            home.topTracks.take(8).forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_top_${idx}_${track.id}",
                        label = track.name,
                        subtitle = "On Repeat • ${track.artists}",
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(home.topTracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
            home.recentlyPlayedTracks.take(8).forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_home_recent_${idx}_${track.id}",
                        label = track.name,
                        subtitle = "Recently Played • ${track.artists}",
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(home.recentlyPlayedTracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
        }
        IpodPage.SpotifyPlaylists -> spotifyState.playlists.map { pl ->
            IpodMenuEntry(
                id = "sp_pl_${pl.id}",
                label = pl.name,
                subtitle = pl.ownerName.ifBlank { "Spotify" },
                artworkUrl = pl.imageUrl,
                showArtwork = true,
                trailingValue = "${pl.totalTracks}"
            ) {
                spotifyActions.onOpenPlaylist(pl)
                pushPage(IpodPage.SpotifyPlaylistTracks)
            }
        }
        IpodPage.SpotifyPlaylistTracks -> buildList {
            val tracks = spotifyState.selectedPlaylistTracks
            if (tracks.isNotEmpty()) {
                add(
                    IpodMenuEntry("sp_pl_play_all", "Play All (${tracks.size})", showChevron = false) {
                        spotifyActions.onPlayCatalogTracks(tracks, 0, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
                add(
                    IpodMenuEntry("sp_pl_shuffle_all", "Shuffle Playlist", showChevron = false) {
                        spotifyActions.onPlayCatalogTracks(tracks, 0, true)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
            tracks.forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_plt_${idx}_${track.id}",
                        label = track.name,
                        subtitle = track.artists,
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(tracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
        }
        IpodPage.SpotifySearch -> buildList {
            val results = spotifyState.searchResults
            results.artists.forEach { artist ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_artist_${artist.id}",
                        label = artist.name,
                        subtitle = "Artist",
                        artworkUrl = artist.imageUrl,
                        showArtwork = true
                    ) {
                        spotifyActions.onOpenArtist(artist)
                        pushPage(IpodPage.SpotifyArtist)
                    }
                )
            }
            results.tracks.forEachIndexed { idx, track ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_track_${idx}_${track.id}",
                        label = track.name,
                        subtitle = "Song • ${track.artists}",
                        artworkUrl = track.albumArtUrl,
                        showArtwork = true,
                        trailingValue = formatDuration(track.durationMs),
                        showChevron = false,
                        isLikedAction = spotifyState.isUriSaved(track.uri),
                        onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                    ) {
                        spotifyActions.onPlayCatalogTracks(results.tracks, idx, false)
                        pushPage(IpodPage.NowPlaying)
                    }
                )
            }
            results.albums.forEach { album ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_album_${album.id}",
                        label = album.name,
                        subtitle = "Album • ${album.artists}",
                        artworkUrl = album.imageUrl,
                        showArtwork = true,
                        trailingValue = album.releaseYear
                    ) {
                        spotifyActions.onOpenAlbum(album)
                        pushPage(IpodPage.SpotifyAlbum)
                    }
                )
            }
            results.playlists.forEach { pl ->
                add(
                    IpodMenuEntry(
                        id = "sp_search_pl_${pl.id}",
                        label = pl.name,
                        subtitle = "Playlist • ${pl.ownerName.ifBlank { "Spotify" }}",
                        artworkUrl = pl.imageUrl,
                        showArtwork = true,
                        trailingValue = "${pl.totalTracks}"
                    ) {
                        spotifyActions.onOpenPlaylist(pl)
                        pushPage(IpodPage.SpotifyPlaylistTracks)
                    }
                )
            }
        }
        IpodPage.SpotifyArtist -> buildList {
            val artist = spotifyState.selectedArtist
            val topTracks = spotifyState.selectedArtistTopTracks
            val albums = spotifyState.selectedArtistAlbums
            if (artist != null) {
                val isFollowing = spotifyState.isUriSaved(artist.uri) ||
                    spotifyState.followedArtists.any { it.id == artist.id }
                add(
                    IpodMenuEntry(
                        id = "sp_artist_follow_${artist.id}",
                        label = if (isFollowing) "Following Artist" else "Follow Artist",
                        trailingValue = if (isFollowing) "✓" else "+",
                        showChevron = false,
                        onSelect = { spotifyActions.onToggleFollowArtist(artist) }
                    )
                )
                if (topTracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_shuffle_${artist.id}",
                            label = "Shuffle Top Songs",
                            showChevron = false
                        ) {
                            spotifyActions.onPlayCatalogTracks(topTracks, 0, true)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                topTracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_top_${idx}_${track.id}",
                            label = track.name,
                            subtitle = "Top Song • ${track.albumName}",
                            artworkUrl = track.albumArtUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(topTracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                albums.forEach { album ->
                    val saved = spotifyState.isUriSaved(album.uri) ||
                        spotifyState.savedAlbums.any { it.id == album.id }
                    add(
                        IpodMenuEntry(
                            id = "sp_artist_album_${album.id}",
                            label = album.name,
                            subtitle = buildString {
                                append(album.albumType?.replaceFirstChar { it.uppercase() } ?: "Album")
                                album.releaseYear?.let { append(" • $it") }
                                if (saved) append(" • Saved")
                            },
                            artworkUrl = album.imageUrl,
                            showArtwork = true
                        ) {
                            spotifyActions.onOpenAlbum(album)
                            pushPage(IpodPage.SpotifyAlbum)
                        }
                    )
                }
            }
        }
        IpodPage.SpotifyAlbum -> buildList {
            val album = spotifyState.selectedAlbum
            val tracks = spotifyState.selectedAlbumTracks
            if (album != null) {
                val isSaved = spotifyState.isUriSaved(album.uri) ||
                    spotifyState.savedAlbums.any { it.id == album.id }
                if (tracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry(
                            id = "sp_album_play_${album.id}",
                            label = "Play Album",
                            showChevron = false
                        ) {
                            spotifyActions.onPlayCatalogTracks(tracks, 0, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                add(
                    IpodMenuEntry(
                        id = "sp_album_save_${album.id}",
                        label = if (isSaved) "Saved in Library" else "Add Album to Library",
                        trailingValue = if (isSaved) "✓" else "+",
                        showChevron = false,
                        onSelect = { spotifyActions.onToggleSaveAlbum(album, tracks) }
                    )
                )
                tracks.forEachIndexed { idx, track ->
                    add(
                        IpodMenuEntry(
                            id = "sp_album_track_${idx}_${track.id}",
                            label = track.name,
                            subtitle = track.artists,
                            artworkUrl = track.albumArtUrl ?: album.imageUrl,
                            showArtwork = true,
                            trailingValue = formatDuration(track.durationMs),
                            showChevron = false,
                            isLikedAction = spotifyState.isUriSaved(track.uri),
                            onToggleLike = { spotifyActions.onToggleLikeTrack(track) }
                        ) {
                            spotifyActions.onPlayCatalogTracks(tracks, idx, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
            }
        }
        IpodPage.Artists -> libraryState.artists.map { artist ->
            IpodMenuEntry(
                id = "artist_${artist.name}",
                label = artist.name,
                trailingValue = "${artist.albumCount}"
            ) {
                pushPage(IpodPage.ArtistAlbums(artist.name))
            }
        }
        is IpodPage.ArtistAlbums -> {
            val artist = libraryState.artists.firstOrNull { it.name == page.artistName }
            buildList {
                if (artist != null && artist.tracks.isNotEmpty()) {
                    add(
                        IpodMenuEntry("all_artist_songs", "All Songs (${artist.trackCount})", showChevron = false) {
                            onPlayTracks(artist.tracks, 0, false)
                            pushPage(IpodPage.NowPlaying)
                        }
                    )
                }
                artist?.albums?.forEach { album ->
                    add(
                        IpodMenuEntry(
                            id = "album_${album.key}",
                            label = album.name,
                            subtitle = album.year?.toString(),
                            artworkUrl = album.artworkUrl,
                            showArtwork = true,
                            trailingValue = "${album.trackCount}"
                        ) {
                            pushPage(IpodPage.AlbumTracks(album.key, album.name))
                        }
                    )
                }
            }
        }
        IpodPage.Albums -> libraryState.albums.map { album ->
            IpodMenuEntry(
                id = "album_${album.key}",
                label = album.name,
                subtitle = album.artist,
                artworkUrl = album.artworkUrl,
                showArtwork = true,
                trailingValue = "${album.trackCount}"
            ) {
                pushPage(IpodPage.AlbumTracks(album.key, album.name))
            }
        }
        is IpodPage.AlbumTracks -> {
            val album = libraryState.albums.firstOrNull { it.key == page.albumKey }
            album?.tracks?.mapIndexed { idx, track ->
                IpodMenuEntry(
                    id = "track_${track.fileId}",
                    label = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl ?: album.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false
                ) {
                    onPlayTracks(album.tracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }.orEmpty()
        }
        IpodPage.Songs -> libraryState.tracks.mapIndexed { idx, track ->
            IpodMenuEntry(
                id = "song_${track.fileId}",
                label = track.title,
                subtitle = track.artist,
                artworkUrl = track.artworkUrl,
                showArtwork = true,
                trailingValue = formatDuration(track.durationMs),
                showChevron = false
            ) {
                onPlayTracks(libraryState.tracks, idx, false)
                pushPage(IpodPage.NowPlaying)
            }
        }
        IpodPage.Genres -> libraryState.genres.map { genre ->
            IpodMenuEntry(
                id = "genre_${genre.name}",
                label = genre.name,
                trailingValue = "${genre.trackCount}"
            ) {
                pushPage(IpodPage.GenreTracks(genre.name))
            }
        }
        IpodPage.Favorites -> {
            val favoriteTracks = libraryState.tracks.filter { it.isFavorite }
            favoriteTracks.mapIndexed { idx, track ->
                IpodMenuEntry(
                    id = "fav_${track.fileId}",
                    label = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false
                ) {
                    onPlayTracks(favoriteTracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }
        }
        is IpodPage.GenreTracks -> {
            val genre = libraryState.genres.firstOrNull { it.name == page.genreName }
            genre?.tracks?.mapIndexed { idx, track ->
                IpodMenuEntry(
                    id = "gtrack_${track.fileId}",
                    label = track.title,
                    subtitle = track.artist,
                    artworkUrl = track.artworkUrl,
                    showArtwork = true,
                    trailingValue = formatDuration(track.durationMs),
                    showChevron = false
                ) {
                    onPlayTracks(genre.tracks, idx, false)
                    pushPage(IpodPage.NowPlaying)
                }
            }.orEmpty()
        }
        IpodPage.Settings -> buildList {
            add(
                IpodMenuEntry(
                    id = "interface_setting",
                    label = "Interface",
                    trailingValue = libraryState.settings.interfaceMode.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.InterfacePicker) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "local_music_toggle",
                    label = "Local Music",
                    trailingValue = if (libraryState.settings.localMusicEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleLocalMusic(!libraryState.settings.localMusicEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "spotify_toggle",
                    label = "Spotify",
                    trailingValue = if (libraryState.settings.spotifyEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleSpotify(!libraryState.settings.spotifyEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "spotify_quality",
                    label = "Spotify Quality",
                    trailingValue = libraryState.settings.spotifyAudioQuality.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.SpotifyQualityPicker) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "spotify_setup",
                    label = "Spotify Setup",
                    trailingValue = if (spotifyConnected) "Connected" else "Connect",
                    showChevron = true,
                    onSelect = onOpenSpotifySetupGuide
                )
            )
            add(
                IpodMenuEntry(
                    id = "rescan",
                    label = "Rescan Local Music",
                    showChevron = false,
                    onSelect = onRescanLocalLibrary
                )
            )
            add(
                IpodMenuEntry(
                    id = "add_folder",
                    label = "Add Local Folder",
                    showChevron = false,
                    onSelect = onPickLocalFolder
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !libraryState.hasLocalAudioPermission) {
                add(
                    IpodMenuEntry(
                        id = "allow_audio",
                        label = "Allow Audio Access",
                        showChevron = false,
                        onSelect = onRequestLocalAudioPermission
                    )
                )
            }
            add(
                IpodMenuEntry(
                    id = "gapless_setting",
                    label = "Gapless Playback",
                    trailingValue = if (libraryState.settings.gaplessPlaybackEnabled) "On" else "Off",
                    showChevron = false,
                    onSelect = { onToggleGaplessPlayback(!libraryState.settings.gaplessPlaybackEnabled) }
                )
            )
            add(
                IpodMenuEntry(
                    id = "shuffle_setting",
                    label = "Shuffle",
                    trailingValue = if (playbackState.shuffleEnabled) "Songs" else "Off",
                    showChevron = false,
                    onSelect = onToggleShuffle
                )
            )
            add(
                IpodMenuEntry(
                    id = "repeat_setting",
                    label = "Repeat",
                    trailingValue = when (playbackState.repeatMode) {
                        RepeatMode.OFF -> "Off"
                        RepeatMode.ALL -> "All"
                        RepeatMode.ONE -> "One"
                    },
                    showChevron = false,
                    onSelect = onCycleRepeat
                )
            )
            add(
                IpodMenuEntry(
                    id = "dark_mode_setting",
                    label = "Dark Mode",
                    trailingValue = when (darkThemeOverride) {
                        false -> "Light"
                        true -> "Dark"
                        null -> "Device"
                    },
                    showChevron = false,
                    onSelect = onCycleDarkMode
                )
            )
            add(
                IpodMenuEntry(
                    id = "chassis_finish",
                    label = "Chassis Color",
                    swatchColor = chassisColor.toPalette().swatch,
                    trailingValue = chassisColor.displayName,
                    showChevron = true,
                    onSelect = { pushPage(IpodPage.ChassisColorPicker) }
                )
            )
        }
        IpodPage.InterfacePicker -> AppInterfaceMode.entries.map { mode ->
            IpodMenuEntry(
                id = "interface_${mode.name.lowercase()}",
                label = mode.displayName,
                trailingValue = if (mode == libraryState.settings.interfaceMode) "✓" else null,
                showChevron = false,
                onSelect = { onSelectInterfaceMode(mode) }
            )
        }
        IpodPage.ChassisColorPicker -> IpodChassisColor.entries.map { colorOption ->
            IpodMenuEntry(
                id = "chassis_${colorOption.name}",
                label = colorOption.displayName,
                swatchColor = colorOption.toPalette().swatch,
                trailingValue = if (colorOption == chassisColor) "✓" else null,
                showChevron = false,
                onSelect = { onSelectChassisColor(colorOption) }
            )
        }
        IpodPage.SpotifyQualityPicker -> SpotifyAudioQuality.entries.map { quality ->
            IpodMenuEntry(
                id = "spotify_quality_${quality.name.lowercase()}",
                label = quality.displayName,
                subtitle = quality.bitrateLabel,
                trailingValue = if (quality == libraryState.settings.spotifyAudioQuality) "✓" else null,
                showChevron = false,
                onSelect = { onSelectSpotifyAudioQuality(quality) }
            )
        }
        IpodPage.CoverFlow, IpodPage.NowPlaying -> emptyList()
    }

    val menuItems: List<IpodMenuEntry> = remember(
        currentPage,
        libraryState.tracks,
        libraryState.albums,
        libraryState.artists,
        libraryState.genres,
        libraryState.hasLocalAudioPermission,
        playbackState.currentTrack,
        playbackState.isPlaying,
        playbackState.shuffleEnabled,
        playbackState.repeatMode,
        chassisColor,
        darkThemeOverride,
        libraryState.settings.interfaceMode,
        libraryState.settings.localMusicEnabled,
        libraryState.settings.spotifyEnabled,
        libraryState.settings.gaplessPlaybackEnabled,
        libraryState.settings.spotifyAudioQuality,
        spotifyConnected,
        spotifyState,
        spotifySearchQuery
    ) {
        menuItemsForPage(currentPage)
    }

    val safeSelectedIdx = when (currentPage) {
        IpodPage.CoverFlow -> if (libraryState.albums.isEmpty()) 0 else currentSelection.coerceIn(0, libraryState.albums.lastIndex)
        else -> if (menuItems.isEmpty()) 0 else currentSelection.coerceIn(0, menuItems.lastIndex)
    }

    fun titleForPage(page: IpodPage): String = when (page) {
        IpodPage.Home -> "Kern Music"
        IpodPage.SpotifyHome -> "Spotify Home"
        IpodPage.SpotifyPlaylists -> "Playlists"
        IpodPage.SpotifyPlaylistTracks -> spotifyState.selectedPlaylist?.name ?: "Playlist"
        IpodPage.SpotifySearch -> "Search Spotify"
        IpodPage.SpotifyArtist -> spotifyState.selectedArtist?.name ?: "Artist"
        IpodPage.SpotifyAlbum -> spotifyState.selectedAlbum?.name ?: "Album"
        IpodPage.CoverFlow -> "Cover Flow"
        IpodPage.Artists -> "Artists"
        is IpodPage.ArtistAlbums -> page.artistName
        IpodPage.Albums -> "Albums"
        is IpodPage.AlbumTracks -> page.albumTitle
        IpodPage.Songs -> "Songs"
        IpodPage.Genres -> "Genres"
        IpodPage.Favorites -> "Favourites"
        is IpodPage.GenreTracks -> page.genreName
        IpodPage.NowPlaying -> "Now Playing"
        IpodPage.Settings -> "Settings"
        IpodPage.InterfacePicker -> "Interface"
        IpodPage.ChassisColorPicker -> "Chassis Color"
        IpodPage.SpotifyQualityPicker -> "Spotify Quality"
    }

    val pageTitle = titleForPage(currentPage)

    val chassisPalette = chassisColor.toPalette()
    val animatedBodyTop by animateColorAsState(
        targetValue = chassisPalette.bodyTop,
        animationSpec = tween(260),
        label = "chassis_body_top"
    )
    val animatedBodyMid by animateColorAsState(
        targetValue = chassisPalette.bodyMid,
        animationSpec = tween(260),
        label = "chassis_body_mid"
    )
    val animatedBodyBottom by animateColorAsState(
        targetValue = chassisPalette.bodyBottom,
        animationSpec = tween(260),
        label = "chassis_body_bottom"
    )
    val chassisGradient = listOf(animatedBodyTop, animatedBodyMid, animatedBodyBottom)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(chassisGradient))
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("ipod_mode_root")
    ) {
        val isWideLandscape = maxWidth > maxHeight && maxWidth >= 600.dp

        val handleWheelScroll: (Int) -> Unit = { delta ->
            when (currentPage) {
                IpodPage.NowPlaying -> {
                    val activeTrack = playbackState.currentTrack
                    if (nowPlayingFavoriteMode && activeTrack != null) {
                        if (delta > 0 && !activeTrack.isFavorite) {
                            onToggleFavorite(activeTrack)
                        } else if (delta < 0 && activeTrack.isFavorite) {
                            onToggleFavorite(activeTrack)
                        }
                    } else {
                        val dur = playbackState.durationMs
                        if (dur > 0L) {
                            val target = (playbackState.positionMs + delta * 5_000L).coerceIn(0L, dur)
                            onSeekTo(target)
                        }
                    }
                }
                IpodPage.CoverFlow -> {
                    val albums = libraryState.albums
                    if (albums.isNotEmpty()) {
                        if (coverFlowFlipped) {
                            val activeAlbum = albums[safeSelectedIdx.coerceIn(0, albums.lastIndex)]
                            if (activeAlbum.tracks.isNotEmpty()) {
                                coverFlowTrackIndex = (coverFlowTrackIndex + delta)
                                    .coerceIn(0, activeAlbum.tracks.lastIndex)
                            }
                        } else {
                            stepSelection(delta, albums.size)
                            coverFlowTrackIndex = 0
                        }
                    }
                }
                else -> {
                    stepSelection(delta, menuItems.size)
                }
            }
        }

        val handleSelect: () -> Unit = {
            when (currentPage) {
                IpodPage.NowPlaying -> {
                    val activeTrack = playbackState.currentTrack
                    if (activeTrack != null) {
                        if (!nowPlayingFavoriteMode) {
                            nowPlayingFavoriteMode = true
                        } else {
                            onToggleFavorite(activeTrack)
                            nowPlayingFavoriteMode = false
                        }
                    }
                }
                IpodPage.CoverFlow -> {
                    val albums = libraryState.albums
                    if (albums.isNotEmpty()) {
                        val activeAlbum = albums[safeSelectedIdx.coerceIn(0, albums.lastIndex)]
                        if (coverFlowFlipped) {
                            if (activeAlbum.tracks.isNotEmpty()) {
                                val trackIdx = coverFlowTrackIndex.coerceIn(0, activeAlbum.tracks.lastIndex)
                                onPlayTracks(activeAlbum.tracks, trackIdx, false)
                                pushPage(IpodPage.NowPlaying)
                            }
                        } else {
                            coverFlowFlipped = true
                            coverFlowTrackIndex = 0
                        }
                    }
                }
                else -> {
                    menuItems.getOrNull(safeSelectedIdx)?.onSelect?.invoke()
                }
            }
        }

        val handlePrev: () -> Unit = {
            when {
                currentPage == IpodPage.CoverFlow && !coverFlowFlipped -> {
                    stepSelection(-1, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                }
                currentPage == IpodPage.NowPlaying || playbackState.currentTrack != null -> onSkipPrevious()
                else -> stepSelection(-1, menuItems.size)
            }
        }

        val handleNext: () -> Unit = {
            when {
                currentPage == IpodPage.CoverFlow && !coverFlowFlipped -> {
                    stepSelection(1, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                }
                currentPage == IpodPage.NowPlaying || playbackState.currentTrack != null -> onSkipNext()
                else -> stepSelection(1, menuItems.size)
            }
        }

        val lcdContent: @Composable (Modifier) -> Unit = { lcdModifier ->
            IpodLcdBezel(
                pageTitle = pageTitle,
                currentPage = currentPage,
                navDirection = navDirection,
                isDarkMode = isDarkMode,
                spotifyState = spotifyState,
                spotifySearchQuery = spotifySearchQuery,
                onSpotifySearchQueryChange = { q ->
                    spotifySearchQuery = q
                    spotifyActions.onSearchCatalog(q)
                },
                menuItemsForPage = { page ->
                    if (page == currentPage) menuItems else menuItemsForPage(page)
                },
                selectedIndexForPage = { page, count ->
                    val raw = if (page == currentPage) currentSelection else (lastSelectionByPage[page] ?: 0)
                    if (count <= 0) 0 else raw.coerceIn(0, count - 1)
                },
                coverFlowFlipped = coverFlowFlipped,
                coverFlowTrackIndex = coverFlowTrackIndex,
                nowPlayingFavoriteMode = nowPlayingFavoriteMode,
                libraryState = libraryState,
                playbackState = playbackState,
                imageLoader = imageLoader,
                onTapItem = { page, idx ->
                    if (page == currentPage) {
                        setSelection(idx, menuItems.size)
                        menuItems.getOrNull(idx)?.onSelect?.invoke()
                    }
                },
                onCoverFlowStep = { delta ->
                    stepSelection(delta, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                },
                onCoverFlowSelectAlbum = { idx ->
                    setSelection(idx, libraryState.albums.size)
                    coverFlowTrackIndex = 0
                },
                onCoverFlowToggleFlip = {
                    coverFlowFlipped = !coverFlowFlipped
                    coverFlowTrackIndex = 0
                },
                onCoverFlowPlayTrack = { album, trackIdx ->
                    coverFlowTrackIndex = trackIdx
                    onPlayTracks(album.tracks, trackIdx, false)
                    pushPage(IpodPage.NowPlaying)
                },
                onToggleNowPlayingFavorite = {
                    playbackState.currentTrack?.let { track ->
                        onToggleFavorite(track)
                        nowPlayingFavoriteMode = false
                    }
                },
                modifier = lcdModifier
            )
        }

        if (isWideLandscape) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                lcdContent(
                    Modifier
                        .weight(1.15f)
                        .fillMaxHeight()
                )
                IpodClickWheel(
                    chassisColor = chassisColor,
                    isPlaying = playbackState.isPlaying,
                    onScrollStep = handleWheelScroll,
                    onMenuClick = { popPage() },
                    onSelectClick = handleSelect,
                    onPreviousClick = handlePrev,
                    onNextClick = handleNext,
                    onPlayPauseClick = onTogglePlayPause,
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight()
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 500.dp)
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                lcdContent(
                    Modifier
                        .fillMaxWidth()
                        .weight(0.58f)
                )

                Spacer(Modifier.height(12.dp))

                IpodClickWheel(
                    chassisColor = chassisColor,
                    isPlaying = playbackState.isPlaying,
                    onScrollStep = handleWheelScroll,
                    onMenuClick = { popPage() },
                    onSelectClick = handleSelect,
                    onPreviousClick = handlePrev,
                    onNextClick = handleNext,
                    onPlayPauseClick = onTogglePlayPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.42f)
                )
            }
        }
    }
}

@Composable
private fun IpodLcdBezel(
    pageTitle: String,
    currentPage: IpodPage,
    navDirection: Int,
    isDarkMode: Boolean,
    spotifyState: SpotifyUiState,
    spotifySearchQuery: String,
    onSpotifySearchQueryChange: (String) -> Unit,
    menuItemsForPage: (IpodPage) -> List<IpodMenuEntry>,
    selectedIndexForPage: (IpodPage, Int) -> Int,
    coverFlowFlipped: Boolean,
    coverFlowTrackIndex: Int,
    nowPlayingFavoriteMode: Boolean,
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    imageLoader: ImageLoader,
    onTapItem: (IpodPage, Int) -> Unit,
    onCoverFlowStep: (Int) -> Unit,
    onCoverFlowSelectAlbum: (Int) -> Unit,
    onCoverFlowToggleFlip: () -> Unit,
    onCoverFlowPlayTrack: (com.example.data.repository.AlbumSummary, Int) -> Unit,
    onToggleNowPlayingFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSyncing = libraryState.syncStatus is SyncStatus.Syncing
    val headerLabel = if (isSyncing) "Scanning…" else pageTitle
    val lcdBg = if (isDarkMode) Color(0xFF11151C) else Color(0xFFFDFEFF)
    val statusBarBrush = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF232934), Color(0xFF161B23)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF7FAFD), Color(0xFFD5DCE6)))
    }
    val statusTextColor = if (isDarkMode) Color(0xFFF2F5FA) else Color(0xFF141920)
    val statusAccentColor = if (isDarkMode) Color(0xFF5FA8FA) else Color(0xFF1B6AC9)
    val dividerColor = if (isDarkMode) Color(0xFF2B3340) else Color(0xFFB4BDCB)
    val splitDividerColor = if (isDarkMode) Color(0xFF262E3A) else Color(0xFFD5DCE6)

    // Recessed glossy black bezel around the classic LCD screen
    Box(
        modifier = modifier
            .shadow(elevation = 6.dp, shape = RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141619))
            .border(1.5.dp, Color(0xFF454B54), RoundedCornerShape(18.dp))
            .padding(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(lcdBg)
        ) {
            // Clean Classic LCD Status Bar (no battery indicator, no exit icon)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(statusBarBrush)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds()
                ) {
                    if (playbackState.currentTrack != null) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    AnimatedContent(
                        targetState = headerLabel,
                        transitionSpec = {
                            val dir = if (navDirection >= 0) 1 else -1
                            (slideInHorizontally(
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                initialOffsetX = { fullWidth -> (fullWidth * 0.35f * dir).toInt() }
                            ) + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(
                                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                    targetOffsetX = { fullWidth -> (-fullWidth * 0.35f * dir).toInt() }
                                ) + fadeOut(tween(150)))
                        },
                        label = "ipod_header_title"
                    ) { titleText ->
                        Text(
                            text = titleText,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (playbackState.shuffleEnabled) {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (playbackState.repeatMode != RepeatMode.OFF) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                                Icons.Outlined.RepeatOne
                            } else {
                                Icons.Outlined.Repeat
                            },
                            contentDescription = null,
                            tint = statusAccentColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Hairline divider under status bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )

            // Classic Apple iPod Horizontal Push / Pop Screen Transition
            AnimatedContent(
                targetState = currentPage,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds(),
                transitionSpec = {
                    val dir = if (navDirection >= 0) 1 else -1
                    val spec = tween<androidx.compose.ui.unit.IntOffset>(
                        durationMillis = 240,
                        easing = FastOutSlowInEasing
                    )
                    slideInHorizontally(
                        animationSpec = spec,
                        initialOffsetX = { fullWidth -> fullWidth * dir }
                    ) togetherWith slideOutHorizontally(
                        animationSpec = spec,
                        targetOffsetX = { fullWidth -> -fullWidth * dir }
                    )
                },
                label = "ipod_lcd_page_transition"
            ) { animatedPage ->
                when (animatedPage) {
                    IpodPage.CoverFlow -> {
                        val albumIndex = selectedIndexForPage(animatedPage, libraryState.albums.size)
                        IpodCoverFlowContent(
                            albums = libraryState.albums,
                            selectedAlbumIndex = albumIndex,
                            isFlippedToTracks = coverFlowFlipped,
                            selectedTrackIndex = coverFlowTrackIndex,
                            currentPlayingTrackId = playbackState.currentTrack?.fileId,
                            isDarkMode = isDarkMode,
                            imageLoader = imageLoader,
                            onStepAlbum = onCoverFlowStep,
                            onSelectAlbumIndex = onCoverFlowSelectAlbum,
                            onToggleFlip = onCoverFlowToggleFlip,
                            onPlayAlbumTrack = onCoverFlowPlayTrack
                        )
                    }
                    IpodPage.NowPlaying -> {
                        IpodNowPlayingLcdContent(
                            playbackState = playbackState,
                            isDarkMode = isDarkMode,
                            isFavoriteMode = nowPlayingFavoriteMode,
                            imageLoader = imageLoader,
                            onToggleFavorite = onToggleNowPlayingFavorite
                        )
                    }
                    IpodPage.Home -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        // Iconic Split-View Home Screen (menu left, cover preview / collage right)
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        ) {
                            IpodMenuList(
                                items = items,
                                selectedIndex = selectedIdx,
                                emptyMessage = "No items",
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                onTapItem = { idx -> onTapItem(animatedPage, idx) },
                                modifier = Modifier
                                    .weight(0.56f)
                                    .fillMaxHeight()
                            )
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(splitDividerColor)
                            )
                            IpodHomeRightPane(
                                libraryState = libraryState,
                                playbackState = playbackState,
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .weight(0.44f)
                                    .fillMaxHeight()
                            )
                        }
                    }
                    IpodPage.SpotifySearch -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        val searchBg = if (isDarkMode) Color(0xFF1A202B) else Color(0xFFEFF3F8)
                        val searchText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF141920)
                        val searchHint = if (isDarkMode) Color(0xFF8C97AA) else Color(0xFF6B7484)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(searchBg)
                                    .padding(start = 10.dp, end = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "Search Spotify",
                                    tint = searchHint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (spotifySearchQuery.isEmpty()) {
                                        Text(
                                            text = "Search Spotify catalog…",
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchHint,
                                            maxLines = 1
                                        )
                                    }
                                    BasicTextField(
                                        value = spotifySearchQuery,
                                        onValueChange = onSpotifySearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = InstrumentSansFamily,
                                            fontSize = 13.sp,
                                            color = searchText
                                        ),
                                        cursorBrush = SolidColor(statusAccentColor),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ipod_spotify_search_input")
                                    )
                                }
                                if (spotifyState.isSearchingCatalog) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = 10.dp)
                                            .size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = statusAccentColor
                                    )
                                } else if (spotifySearchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onSpotifySearchQueryChange("") },
                                        modifier = Modifier.testTag("ipod_spotify_search_clear")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Clear search",
                                            tint = searchHint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(dividerColor)
                            )
                            val emptySearchMsg = when {
                                spotifySearchQuery.isBlank() ->
                                    "Type an artist, song, album, or playlist to search Spotify."
                                spotifyState.isSearchingCatalog ->
                                    "Searching Spotify catalog…"
                                !spotifyState.searchResults.errorMessage.isNullOrBlank() ->
                                    spotifyState.searchResults.errorMessage!!
                                else -> "No Spotify results for \"$spotifySearchQuery\"."
                            }
                            IpodMenuList(
                                items = items,
                                selectedIndex = selectedIdx,
                                emptyMessage = emptySearchMsg,
                                isDarkMode = isDarkMode,
                                imageLoader = imageLoader,
                                onTapItem = { idx -> onTapItem(animatedPage, idx) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .background(lcdBg)
                            )
                        }
                    }
                    else -> {
                        val items = menuItemsForPage(animatedPage)
                        val selectedIdx = selectedIndexForPage(animatedPage, items.size)
                        val emptyMsg = when {
                            animatedPage == IpodPage.SpotifyPlaylists ->
                                "No saved Spotify playlists found."
                            animatedPage == IpodPage.SpotifyPlaylistTracks ||
                                animatedPage == IpodPage.SpotifyArtist ||
                                animatedPage == IpodPage.SpotifyAlbum ->
                                if (spotifyState.isLoadingDetail) "Loading from Spotify…" else "No items available."
                            animatedPage == IpodPage.SpotifyHome ->
                                if (spotifyState.homeFeed.isLoading) "Loading Spotify Home…" else "No Spotify recommendations loaded."
                            animatedPage == IpodPage.Favorites ->
                                "No favourite songs yet.\nClick the center button while playing to favourite."
                            libraryState.tracks.isEmpty() ->
                                "No local music indexed yet.\nOpen Settings to add a folder or scan."
                            else -> "No items in this view."
                        }
                        IpodMenuList(
                            items = items,
                            selectedIndex = selectedIdx,
                            emptyMessage = emptyMsg,
                            isDarkMode = isDarkMode,
                            imageLoader = imageLoader,
                            onTapItem = { idx -> onTapItem(animatedPage, idx) },
                            modifier = Modifier
                                .fillMaxSize()
                                .background(lcdBg)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IpodMenuList(
    items: List<IpodMenuEntry>,
    selectedIndex: Int,
    emptyMessage: String,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    onTapItem: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryText = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF171C24)
    val secondaryText = if (isDarkMode) Color(0xFF9BA6B8) else Color(0xFF5D6675)
    val trailingText = if (isDarkMode) Color(0xFF8F9BAE) else Color(0xFF667080)
    val chevronColor = if (isDarkMode) Color(0xFF7D899C) else Color(0xFF8C96A6)
    val artBorder = if (isDarkMode) Color(0xFF333C4B) else Color(0xFFCAD2DE)

    if (items.isEmpty()) {
        Box(
            modifier = modifier.padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = emptyMessage,
                fontFamily = InstrumentSansFamily,
                fontSize = 13.sp,
                color = secondaryText,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, items.size) {
        if (selectedIndex in items.indices) {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            val currentItem = visibleItems.firstOrNull { it.index == selectedIndex }
            val viewportEnd = layoutInfo.viewportEndOffset
            when {
                currentItem == null -> {
                    val visibleCount = visibleItems.size.coerceAtLeast(1)
                    val targetFirst = if (selectedIndex < listState.firstVisibleItemIndex) {
                        selectedIndex
                    } else {
                        (selectedIndex - visibleCount + 1).coerceAtLeast(0)
                    }
                    listState.scrollToItem(index = targetFirst, scrollOffset = 0)
                }
                currentItem.offset < 0 -> {
                    listState.scrollToItem(index = selectedIndex, scrollOffset = 0)
                }
                currentItem.offset + currentItem.size > viewportEnd -> {
                    val visibleCount = (visibleItems.size - 1).coerceAtLeast(1)
                    val targetFirst = (selectedIndex - visibleCount + 1).coerceAtLeast(0)
                    listState.scrollToItem(index = targetFirst, scrollOffset = 0)
                }
            }
        }
    }

    val highlightGradient = Brush.verticalGradient(
        listOf(Color(0xFF53A3F5), Color(0xFF1F6FD6))
    )

    LazyColumn(
        state = listState,
        modifier = modifier
    ) {
        itemsIndexed(items, key = { idx, entry -> "${entry.id}_$idx" }) { index, entry ->
            val isSelected = index == selectedIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .let { base ->
                        if (isSelected) base.background(highlightGradient) else base
                    }
                    .clickable { onTapItem(index) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("ipod_menu_item_${entry.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (entry.showArtwork) {
                    CadenceArtwork(
                        artworkUrl = entry.artworkUrl,
                        contentDescription = entry.label,
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .size(36.dp)
                            .border(
                                width = 0.5.dp,
                                color = if (isSelected) Color.White.copy(alpha = 0.5f) else artBorder,
                                shape = RoundedCornerShape(4.dp)
                            ),
                        shape = RoundedCornerShape(4.dp),
                        fallbackLabel = entry.label
                    )
                } else if (entry.swatchColor != null) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(entry.swatchColor)
                            .border(
                                width = 1.dp,
                                color = if (isSelected) Color.White else Color(0xFF8A95A5),
                                shape = CircleShape
                            )
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.label,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) Color.White else primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!entry.subtitle.isNullOrBlank()) {
                        Text(
                            text = entry.subtitle,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 11.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.85f) else secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (entry.onToggleLike != null && entry.isLikedAction != null) {
                        IconButton(
                            onClick = entry.onToggleLike,
                            modifier = Modifier.testTag("ipod_like_${entry.id}")
                        ) {
                            Icon(
                                imageVector = if (entry.isLikedAction) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = if (entry.isLikedAction) "Unlike song" else "Like song",
                                tint = when {
                                    isSelected -> Color.White
                                    entry.isLikedAction -> Color(0xFF1F6FD6)
                                    else -> chevronColor
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (!entry.trailingValue.isNullOrBlank()) {
                        Text(
                            text = entry.trailingValue,
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            color = if (isSelected) Color.White.copy(alpha = 0.9f) else trailingText
                        )
                    }
                    if (entry.showChevron) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = if (isSelected) Color.White else chevronColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IpodHomeRightPane(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    isDarkMode: Boolean,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier
) {
    val paneBrush = if (isDarkMode) {
        Brush.verticalGradient(listOf(Color(0xFF171C25), Color(0xFF10141B)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFFF0F4FA), Color(0xFFE0E7F0)))
    }
    val paneTitleColor = if (isDarkMode) Color(0xFFF0F4FA) else Color(0xFF1A2029)
    val paneSubColor = if (isDarkMode) Color(0xFF9AA5B8) else Color(0xFF5A6473)

    val activeTrack = playbackState.currentTrack
    if (activeTrack != null) {
        BoxWithConstraints(
            modifier = modifier
                .background(paneBrush)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val artSize = minOf(maxWidth * 0.86f, (maxHeight - 52.dp).coerceAtLeast(64.dp), 184.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CadenceArtwork(
                    artworkUrl = activeTrack.artworkUrl,
                    contentDescription = activeTrack.title,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(artSize)
                        .shadow(4.dp, RoundedCornerShape(6.dp)),
                    shape = RoundedCornerShape(6.dp),
                    fallbackLabel = activeTrack.title
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = activeTrack.title,
                    fontFamily = InstrumentSansFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = paneTitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = activeTrack.artist,
                    fontFamily = InstrumentSansFamily,
                    fontSize = 11.sp,
                    color = paneSubColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    // Idle state: random album art collage from the device
    val artPool = remember(libraryState.albums) {
        val withArt = libraryState.albums.filter { !it.artworkUrl.isNullOrBlank() }
        withArt.ifEmpty { libraryState.albums }
    }

    if (artPool.isEmpty()) {
        Column(
            modifier = modifier
                .background(paneBrush)
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Kern Music",
                fontFamily = InstrumentSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = paneTitleColor,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${libraryState.tracks.size} local tracks",
                fontFamily = InstrumentSansFamily,
                fontSize = 11.sp,
                color = paneSubColor,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    var shuffleTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(artPool.size) {
        if (artPool.size > 1) {
            while (true) {
                delay(5_500L)
                shuffleTick++
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .background(if (isDarkMode) Color(0xFF0E1117) else Color(0xFFD5DCE6))
            .testTag("ipod_home_collage_pane")
    ) {
        val rows = if (maxHeight > maxWidth * 1.75f) 4 else 3
        val cols = 2
        val totalTiles = rows * cols
        val collageTiles = remember(artPool, shuffleTick, totalTiles) {
            val shuffled = artPool.shuffled()
            List(totalTiles) { idx -> shuffled[idx % shuffled.size] }
        }

        Crossfade(
            targetState = collageTiles,
            animationSpec = tween(durationMillis = 700),
            label = "ipod_collage_crossfade",
            modifier = Modifier.fillMaxSize()
        ) { tiles ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(1.5.dp),
                verticalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                for (row in 0 until rows) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                    ) {
                        for (col in 0 until cols) {
                            val album = tiles[row * cols + col]
                            CadenceArtwork(
                                artworkUrl = album.artworkUrl,
                                contentDescription = album.name,
                                imageLoader = imageLoader,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                shape = RoundedCornerShape(0.dp),
                                fallbackLabel = album.name
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IpodNowPlayingLcdContent(
    playbackState: PlaybackUiState,
    isDarkMode: Boolean,
    isFavoriteMode: Boolean,
    imageLoader: ImageLoader,
    onToggleFavorite: () -> Unit
) {
    val bgColor = if (isDarkMode) Color(0xFF11151C) else Color(0xFFFCFDFF)
    val primaryText = if (isDarkMode) Color(0xFFF2F5FA) else Color(0xFF12161D)
    val secondaryText = if (isDarkMode) Color(0xFFB3BDCE) else Color(0xFF424B58)
    val mutedText = if (isDarkMode) Color(0xFF8B97AA) else Color(0xFF6B7585)
    val accentColor = if (isDarkMode) Color(0xFF5FA8FA) else Color(0xFF1B6AC9)
    val trackBg = if (isDarkMode) Color(0xFF232B38) else Color(0xFFE1E6EE)
    val trackBorder = if (isDarkMode) Color(0xFF394457) else Color(0xFFB7C0CE)

    val track = playbackState.currentTrack
    if (track == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Nothing Playing",
                fontFamily = InstrumentSansFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = primaryText
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Select a song or album to start playback.",
                fontFamily = InstrumentSansFamily,
                fontSize = 12.sp,
                color = mutedText,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val remainingMs = (playbackState.durationMs - playbackState.positionMs).coerceAtLeast(0L)
    val trackIndexLabel = if (playbackState.queue.isNotEmpty() && playbackState.currentIndex >= 0) {
        "${playbackState.currentIndex + 1} of ${playbackState.queue.size}"
    } else {
        "1 of 1"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Track counter + favourite indicator + audio format
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = trackIndexLabel,
                    fontFamily = SplineSansMonoFamily,
                    fontSize = 11.sp,
                    color = mutedText
                )
                if (track.isFavorite) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = "Favourited",
                        tint = Color(0xFFE03E52),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = track.audioSpecLabel,
                fontFamily = SplineSansMonoFamily,
                fontSize = 10.sp,
                color = accentColor
            )
        }

        // Adaptive Now Playing stage: vertical showcase on taller portrait LCD, side-by-side on wide/compact LCD
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val useStackedTallLayout = maxHeight >= 200.dp && maxWidth < maxHeight * 1.45f
            if (useStackedTallLayout) {
                val artSize = minOf(
                    maxWidth * 0.72f,
                    (maxHeight - 78.dp).coerceAtLeast(96.dp),
                    216.dp
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CadenceArtwork(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.album} cover",
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .size(artSize)
                            .shadow(6.dp, RoundedCornerShape(8.dp)),
                        shape = RoundedCornerShape(8.dp),
                        fallbackLabel = track.album
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = track.title,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = track.artist,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = track.album,
                        fontFamily = InstrumentSansFamily,
                        fontSize = 12.sp,
                        color = mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val artSize = minOf(maxHeight * 0.90f, maxWidth * 0.44f).coerceAtLeast(72.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CadenceArtwork(
                        artworkUrl = track.artworkUrl,
                        contentDescription = "${track.album} cover",
                        imageLoader = imageLoader,
                        modifier = Modifier
                            .size(artSize)
                            .shadow(4.dp, RoundedCornerShape(6.dp)),
                        shape = RoundedCornerShape(6.dp),
                        fallbackLabel = track.album
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = track.title,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.album,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 12.sp,
                            color = mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Bottom Bar: Classic Glossy Blue Scrubber OR iPod Rating-style Favourite/Unfavourite Option
        Crossfade(
            targetState = isFavoriteMode,
            animationSpec = tween(180),
            label = "ipod_now_playing_bottom_mode"
        ) { showFavoriteOption ->
            if (showFavoriteOption) {
                val actionLabel = if (track.isFavorite) "Unfavourite" else "Favourite"
                val pillShape = RoundedCornerShape(8.dp)
                val pillBrush = if (track.isFavorite) {
                    Brush.verticalGradient(listOf(Color(0xFFE8566D), Color(0xFFBF2844)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF53A3F5), Color(0xFF1F6FD6)))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(pillShape)
                        .background(pillBrush)
                        .border(1.dp, Color.White.copy(alpha = 0.45f), pillShape)
                        .clickable(onClick = onToggleFavorite)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("ipod_now_playing_favorite_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = actionLabel,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = actionLabel,
                            fontFamily = InstrumentSansFamily,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = "Click center to confirm • MENU to close",
                            fontFamily = InstrumentSansFamily,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(trackBg)
                            .border(1.dp, trackBorder, RoundedCornerShape(3.dp))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(playbackState.progressFraction)
                                .fillMaxHeight()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color(0xFF68B6FF), Color(0xFF1E71DA))
                                    )
                                )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDuration(playbackState.positionMs),
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                        Text(
                            text = if (playbackState.durationMs > 0L) "-${formatDuration(remainingMs)}" else "--:--",
                            fontFamily = SplineSansMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryText
                        )
                    }
                }
            }
        }
    }
}
