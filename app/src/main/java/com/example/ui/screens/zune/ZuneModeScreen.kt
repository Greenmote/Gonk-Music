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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.ImageLoader
import com.example.R
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.local.ZuneAccentColor
import com.example.data.repository.AlbumSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.lyrics.LyricsUiState
import com.example.playback.PlaybackUiState
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicUiState
import com.example.ui.components.CadenceArtwork
import com.example.ui.components.ZunePlexDownloadProgressStrip
import com.example.ui.theme.OpenSansFamily
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

private sealed interface ZuneRoute {
    data object Home : ZuneRoute
    data class MusicHub(val initialPivot: Int = 0) : ZuneRoute
    data class ArtistDetail(val artistName: String) : ZuneRoute
    data class AlbumDetail(val albumKey: String) : ZuneRoute
    data class GenreDetail(val genreName: String) : ZuneRoute
    data object SpotifyPlaylists : ZuneRoute
    data object YtMusicPodcasts : ZuneRoute
    data object SpotifyArtist : ZuneRoute
    data object SpotifyAlbum : ZuneRoute
    data object SpotifyPlaylist : ZuneRoute
    data object YtMusicArtist : ZuneRoute
    data object YtMusicAlbum : ZuneRoute
    data object YtMusicPlaylist : ZuneRoute
    data object NowPlaying : ZuneRoute
    data object Search : ZuneRoute
    data object Settings : ZuneRoute
}

private enum class ZuneHomePane(val label: String) {
    HOME("home"),
    COLLECTION("collection"),
    SPOTIFY("spotify"),
    FAVORITES("favorites")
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
    currentTrack: TrackEntity?,
    playbackStateFlow: StateFlow<PlaybackUiState>,
    zuneAccentColor: ZuneAccentColor,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectZuneAccent: (ZuneAccentColor) -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    ytMusicActions: YtMusicDiscoveryActions = YtMusicDiscoveryActions(),
    plexState: PlexUiState = PlexUiState(),
    subsonicState: SubsonicUiState = SubsonicUiState(),
    lyricsState: LyricsUiState = LyricsUiState(),
    onRetryLyrics: () -> Unit = {},
    onToggleLocalMusic: (Boolean) -> Unit = {},
    onToggleSpotify: (Boolean) -> Unit = {},
    onToggleYtMusic: (Boolean) -> Unit = {},
    onOpenYtMusicSetup: () -> Unit = {},
    onDisconnectYtMusic: () -> Unit = {},
    onTogglePlex: (Boolean) -> Unit = {},
    onToggleSubsonic: (Boolean) -> Unit = {},
    onToggleGaplessPlayback: (Boolean) -> Unit = {},
    onSelectSpotifyAudioQuality: (SpotifyAudioQuality) -> Unit = {},
    onSelectPlexAudioQuality: (PlexAudioQuality) -> Unit = {},
    onSelectSubsonicAudioQuality: (SubsonicAudioQuality) -> Unit = {},
    onSelectPlexStreamCacheLimit: (PlexStreamCacheLimit) -> Unit = {},
    onSelectPlexPreloadCount: (Int) -> Unit = {},
    onClearPlexStreamCache: () -> Unit = {},
    onTogglePlexSaveOfflineLocally: (Boolean) -> Unit = {},
    onPickPlexOfflineFolder: () -> Unit = {},
    onResetPlexOfflineFolder: () -> Unit = {},
    onRemoveOfflinePlexTrack: (String) -> Unit = {},
    onRemoveOfflinePlexAlbum: (String, List<String>) -> Unit = { _, _ -> },
    onClearAllPlexOfflineDownloads: () -> Unit = {},
    onOpenBatchDownloadAlbums: () -> Unit = {},
    onOpenSpotifySetupGuide: () -> Unit = {},
    onOpenPlexLogin: () -> Unit = {},
    onRescanPlexLibrary: () -> Unit = {},
    onOpenSubsonicLogin: () -> Unit = {},
    onRescanSubsonicLibrary: () -> Unit = {},
    onDisconnectSubsonic: () -> Unit = {},
    onSelectAlbumSortOrder: (AlbumSortOrder) -> Unit = {},
    onSelectDefaultLibraryTab: (DefaultLibraryTab) -> Unit = {},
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
    onLongPressTrack: (TrackEntity) -> Unit = {},
    onLongPressAlbum: (AlbumSummary) -> Unit = {},
    onJumpToQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onReshuffleHome: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isSpotifyActive = !libraryState.isOffline && libraryState.settings.spotifyEnabled && spotifyConnected
    val isYtMusicActive = libraryState.settings.ytMusicEnabled && !libraryState.settings.spotifyEnabled
    val accentColor = Color(zuneAccentColor.hex)
    val routeStack = remember { mutableStateListOf<ZuneRoute>(ZuneRoute.Home) }
    var navDir by remember { mutableIntStateOf(1) }

    // Hoisted scroll states so navigating Back ALWAYS restores exact scroll position
    var savedHomePane by rememberSaveable {
        mutableStateOf(
            if (libraryState.settings.defaultLibraryTab == DefaultLibraryTab.FAVORITES) {
                ZuneHomePane.FAVORITES
            } else {
                ZuneHomePane.HOME
            }
        )
    }
    var hasAppliedInitialDefaultTab by rememberSaveable { mutableStateOf(false) }
    var savedMusicPivot by rememberSaveable { mutableIntStateOf(0) }
    val homeDiscoveryListState = remember { LazyListState() }
    val homeSpotifyListState = remember { LazyListState() }
    val homeMainScrollState = remember { ScrollState(0) }
    val homeFavoritesListState = remember { LazyListState() }
    val musicArtistsListState = remember { LazyListState() }
    val musicAlbumsGridState = remember { LazyGridState() }
    val musicSongsListState = remember { LazyListState() }
    val musicGenresListState = remember { LazyListState() }
    val musicFavoritesListState = remember { LazyListState() }
    val artistDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }
    val albumDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }
    val genreDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }

    val currentRoute = routeStack.lastOrNull() ?: ZuneRoute.Home

    fun push(route: ZuneRoute) {
        navDir = 1
        if (route is ZuneRoute.MusicHub) {
            savedMusicPivot = route.initialPivot
        }
        routeStack.add(route)
    }

    fun pop() {
        if (routeStack.size > 1) {
            navDir = -1
            val popped = routeStack.removeAt(routeStack.lastIndex)
            when (popped) {
                is ZuneRoute.ArtistDetail -> if (routeStack.none { it == popped }) artistDetailScrollMap.remove(popped.artistName)
                is ZuneRoute.AlbumDetail -> if (routeStack.none { it == popped }) albumDetailScrollMap.remove(popped.albumKey)
                is ZuneRoute.GenreDetail -> if (routeStack.none { it == popped }) genreDetailScrollMap.remove(popped.genreName)
                else -> Unit
            }
        }
    }

    BackHandler(enabled = routeStack.size > 1) {
        pop()
    }

    LaunchedEffect(libraryState.settings.defaultLibraryTab) {
        if (!hasAppliedInitialDefaultTab) {
            hasAppliedInitialDefaultTab = true
            when (libraryState.settings.defaultLibraryTab) {
                DefaultLibraryTab.HOME -> {
                    savedHomePane = ZuneHomePane.HOME
                }
                DefaultLibraryTab.FAVORITES -> {
                    savedHomePane = ZuneHomePane.FAVORITES
                }
                DefaultLibraryTab.ARTISTS -> {
                    savedMusicPivot = 0
                    if (routeStack.size == 1 && routeStack.firstOrNull() == ZuneRoute.Home) {
                        routeStack.add(ZuneRoute.MusicHub(0))
                    }
                }
                DefaultLibraryTab.ALBUMS -> {
                    savedMusicPivot = 1
                    if (routeStack.size == 1 && routeStack.firstOrNull() == ZuneRoute.Home) {
                        routeStack.add(ZuneRoute.MusicHub(1))
                    }
                }
                DefaultLibraryTab.SONGS -> {
                    savedMusicPivot = 2
                    if (routeStack.size == 1 && routeStack.firstOrNull() == ZuneRoute.Home) {
                        routeStack.add(ZuneRoute.MusicHub(2))
                    }
                }
                DefaultLibraryTab.GENRES -> {
                    savedMusicPivot = 3
                    if (routeStack.size == 1 && routeStack.firstOrNull() == ZuneRoute.Home) {
                        routeStack.add(ZuneRoute.MusicHub(3))
                    }
                }
                DefaultLibraryTab.PLAYLISTS -> {
                    if (isSpotifyActive && routeStack.size == 1 && routeStack.firstOrNull() == ZuneRoute.Home) {
                        routeStack.add(ZuneRoute.SpotifyPlaylists)
                    } else {
                        savedHomePane = ZuneHomePane.HOME
                    }
                }
            }
        }
    }

    LaunchedEffect(isSpotifyActive) {
        if (isSpotifyActive) {
            if (!spotifyState.homeFeed.hasLoaded && !spotifyState.homeFeed.isLoading) {
                spotifyActions.onEnsureHomeLoaded()
            }
        } else {
            if (savedHomePane == ZuneHomePane.SPOTIFY) {
                savedHomePane = ZuneHomePane.HOME
            }
            routeStack.removeAll {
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

    val zuneYtMusicActions = remember(ytMusicActions) {
        ytMusicActions.copy(
            onOpenArtist = { browseId ->
                ytMusicActions.onOpenArtist(browseId)
                push(ZuneRoute.YtMusicArtist)
            },
            onOpenAlbum = { browseId ->
                ytMusicActions.onOpenAlbum(browseId)
                push(ZuneRoute.YtMusicAlbum)
            },
            onOpenPlaylist = { playlistId ->
                ytMusicActions.onOpenPlaylist(playlistId)
                push(ZuneRoute.YtMusicPlaylist)
            },
            onPlayTrack = { track, playlistId ->
                ytMusicActions.onPlayTrack(track, playlistId)
                if (currentRoute != ZuneRoute.NowPlaying) {
                    push(ZuneRoute.NowPlaying)
                }
            },
            onPlayTracks = { tracks, idx, shuffle ->
                ytMusicActions.onPlayTracks(tracks, idx, shuffle)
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

    val showMiniBar = currentTrack != null &&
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
                        currentTrack = currentTrack,
                        spotifyState = spotifyState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyActions = zuneSpotifyActions,
                        ytMusicState = ytMusicState,
                        isYtMusicActive = isYtMusicActive,
                        ytMusicActions = zuneYtMusicActions,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        selectedPane = savedHomePane,
                        onPaneChanged = { pane ->
                            savedHomePane = pane
                            if (pane == ZuneHomePane.SPOTIFY && isSpotifyActive &&
                                !spotifyState.homeFeed.hasLoaded && !spotifyState.homeFeed.isLoading
                            ) {
                                spotifyActions.onEnsureHomeLoaded()
                            }
                            if (pane == ZuneHomePane.HOME && isYtMusicActive &&
                                !ytMusicState.homeFeed.hasLoaded && !ytMusicState.homeFeed.isLoading
                            ) {
                                ytMusicActions.onRefreshHome()
                            }
                        },
                        homeDiscoveryListState = homeDiscoveryListState,
                        spotifyListState = homeSpotifyListState,
                        mainScrollState = homeMainScrollState,
                        favoritesListState = homeFavoritesListState,
                        onOpenSpotifyPlaylists = { push(ZuneRoute.SpotifyPlaylists) },
                        onOpenYtMusicPodcasts = { push(ZuneRoute.YtMusicPodcasts) },
                        onOpenMusicPivot = { pivot -> push(ZuneRoute.MusicHub(pivot)) },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onOpenGenre = { genreName -> push(ZuneRoute.GenreDetail(genreName)) },
                        onOpenNowPlaying = { push(ZuneRoute.NowPlaying) },
                        onOpenSearch = { push(ZuneRoute.Search) },
                        onOpenSettings = { push(ZuneRoute.Settings) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack,
                        onLongPressAlbum = onLongPressAlbum,
                        onReshuffleHome = onReshuffleHome
                    )
                }
                is ZuneRoute.MusicHub -> {
                    ZuneMusicHubView(
                        initialPivot = savedMusicPivot,
                        libraryState = libraryState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        artistsListState = musicArtistsListState,
                        albumsGridState = musicAlbumsGridState,
                        songsListState = musicSongsListState,
                        genresListState = musicGenresListState,
                        favoritesListState = musicFavoritesListState,
                        onPivotChanged = { savedMusicPivot = it },
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onOpenGenre = { genreName -> push(ZuneRoute.GenreDetail(genreName)) },
                        onOpenSearch = { push(ZuneRoute.Search) },
                        onOpenSettings = { push(ZuneRoute.Settings) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack,
                        onLongPressAlbum = onLongPressAlbum
                    )
                }
                is ZuneRoute.ArtistDetail -> {
                    val targetKey = CadenceRepository.normalizeArtistKey(route.artistName)
                    val artist = libraryState.artists.firstOrNull {
                        CadenceRepository.normalizeArtistKey(it.name) == targetKey
                    }
                    val detailListState = remember(route.artistName) {
                        artistDetailScrollMap.getOrPut(route.artistName) { LazyListState() }
                    }
                    ZuneArtistDetailView(
                        artist = artist,
                        listState = detailListState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenAlbum = { albumKey -> push(ZuneRoute.AlbumDetail(albumKey)) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack,
                        onLongPressAlbum = onLongPressAlbum
                    )
                }
                is ZuneRoute.AlbumDetail -> {
                    val album = libraryState.albums.firstOrNull { it.key == route.albumKey }
                    val detailListState = remember(route.albumKey) {
                        albumDetailScrollMap.getOrPut(route.albumKey) { LazyListState() }
                    }
                    ZuneAlbumDetailView(
                        album = album,
                        listState = detailListState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        onBack = { pop() },
                        onOpenArtist = { artistName -> push(ZuneRoute.ArtistDetail(artistName)) },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack,
                        onLongPressAlbum = onLongPressAlbum
                    )
                }
                is ZuneRoute.GenreDetail -> {
                    val genre = libraryState.genres.firstOrNull { it.name == route.genreName }
                    val detailListState = remember(route.genreName) {
                        genreDetailScrollMap.getOrPut(route.genreName) { LazyListState() }
                    }
                    ZuneGenreDetailView(
                        genre = genre,
                        listState = detailListState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        onBack = { pop() },
                        onPlayTracks = playAndOpenNowPlaying,
                        onToggleFavorite = onToggleFavorite,
                        onLongPressTrack = onLongPressTrack
                    )
                }
                ZuneRoute.NowPlaying -> {
                    val livePlaybackState by playbackStateFlow.collectAsStateWithLifecycle()
                    ZuneNowPlayingScreen(
                        playbackState = livePlaybackState,
                        lyricsState = lyricsState,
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
                        onRetryLyrics = onRetryLyrics,
                        onJumpToQueueIndex = onJumpToQueueIndex,
                        onRemoveFromQueue = onRemoveFromQueue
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
                ZuneRoute.YtMusicPodcasts -> {
                    ZuneYtMusicPodcastsView(
                        state = ytMusicState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneYtMusicActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyArtist -> {
                    ZuneSpotifyArtistDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyAlbum -> {
                    ZuneSpotifyAlbumDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.SpotifyPlaylist -> {
                    ZuneSpotifyPlaylistDetailView(
                        spotifyState = spotifyState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneSpotifyActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.YtMusicArtist -> {
                    ZuneYtMusicArtistDetailOverlay(
                        state = ytMusicState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneYtMusicActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.YtMusicAlbum -> {
                    ZuneYtMusicAlbumDetailOverlay(
                        state = ytMusicState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneYtMusicActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.YtMusicPlaylist -> {
                    ZuneYtMusicPlaylistDetailOverlay(
                        state = ytMusicState,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = zuneYtMusicActions,
                        onBack = { pop() }
                    )
                }
                ZuneRoute.Search -> {
                    ZuneSearchView(
                        libraryState = libraryState,
                        spotifyState = spotifyState,
                        isSpotifyActive = isSpotifyActive,
                        spotifyActions = zuneSpotifyActions,
                        ytMusicState = ytMusicState,
                        isYtMusicActive = isYtMusicActive,
                        ytMusicActions = zuneYtMusicActions,
                        currentPlayingTrackId = currentTrack?.fileId,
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
                    val livePlaybackState by playbackStateFlow.collectAsStateWithLifecycle()
                    ZuneSettingsView(
                        libraryState = libraryState,
                        playbackState = livePlaybackState,
                        plexState = plexState,
                        subsonicState = subsonicState,
                        ytMusicState = ytMusicState,
                        accentColor = accentColor,
                        selectedAccent = zuneAccentColor,
                        onBack = { pop() },
                        onSelectInterfaceMode = onSelectInterfaceMode,
                        onSelectAccentColor = onSelectZuneAccent,
                        spotifyConnected = spotifyConnected,
                        onToggleLocalMusic = onToggleLocalMusic,
                        onToggleSpotify = onToggleSpotify,
                        onToggleYtMusic = onToggleYtMusic,
                        onOpenYtMusicSetup = onOpenYtMusicSetup,
                        onDisconnectYtMusic = onDisconnectYtMusic,
                        onTogglePlex = onTogglePlex,
                        onToggleSubsonic = onToggleSubsonic,
                        onToggleGaplessPlayback = onToggleGaplessPlayback,
                        onSelectSpotifyAudioQuality = onSelectSpotifyAudioQuality,
                        onSelectPlexAudioQuality = onSelectPlexAudioQuality,
                        onSelectSubsonicAudioQuality = onSelectSubsonicAudioQuality,
                        onSelectPlexStreamCacheLimit = onSelectPlexStreamCacheLimit,
                        onSelectPlexPreloadCount = onSelectPlexPreloadCount,
                        onClearPlexStreamCache = onClearPlexStreamCache,
                        onTogglePlexSaveOfflineLocally = onTogglePlexSaveOfflineLocally,
                        onPickPlexOfflineFolder = onPickPlexOfflineFolder,
                        onResetPlexOfflineFolder = onResetPlexOfflineFolder,
                        onRemoveOfflinePlexTrack = onRemoveOfflinePlexTrack,
                        onRemoveOfflinePlexAlbum = onRemoveOfflinePlexAlbum,
                        onClearAllPlexOfflineDownloads = onClearAllPlexOfflineDownloads,
                        onOpenBatchDownloadAlbums = onOpenBatchDownloadAlbums,
                        onOpenSpotifySetupGuide = onOpenSpotifySetupGuide,
                        onOpenPlexLogin = onOpenPlexLogin,
                        onRescanPlexLibrary = onRescanPlexLibrary,
                        onOpenSubsonicLogin = onOpenSubsonicLogin,
                        onRescanSubsonicLibrary = onRescanSubsonicLibrary,
                        onDisconnectSubsonic = onDisconnectSubsonic,
                        onSelectAlbumSortOrder = onSelectAlbumSortOrder,
                        onSelectDefaultLibraryTab = onSelectDefaultLibraryTab,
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

        ZunePlexDownloadProgressStrip(
            plexState = plexState,
            accentColor = accentColor,
            modifier = if (showMiniBar) Modifier else Modifier.navigationBarsPadding()
        )

        if (showMiniBar) {
            ZuneMiniNowPlayingBarHost(
                playbackStateFlow = playbackStateFlow,
                accentColor = accentColor,
                imageLoader = imageLoader,
                onOpenNowPlaying = { push(ZuneRoute.NowPlaying) },
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext
            )
        }
    }
}

@Composable
private fun ZuneMiniNowPlayingBarHost(
    playbackStateFlow: StateFlow<PlaybackUiState>,
    accentColor: Color,
    imageLoader: ImageLoader,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    ZuneMiniNowPlayingBar(
        playbackState = playbackState,
        accentColor = accentColor,
        imageLoader = imageLoader,
        onOpenNowPlaying = onOpenNowPlaying,
        onTogglePlayPause = onTogglePlayPause,
        onSkipNext = onSkipNext
    )
}

private val ZuneAmbientBackdropScrim = Brush.horizontalGradient(
    0f to Color(0xF5000000),
    0.55f to Color(0xCC000000),
    1f to Color(0xAA000000)
)

@Composable
private fun ZuneHomeTopTabStrip(
    visiblePanes: List<ZuneHomePane>,
    currentPageProvider: () -> Int,
    topTabScrollState: ScrollState,
    accentColor: Color,
    isSyncing: Boolean,
    onSelectPane: (Int, ZuneHomePane) -> Unit,
    onOpenSearch: () -> Unit
) {
    val activePage = currentPageProvider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(topTabScrollState),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            visiblePanes.forEachIndexed { idx, pane ->
                val active = activePage == idx
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { onSelectPane(idx, pane) }
                        .testTag("zune_home_tab_${pane.label}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pane.label.uppercase(),
                        fontFamily = OpenSansFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.8.sp,
                        color = if (active) accentColor else ZuneColors.TextMuted
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isSyncing) {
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
}

/**
 * Iconic Zune HD Home Panorama:
 * Swipe horizontally between Home discovery, the stark lowercase vertical hub ("collection"),
 * Spotify (when active), and hearted songs ("favorites") over a subtle parallax album artwork backdrop.
 */
@Composable
private fun ZuneHomePanorama(
    libraryState: CadenceLibraryState,
    currentTrack: TrackEntity?,
    spotifyState: SpotifyUiState,
    isSpotifyActive: Boolean,
    spotifyActions: SpotifyDiscoveryActions,
    ytMusicState: YtMusicUiState,
    isYtMusicActive: Boolean,
    ytMusicActions: YtMusicDiscoveryActions,
    accentColor: Color,
    imageLoader: ImageLoader,
    selectedPane: ZuneHomePane,
    onPaneChanged: (ZuneHomePane) -> Unit,
    homeDiscoveryListState: LazyListState,
    spotifyListState: LazyListState,
    mainScrollState: ScrollState,
    favoritesListState: LazyListState,
    onOpenSpotifyPlaylists: () -> Unit,
    onOpenYtMusicPodcasts: () -> Unit,
    onOpenMusicPivot: (Int) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenGenre: (String) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onLongPressTrack: (TrackEntity) -> Unit,
    onLongPressAlbum: (AlbumSummary) -> Unit,
    onReshuffleHome: () -> Unit = {}
) {
    val visiblePanes = remember(isSpotifyActive) {
        if (isSpotifyActive) {
            listOf(ZuneHomePane.HOME, ZuneHomePane.COLLECTION, ZuneHomePane.SPOTIFY, ZuneHomePane.FAVORITES)
        } else {
            listOf(ZuneHomePane.HOME, ZuneHomePane.COLLECTION, ZuneHomePane.FAVORITES)
        }
    }
    val selectedIndex = visiblePanes.indexOf(selectedPane).coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { visiblePanes.size }
    )
    val topTabScrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val latestPane by rememberUpdatedState(selectedPane)
    val latestOnPaneChanged by rememberUpdatedState(onPaneChanged)

    LaunchedEffect(selectedIndex, visiblePanes.size) {
        if (pagerState.currentPage != selectedIndex && selectedIndex in 0 until visiblePanes.size) {
            pagerState.animateScrollToPage(selectedIndex)
        }
        if (selectedIndex == 0) {
            topTabScrollState.animateScrollTo(0)
        } else if (selectedIndex == visiblePanes.lastIndex && topTabScrollState.maxValue > 0) {
            topTabScrollState.animateScrollTo(topTabScrollState.maxValue)
        }
    }

    LaunchedEffect(pagerState, visiblePanes) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                val pane = visiblePanes.getOrNull(settled) ?: return@collect
                if (pane != latestPane) {
                    latestOnPaneChanged(pane)
                }
            }
    }

    val ambientArtUrl = remember(currentTrack?.artworkUrl, libraryState.albums) {
        currentTrack?.artworkUrl
            ?: libraryState.albums.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZuneColors.Background)
    ) {
        // Signature Zune HD subtle parallax ambient backdrop (all scroll/offset reads deferred to draw phase)
        if (!ambientArtUrl.isNullOrBlank()) {
            CadenceArtwork(
                artworkUrl = ambientArtUrl,
                contentDescription = "",
                imageLoader = imageLoader,
                decodeSizePx = 256,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (pagerState.currentPage + pagerState.currentPageOffsetFraction) * -60f
                        scaleX = 1.24f
                        scaleY = 1.24f
                        alpha = 0.16f
                    },
                shape = RectangleShape,
                fallbackLabel = "Gonk Music"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ZuneAmbientBackdropScrim)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Top subtle Zune HD panorama indicator strip + Search icon (isolated so currentPage doesn't recompose pager)
            ZuneHomeTopTabStrip(
                visiblePanes = visiblePanes,
                currentPageProvider = { pagerState.currentPage },
                topTabScrollState = topTabScrollState,
                accentColor = accentColor,
                isSyncing = libraryState.syncStatus is SyncStatus.Syncing,
                onSelectPane = { idx, pane ->
                    onPaneChanged(pane)
                    scope.launch { pagerState.animateScrollToPage(idx) }
                },
                onOpenSearch = onOpenSearch
            )

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 0,
                contentPadding = PaddingValues(end = 26.dp),
                modifier = Modifier.weight(1f)
            ) { page ->
                when (visiblePanes.getOrElse(page) { ZuneHomePane.HOME }) {
                    ZuneHomePane.HOME -> if (isYtMusicActive) {
                        LaunchedEffect(Unit) {
                            if (!ytMusicState.homeFeed.hasLoaded && !ytMusicState.homeFeed.isLoading) {
                                ytMusicActions.onRefreshHome()
                            }
                        }
                        ZuneYtMusicHomePane(
                            state = ytMusicState,
                            accentColor = accentColor,
                            imageLoader = imageLoader,
                            actions = ytMusicActions
                        )
                    } else {
                        ZuneHomeDiscoveryPane(
                            libraryState = libraryState,
                            listState = homeDiscoveryListState,
                            currentPlayingTrackId = currentTrack?.fileId,
                            accentColor = accentColor,
                            imageLoader = imageLoader,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist,
                            onOpenGenre = onOpenGenre,
                            onOpenSettings = onOpenSettings,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTrack = onLongPressTrack,
                            onLongPressAlbum = onLongPressAlbum,
                            onReshuffleHome = onReshuffleHome
                        )
                    }
                    ZuneHomePane.COLLECTION -> ZuneHomeMainMenuPane(
                        libraryState = libraryState,
                        currentTrack = currentTrack,
                        isSpotifyActive = isSpotifyActive,
                isYtMusicActive = isYtMusicActive,
                        spotifyPlaylistCount = spotifyState.playlists.size,
                        accentColor = accentColor,
                        scrollState = mainScrollState,
                        onOpenSpotifyPlaylists = onOpenSpotifyPlaylists,
                onOpenYtMusicPodcasts = onOpenYtMusicPodcasts,
                        onOpenMusicPivot = onOpenMusicPivot,
                        onOpenNowPlaying = onOpenNowPlaying,
                        onOpenSearch = onOpenSearch,
                        onOpenSettings = onOpenSettings,
                        onShuffleAll = { onPlayTracks(libraryState.tracks, 0, true) }
                    )
                    ZuneHomePane.SPOTIFY -> ZuneSpotifyHomePane(
                        spotifyState = spotifyState,
                        listState = spotifyListState,
                        currentPlayingTrackId = currentTrack?.fileId,
                        accentColor = accentColor,
                        imageLoader = imageLoader,
                        actions = spotifyActions
                    )
                    ZuneHomePane.FAVORITES -> ZuneFavoritesPane(
                        libraryState = libraryState,
                        listState = favoritesListState,
                        currentPlayingTrackId = currentTrack?.fileId,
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
    currentTrack: TrackEntity?,
    isSpotifyActive: Boolean,
    isYtMusicActive: Boolean,
    spotifyPlaylistCount: Int,
    accentColor: Color,
    scrollState: ScrollState,
    onOpenSpotifyPlaylists: () -> Unit,
    onOpenYtMusicPodcasts: () -> Unit,
    onOpenMusicPivot: (Int) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onShuffleAll: () -> Unit
) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(start = 22.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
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

        if (isYtMusicActive) {
            ZuneHomeHubItem(
                title = "podcasts",
                subtitle = null,
                accentColor = accentColor,
                isHighlighted = false,
                onClick = onOpenYtMusicPodcasts,
                testTag = "zune_home_podcasts"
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
            title = "favourites",
            subtitle = null,
            accentColor = accentColor,
            isHighlighted = false,
            onClick = { onOpenMusicPivot(4) },
            testTag = "zune_home_favourites"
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
private fun ZuneFavoritesPane(
    libraryState: CadenceLibraryState,
    listState: LazyListState,
    currentPlayingTrackId: String?,
    accentColor: Color,
    onPlayTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit
) {
    val favorites = remember(libraryState.tracks) {
        libraryState.tracks.filter { it.isFavorite }
    }

    LazyColumn(
        state = listState,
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
