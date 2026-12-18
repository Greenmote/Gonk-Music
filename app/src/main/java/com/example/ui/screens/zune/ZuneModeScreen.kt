package com.example.ui.screens.zune

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import com.example.R
import com.example.data.local.AppInterfaceMode
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.local.ZuneAccentColor
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import androidx.compose.runtime.LaunchedEffect
import com.example.playback.PlaybackUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.CadenceArtwork
import com.example.ui.theme.OpenSansFamily
import kotlinx.coroutines.launch

private sealed interface ZuneRoute {
    data object Home : ZuneRoute
    data class MusicHub(val initialPivot: Int = 0) : ZuneRoute
    data class ArtistDetail(val artistName: String) : ZuneRoute
    data class AlbumDetail(val albumKey: String) : ZuneRoute
    data class GenreDetail(val genreName: String) : ZuneRoute
    data object SpotifyHome : ZuneRoute
    data object SpotifyPlaylists : ZuneRoute
    data object SpotifyArtist : ZuneRoute
    data object SpotifyAlbum : ZuneRoute
    data object SpotifyPlaylist : ZuneRoute
    data object NowPlaying : ZuneRoute
    data object Search : ZuneRoute
    data object Settings : ZuneRoute
}

/**
 * Complete Zune HD touch interface adapted for modern phones and tablets.
 * Pure OLED black canvas, oversized lowercase Light typography, horizontal Home Panorama
 * ("home" / "quickplay" / "favorites"), swipeable Music Collection pivots, atmospheric
 * Now Playing view, and unified 3-way Interface switcher inside Settings.
 */
@Composable
fun ZuneModeScreen(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    zuneAccentColor: ZuneAccentColor,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectZuneAccent: (ZuneAccentColor) -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onSelectScanMode: (ScanMode) -> Unit,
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
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isSpotifyActive = libraryState.settings.spotifyEnabled && spotifyConnected
    val accentColor = Color(zuneAccentColor.hex)
    val routeStack = remember { mutableStateListOf<ZuneRoute>(ZuneRoute.Home) }
    var navDir by remember { mutableIntStateOf(1) }

    val currentRoute = routeStack.lastOrNull() ?: ZuneRoute.Home

    fun push(route: ZuneRoute) {
        navDir = 1
        routeStack.add(route)
    }

    fun pop() {
        if (routeStack.size > 1) {
            navDir = -1
            routeStack.removeAt(routeStack.lastIndex)
        }
    }

    BackHandler(enabled = routeStack.size > 1) {
        pop()
    }

    LaunchedEffect(isSpotifyActive) {
        if (!isSpotifyActive) {
            routeStack.removeAll {
                it == ZuneRoute.SpotifyHome ||
                    it == ZuneRoute.SpotifyPlaylists ||
                    it == ZuneRoute.SpotifyArtist ||
                    it == ZuneRoute.SpotifyAlbum ||
                    it == ZuneRoute.SpotifyPlaylist
            }
            if (routeStack.isEmpty()) routeStack.add(ZuneRoute.Home)
        }
    }

    val zuneSpotifyActions = remember(spotifyActions) {
        spotifyActions.copy(
            onOpenArtist = { artist ->
                spotifyActions.onOpenArtist(artist)
                push(ZuneRoute.SpotifyArtist)
            },
            onOpenAlbum = { album ->
                spotifyActions.onOpenAlbum(album)
                push(ZuneRoute.SpotifyAlbum)
            },
            onOpenPlaylist = { playlist ->
                spotifyActions.onOpenPlaylist(playlist)
                push(ZuneRoute.SpotifyPlaylist)
            },
            onPlayCatalogTracks = { tracks, idx, shuffle ->
                spotifyActions.onPlayCatalogTracks(tracks, idx, shuffle)
                if (currentRoute != ZuneRoute.NowPlaying) {
                    push(ZuneRoute.NowPlaying)
                }
            }
        )
    }

    val playAndOpenNowPlaying: (List<TrackEntity>, Int, Boolean) -> Unit = { tracks, idx, shuffle ->
        if (tracks.isNotEmpty()) {
            onPlayTracks(tracks, idx, shuffle)
            if (currentRoute != ZuneRoute.NowPlaying) {
                push(ZuneRoute.NowPlaying)
            }
        }
    }

    val showMiniBar = playbackState.currentTrack != null &&
        currentRoute != ZuneRoute.NowPlaying &&
        currentRoute != ZuneRoute.Settings

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
            .testTag("zune_mode_root")
    ) {
        AnimatedContent(
            targetState = currentRoute,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            transitionSpec = {
                val dir = if (navDir >= 0) 1 else -1
                val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(240, easing = FastOutSlowInEasing)
                (slideInHorizontally(slideSpec) { (it * 0.25f * dir).toInt() } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(slideSpec) { (-it * 0.18f * dir).toInt() } + fadeOut(tween(160)))
            },
            label = "zune_route_transition"
        ) { route ->
            when (route) {
                ZuneRoute.Home -> {
                    ZuneHomePanorama(
                        libraryState = libraryState,
                        playbackState = playbackState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyPlaylistCount = spotifyState.playlists.size,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onOpenSpotifyHome = {
                            spotifyActions.onRefreshHome()
                            push(ZuneRoute.SpotifyHome)
                        },
                        onOpenSpotifyPlaylists = { push(ZuneRoute.SpotifyPlaylists) },
                        onOpenMusicPivot = { pivot -> push(ZuneRoute.MusicHub(pivot)) },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onOpenNowPlaying = { push(ZuneRoute.NowPlaying) },
                        onOpenSearch = { push(ZuneRoute.Search) },
                        onOpenSettings = { push(ZuneRoute.Settings) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                is ZuneRoute.MusicHub -> {
                    ZuneMusicHubView(
                        initialPivot = route.initialPivot,
                        libraryState = libraryState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onOpenGenre = { genreName -> push(ZuneRoute.GenreDetail(genreName)) },
                        onOpenSearch = { push(ZuneRoute.Search) },
                        onOpenSettings = { push(ZuneRoute.Settings) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                is ZuneRoute.ArtistDetail -> {
                    val targetKey = CadenceRepository.normalizeArtistKey(route.artistName)
                    val artist = libraryState.artists.firstOrNull {
                        CadenceRepository.normalizeArtistKey(it.name) == targetKey
                    }
                    ZuneArtistDetailView(
                        artist = artist,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                is ZuneRoute.AlbumDetail -> {
                    val album = libraryState.albums.firstOrNull { it.key == route.albumKey }
                    ZuneAlbumDetailView(
                        album = album,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                is ZuneRoute.GenreDetail -> {
                    val genre = libraryState.genres.firstOrNull { it.name == route.genreName }
                    ZuneGenreDetailView(
                        genre = genre,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        onBack = { pop() },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                ZuneRoute.NowPlaying -> {
                    ZuneNowPlayingScreen(
                        playbackState = playbackState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onSeekTo = onSeekTo,
                        onTogglePlayPause = onTogglePlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        onToggleFavorite = onToggleFavorite,
                        onJumpToQueueIndex = onJumpToQueueIndex,
                        onRemoveFromQueue = onRemoveFromQueue
                    )
                }
                ZuneRoute.SpotifyHome -> {
                    ZuneSpotifyHomeView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyPlaylists -> {
                    ZuneSpotifyPlaylistsView(
                        playlists = spotifyState.playlists,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onOpenPlaylist = zuneSpotifyActions.onOpenPlaylist,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyArtist -> {
                    ZuneSpotifyArtistDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyAlbum -> {
                    ZuneSpotifyAlbumDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyPlaylist -> {
                    ZuneSpotifyPlaylistDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.Search -> {
                    ZuneSearchView(
                        libraryState = libraryState,
                        spotifyState = spotifyState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyActions = zuneSpotifyActions,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onOpenGenre = { genreName -> push(ZuneRoute.GenreDetail(genreName)) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite
                    )
                }
                ZuneRoute.Settings -> {
                    ZuneSettingsView(
                        libraryState = libraryState,
                        playbackState = playbackState,
                        accentColor = accentColor,
                        selectedAccent = zuneAccentColor,
                        onBack = { pop() },
                        onSelectInterfaceMode = onSelectInterfaceMode,
                        onSelectAccentColor = onSelectZuneAccent,
                        spotifyConnected = spotifyConnected,
                        onToggleLocalMusic = onToggleLocalMusic,
                        onToggleSpotify = onToggleSpotify,
                        onToggleGaplessPlayback = onToggleGaplessPlayback,
                        onSelectSpotifyAudioQuality = onSelectSpotifyAudioQuality,
                        onOpenSpotifySetupGuide = onOpenSpotifySetupGuide,
                        onSelectScanMode = onSelectScanMode,
                        onRescanLocalLibrary = onRescanLocalLibrary,
                        onPickLocalFolder = onPickLocalFolder,
                        onRequestLocalAudioPermission = onRequestLocalAudioPermission,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat
                    )
                }
            }
        }

        if (showMiniBar) {
            ZuneMiniNowPlayingBar(
                playbackState = playbackState,
                accentColor = accentColor,
                imageLoader = imageLoader,
                onOpenNowPlaying = { push(ZuneRoute.NowPlaying) },
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext
            )
        }
    }
}

private val ZUNE_HOME_PANES = listOf("home", "quickplay", "favorites")

/**
 * Iconic Zune HD Home Panorama:
 * Swipe horizontally between the stark lowercase vertical hub ("home"),
 * the Metro square album art tile wall ("quickplay"), and hearted songs ("favorites")
 * over a subtle parallax album artwork backdrop.
 */
@Composable
private fun ZuneHomePanorama(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    isSpotifyActive: Boolean,
    spotifyPlaylistCount: Int,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenSpotifyHome: () -> Unit,
    onOpenSpotifyPlaylists: () -> Unit,
    onOpenMusicPivot: (Int) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ZUNE_HOME_PANES.size })
    val scope = rememberCoroutineScope()

    val ambientArtUrl = playbackState.currentTrack?.artworkUrl
        ?: libraryState.albums.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
    ) {
        // Signature Zune HD subtle parallax ambient backdrop
        if (!ambientArtUrl.isNullOrBlank()) {
            val parallaxShift = (pagerState.currentPage + pagerState.currentPageOffsetFraction) * -60f
            CadenceArtwork(
                artworkUrl = ambientArtUrl,
                contentDescription = "",
                imageLoader = imageLoader,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = parallaxShift
                        scaleX = 1.24f
                        scaleY = 1.24f
                    }
                    .alpha(0.16f),
                shape = RectangleShape,
                fallbackLabel = "Kern Music"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color(0xF5000000),
                            0.55f to Color(0xCC000000),
                            1f to Color(0xAA000000)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top subtle Zune HD panorama indicator strip + Search icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ZUNE_HOME_PANES.forEachIndexed { idx, label ->
                        val active = pagerState.currentPage == idx
                        Text(
                            text = label.uppercase(),
                            fontFamily = OpenSansFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp,
                            color = if (active) accentColor else ZuneColors.TextMuted,
                            modifier = Modifier
                                .clickable { scope.launch { pagerState.animateScrollToPage(idx) } }
                                .padding(vertical = 8.dp)
                                .testTag("zune_home_tab_$label")
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (libraryState.syncStatus is SyncStatus.Syncing) {
                        ZuneSectionEyebrow(text = "SCANNING", color = accentColor)
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("zune_header_search_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = stringResource(R.string.cd_search_library),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(end = 26.dp),
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> ZuneHomeMainMenuPane(
                        libraryState = libraryState,
                        playbackState = playbackState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyPlaylistCount = spotifyPlaylistCount,
                        accentColor = accentColor,
                        onOpenSpotifyHome = onOpenSpotifyHome,
                        onOpenSpotifyPlaylists = onOpenSpotifyPlaylists,
                        onOpenMusicPivot = onOpenMusicPivot,
                        onOpenNowPlaying = onOpenNowPlaying,
                        onOpenSearch = onOpenSearch,
                        onOpenSettings = onOpenSettings,
                        onShuffleAll = { onPlayTracks(libraryState.tracks, 0, true) }
                    )
                    1 -> ZuneQuickplayPane(
                        libraryState = libraryState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onOpenAlbum = onOpenAlbum,
                        onShuffleAll = { onPlayTracks(libraryState.tracks, 0, true) }
                    )
                    2 -> ZuneFavoritesPane(
                        libraryState = libraryState,
                        currentPlayingTrackId = playbackState.currentTrack?.fileId,
                        accentColor = accentColor,
                        onPlayTracks = onPlayTracks,
                        onToggleFavorite = onToggleFavorite
                    )
                }
            }
        }
    }
}

@Composable
private fun ZuneHomeMainMenuPane(
    libraryState: CadenceLibraryState,
    playbackState: PlaybackUiState,
    isSpotifyActive: Boolean,
    spotifyPlaylistCount: Int,
    accentColor: Color,
    onOpenSpotifyHome: () -> Unit,
    onOpenSpotifyPlaylists: () -> Unit,
    onOpenMusicPivot: (Int) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onShuffleAll: () -> Unit
) {
    val scrollState = rememberScrollState()
    val currentTrack = playbackState.currentTrack

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 22.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (isSpotifyActive) {
            ZuneHomeHubItem(
                title = "spotify home",
                subtitle = "for you • personalized picks",
                accentColor = accentColor,
                isHighlighted = false,
                onClick = onOpenSpotifyHome,
                testTag = "zune_home_spotify_home"
            )
        }

        ZuneHomeHubItem(
            title = "music",
            subtitle = if (libraryState.tracks.isNotEmpty()) {
                "${libraryState.tracks.size} songs • ${libraryState.albums.size} albums"
            } else {
                "open collection"
            },
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(0) },
            testTag = "zune_home_music"
        )

        if (currentTrack != null) {
            ZuneHomeHubItem(
                title = "now playing",
                subtitle = "${currentTrack.title} — ${currentTrack.artist.lowercase()}",
                accentColor = accentColor,
                isHighlighted = true,
                onClick = onOpenNowPlaying,
                testTag = "zune_home_now_playing"
            )
        }

        ZuneHomeHubItem(
            title = "artists",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(0) },
            testTag = "zune_home_artists"
        )

        ZuneHomeHubItem(
            title = "albums",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(1) },
            testTag = "zune_home_albums"
        )

        ZuneHomeHubItem(
            title = "songs",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(2) },
            testTag = "zune_home_songs"
        )

        if (isSpotifyActive) {
            ZuneHomeHubItem(
                title = "playlists",
                subtitle = "$spotifyPlaylistCount spotify playlists",
                accentColor = accentColor,
                isHighlighted = false,
                onClick = onOpenSpotifyPlaylists,
                testTag = "zune_home_playlists"
            )
        }

        ZuneHomeHubItem(
            title = "genres",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(3) },
            testTag = "zune_home_genres"
        )

        ZuneHomeHubItem(
            title = "search",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = onOpenSearch,
            testTag = "zune_home_search"
        )

        ZuneHomeHubItem(
            title = "shuffle all",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = onShuffleAll,
            testTag = "zune_home_shuffle"
        )

        ZuneHomeHubItem(
            title = "settings",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = onOpenSettings,
            testTag = "zune_home_settings"
        )
    }
}

@Composable
private fun ZuneHomeHubItem(
    title: String,
    subtitle: String?,
    accentColor: Color,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            fontFamily = OpenSansFamily,
            fontSize = 38.sp,
            fontWeight = FontWeight.Light,
            lineHeight = 42.sp,
            letterSpacing = (-1.1).sp,
            color = if (isHighlighted) accentColor else ZuneColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                color = if (isHighlighted) Color.White.copy(alpha = 0.85f) else ZuneColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
    }
}

@Composable
private fun ZuneQuickplayPane(
    libraryState: CadenceLibraryState,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenAlbum: (String) -> Unit,
    onShuffleAll: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 22.dp, end = 8.dp)
    ) {
        val cols = if (maxWidth >= 520.dp) 3 else 2
        val featuredAlbums = remember(libraryState.albums) {
            libraryState.albums.take(12)
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 28.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "quickplay_title") {
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    Text(
                        text = "quickplay",
                        fontFamily = OpenSansFamily,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.3).sp,
                        color = ZuneColors.TextPrimary
                    )
                    Spacer(Modifier.height(10.dp))
                    // Signature Zune Pink -> Orange Shuffle Hero Tile
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .background(zuneSignatureBrush(accentColor))
                            .clickable(onClick = onShuffleAll)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("zune_quickplay_shuffle_tile")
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
                                    text = "${libraryState.tracks.size} songs in collection",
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
                    Spacer(Modifier.height(14.dp))
                    ZuneSectionEyebrow(text = "COLLECTION TILES")
                }
            }

            if (featuredAlbums.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "quickplay_empty") {
                    Text(
                        text = "scan your local library to populate album tiles here.",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        color = ZuneColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            } else {
                items(featuredAlbums, key = { it.key }) { album ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clickable { onOpenAlbum(album.key) }
                            .testTag("zune_quickplay_album_${album.key}")
                    ) {
                        CadenceArtwork(
                            artworkUrl = album.artworkUrl,
                            contentDescription = album.name,
                            imageLoader = imageLoader,
                            modifier = Modifier.fillMaxSize(),
                            shape = RectangleShape,
                            fallbackLabel = album.name
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.45f to Color.Transparent,
                                        1f to Color(0xCC000000)
                                    )
                                )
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
                                text = album.artist.lowercase(),
                                fontFamily = OpenSansFamily,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.8f),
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

@Composable
private fun ZuneFavoritesPane(
    libraryState: CadenceLibraryState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit
) {
    val favorites = remember(libraryState.tracks) {
        libraryState.tracks.filter { it.isFavorite }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 22.dp, end = 10.dp, top = 2.dp, bottom = 28.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "favorites_title") {
            Text(
                text = "favorites",
                fontFamily = OpenSansFamily,
                fontSize = 44.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1.3).sp,
                color = ZuneColors.TextPrimary,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        if (favorites.isEmpty()) {
            item(key = "favorites_empty") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(
                        text = "no hearted songs yet",
                        fontFamily = OpenSansFamily,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Light,
                        color = ZuneColors.TextPrimary
                    )
                    Text(
                        text = "tap the heart icon on any song in your collection or now playing screen to pin it here.",
                        fontFamily = OpenSansFamily,
                        fontSize = 14.sp,
                        color = ZuneColors.TextSecondary
                    )
                }
            }
        } else {
            itemsIndexed(favorites, key = { _, t -> t.fileId }) { idx, track ->
                ZuneTrackRow(
                    track = track,
                    isPlaying = track.fileId == currentPlayingTrackId,
                    accentColor = accentColor,
                    onClick = { onPlayTracks(favorites, idx, false) },
                    onToggleFavorite = { onToggleFavorite(track) }
                )
            }
        }
    }
}
