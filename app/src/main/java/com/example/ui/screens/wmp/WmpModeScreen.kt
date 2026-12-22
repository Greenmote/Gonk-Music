package com.example.ui.screens.wmp

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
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
import com.example.data.local.WmpAeroColor
import com.example.data.local.WmpVisualizerPreset
import com.example.data.repository.AlbumSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import com.example.lyrics.LyricsUiState
import com.example.playback.PlaybackUiState
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicUiState
import com.example.ui.CadenceLibraryState
import com.example.ui.components.WmpPlexDownloadProgressStrip
import com.example.ui.theme.OpenSansFamily
import com.example.ytmusic.YtMusicDiscoveryActions
import com.example.ytmusic.YtMusicUiState
import kotlinx.coroutines.flow.StateFlow

private sealed interface WmpPage {
    data object Library : WmpPage
    data class ArtistDetail(val artistName: String) : WmpPage
    data class AlbumDetail(val albumKey: String) : WmpPage
    data class GenreDetail(val genreName: String) : WmpPage
    data object SpotifyArtist : WmpPage
    data object SpotifyAlbum : WmpPage
    data object SpotifyPlaylist : WmpPage
    data object YtMusicArtist : WmpPage
    data object YtMusicAlbum : WmpPage
    data object YtMusicPlaylist : WmpPage
    data object NowPlaying : WmpPage
    data object Settings : WmpPage
}

/**
 * Windows 7 Windows Media Player 12 UI mode:
 * - Compact single-row Aero Glass Header: Back orb + recessed Search Box (replaces breadcrumbs) + Settings orb
 * - Library Command Bar synced with horizontally swipeable library tabs
 * - Hoisted scroll states across every tab and detail page so Back always restores scroll position
 * - Compact bottom Aero Glass Transport Dock (hides artwork/title when in Now Playing)
 */
@Composable
fun WmpModeScreen(
    libraryState: CadenceLibraryState,
    currentTrack: TrackEntity?,
    playbackStateFlow: StateFlow<PlaybackUiState>,
    wmpAeroColor: WmpAeroColor,
    wmpVisualizer: WmpVisualizerPreset,
    imageLoader: ImageLoader,
    onSelectInterfaceMode: (AppInterfaceMode) -> Unit,
    onSelectAeroColor: (WmpAeroColor) -> Unit,
    onSelectVisualizer: (WmpVisualizerPreset) -> Unit,
    spotifyConnected: Boolean = false,
    spotifyState: SpotifyUiState = SpotifyUiState(),
    spotifyActions: SpotifyDiscoveryActions = SpotifyDiscoveryActions(),
    ytMusicState: YtMusicUiState = YtMusicUiState(),
    ytMusicActions: YtMusicDiscoveryActions = YtMusicDiscoveryActions(),
    plexState: PlexUiState = PlexUiState(),
    plexConnected: Boolean = false,
    plexServerName: String = "",
    plexSyncing: Boolean = false,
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
    val palette = rememberAnimatedAeroPalette(wmpAeroColor)
    val backdropState = rememberAeroBackdropState()
    val density = LocalDensity.current

    var topChromeHeightDp by remember { mutableStateOf(108.dp) }
    var bottomChromeHeightDp by remember { mutableStateOf(78.dp) }

    val history = remember { mutableStateListOf<WmpPage>(WmpPage.Library) }
    var historyIndex by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by rememberSaveable {
        mutableStateOf(
            libraryState.settings.defaultLibraryTab.toWmpCategory(
                playlistsAvailable = isSpotifyActive
            )
        )
    }
    var hasSyncedInitialDefaultTab by rememberSaveable { mutableStateOf(false) }
    var lastAppliedDefaultTab by rememberSaveable { mutableStateOf(libraryState.settings.defaultLibraryTab) }
    val commandBarScrollState = rememberScrollState()

    // Hoisted scroll states so navigating back ALWAYS restores the exact scroll position
    val homeListState = rememberLazyListState()
    val albumsGridState = rememberLazyGridState()
    val artistsListState = rememberLazyListState()
    val songsListState = rememberLazyListState()
    val favoritesListState = rememberLazyListState()
    val genresListState = rememberLazyListState()
    val artistDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }
    val albumDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }
    val genreDetailScrollMap = remember { mutableMapOf<String, LazyListState>() }

    val visibleCategories = remember(isSpotifyActive, isYtMusicActive) {
        WmpLibraryCategory.entries.filter { cat ->
            when (cat) {
                WmpLibraryCategory.HOME -> true
                WmpLibraryCategory.PLAYLISTS -> isSpotifyActive || isYtMusicActive
            WmpLibraryCategory.PODCASTS -> isYtMusicActive
                else -> true
            }
        }
    }

    val currentPage = history.getOrElse(historyIndex) { WmpPage.Library }
    val canGoBack = historyIndex > 0

    fun navigateTo(page: WmpPage) {
        if (page == currentPage) return
        while (history.lastIndex > historyIndex) {
            history.removeAt(history.lastIndex)
        }
        history.add(page)
        historyIndex = history.lastIndex
    }

    fun goBack() {
        if (historyIndex > 0) {
            historyIndex--
        }
    }

    BackHandler(enabled = canGoBack) {
        goBack()
    }

    LaunchedEffect(libraryState.settings.defaultLibraryTab) {
        val pref = libraryState.settings.defaultLibraryTab
        if (!hasSyncedInitialDefaultTab || pref != lastAppliedDefaultTab) {
            hasSyncedInitialDefaultTab = true
            lastAppliedDefaultTab = pref
            selectedCategory = pref.toWmpCategory(playlistsAvailable = isSpotifyActive)
        }
    }

    LaunchedEffect(isSpotifyActive) {
        if (isSpotifyActive && !spotifyState.homeFeed.hasLoaded && !spotifyState.homeFeed.isLoading) {
            spotifyActions.onEnsureHomeLoaded()
        }
        if (!isSpotifyActive && selectedCategory == WmpLibraryCategory.PLAYLISTS) {
            selectedCategory = WmpLibraryCategory.HOME
        }
        if (!isSpotifyActive) {
            val cur = history.getOrNull(historyIndex)
            val isSpotifyOnlyPage = cur == WmpPage.SpotifyArtist ||
                cur == WmpPage.SpotifyAlbum ||
                cur == WmpPage.SpotifyPlaylist
            if (isSpotifyOnlyPage) {
                history.clear()
                history.add(WmpPage.Library)
                historyIndex = 0
            }
        }
    }

    LaunchedEffect(selectedCategory, visibleCategories) {
        val idx = visibleCategories.indexOf(selectedCategory)
        if (idx == 0) {
            commandBarScrollState.animateScrollTo(0)
        } else if (idx == visibleCategories.lastIndex && commandBarScrollState.maxValue > 0) {
            commandBarScrollState.animateScrollTo(commandBarScrollState.maxValue)
        }
    }

    val wmpSpotifyActions = remember(spotifyActions) {
        spotifyActions.copy(
            onOpenArtist = { artist ->
                spotifyActions.onOpenArtist(artist)
                navigateTo(WmpPage.SpotifyArtist)
            },
            onOpenAlbum = { album ->
                spotifyActions.onOpenAlbum(album)
                navigateTo(WmpPage.SpotifyAlbum)
            },
            onOpenPlaylist = { playlist ->
                spotifyActions.onOpenPlaylist(playlist)
                navigateTo(WmpPage.SpotifyPlaylist)
            }
        )
    }

    val wmpYtMusicActions = remember(ytMusicActions) {
        ytMusicActions.copy(
            onOpenArtist = { browseId ->
                ytMusicActions.onOpenArtist(browseId)
                navigateTo(WmpPage.YtMusicArtist)
            },
            onOpenAlbum = { browseId ->
                ytMusicActions.onOpenAlbum(browseId)
                navigateTo(WmpPage.YtMusicAlbum)
            },
            onOpenPlaylist = { playlistId ->
                ytMusicActions.onOpenPlaylist(playlistId)
                navigateTo(WmpPage.YtMusicPlaylist)
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("wmp_mode_root")
    ) {
        // LAYER 1: Live backdrop + full-bleed scrollable client views
        Box(
            modifier = Modifier
                .fillMaxSize()
                .recordAeroBackdrop(backdropState)
        ) {
            WmpFrutigerAeroBackdrop(palette = palette)

            AnimatedContent(
                targetState = currentPage,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "wmp_page_transition",
                modifier = Modifier.fillMaxSize()
            ) { page ->
                when (page) {
                    WmpPage.Library -> {
                        WmpLibraryBrowser(
                            category = selectedCategory,
                            visibleCategories = visibleCategories,
                            searchQuery = searchQuery,
                            libraryState = libraryState,
                            spotifyState = spotifyState,
                            isSpotifyActive = isSpotifyActive,
                            spotifyActions = wmpSpotifyActions,
                            ytMusicState = ytMusicState,
                            isYtMusicActive = isYtMusicActive,
                            ytMusicActions = wmpYtMusicActions,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            homeListState = homeListState,
                            albumsGridState = albumsGridState,
                            artistsListState = artistsListState,
                            songsListState = songsListState,
                            favoritesListState = favoritesListState,
                            genresListState = genresListState,
                            onCategoryChanged = { cat ->
                                selectedCategory = cat
                                if (cat == WmpLibraryCategory.HOME && isSpotifyActive) {
                                    spotifyActions.onEnsureHomeLoaded()
                                }
                                if (cat == WmpLibraryCategory.HOME && isYtMusicActive &&
                                    !ytMusicState.homeFeed.hasLoaded && !ytMusicState.homeFeed.isLoading
                                ) {
                                    ytMusicActions.onRefreshHome()
                                }
                                if (cat == WmpLibraryCategory.PLAYLISTS && isYtMusicActive &&
                                    ytMusicState.session.isAuthenticated &&
                                    !ytMusicState.library.hasLoaded && !ytMusicState.library.isLoading
                                ) {
                                    ytMusicActions.onRefreshLibrary()
                                }
                            },
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onOpenAlbum = { albumKey -> navigateTo(WmpPage.AlbumDetail(albumKey)) },
                            onOpenGenre = { genreName -> navigateTo(WmpPage.GenreDetail(genreName)) },
                            onOpenSettings = { navigateTo(WmpPage.Settings) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTrack = onLongPressTrack,
                            onLongPressAlbum = onLongPressAlbum,
                            onReshuffleHome = onReshuffleHome
                        )
                    }
                    WmpPage.SpotifyArtist -> {
                        WmpSpotifyArtistDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    WmpPage.SpotifyAlbum -> {
                        WmpSpotifyAlbumDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    WmpPage.SpotifyPlaylist -> {
                        WmpSpotifyPlaylistDetailView(
                            spotifyState = spotifyState,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpSpotifyActions
                        )
                    }
                    WmpPage.YtMusicArtist -> {
                        WmpYtMusicArtistDetailView(
                            state = ytMusicState,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpYtMusicActions
                        )
                    }
                    WmpPage.YtMusicAlbum -> {
                        WmpYtMusicAlbumDetailView(
                            state = ytMusicState,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpYtMusicActions
                        )
                    }
                    WmpPage.YtMusicPlaylist -> {
                        WmpYtMusicPlaylistDetailView(
                            state = ytMusicState,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            actions = wmpYtMusicActions
                        )
                    }
                    is WmpPage.ArtistDetail -> {
                        val targetKey = CadenceRepository.normalizeArtistKey(page.artistName)
                        val artist = libraryState.artists.firstOrNull {
                            CadenceRepository.normalizeArtistKey(it.name) == targetKey
                        }
                        val detailState = remember(page.artistName) {
                            artistDetailScrollMap.getOrPut(page.artistName) { LazyListState() }
                        }
                        WmpArtistDetailView(
                            artist = artist,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onOpenAlbum = { albumKey -> navigateTo(WmpPage.AlbumDetail(albumKey)) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTrack = onLongPressTrack,
                            onLongPressAlbum = onLongPressAlbum,
                            listState = detailState
                        )
                    }
                    is WmpPage.AlbumDetail -> {
                        val album = libraryState.albums.firstOrNull { it.key == page.albumKey }
                        val detailState = remember(page.albumKey) {
                            albumDetailScrollMap.getOrPut(page.albumKey) { LazyListState() }
                        }
                        WmpAlbumDetailView(
                            album = album,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTrack = onLongPressTrack,
                            onLongPressAlbum = onLongPressAlbum,
                            listState = detailState
                        )
                    }
                    is WmpPage.GenreDetail -> {
                        val genre = libraryState.genres.firstOrNull { it.name == page.genreName }
                        val detailState = remember(page.genreName) {
                            genreDetailScrollMap.getOrPut(page.genreName) { LazyListState() }
                        }
                        WmpGenreDetailView(
                            genre = genre,
                            currentPlayingTrackId = currentTrack?.fileId,
                            palette = palette,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onPlayTracks = onPlayTracks,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTrack = onLongPressTrack,
                            listState = detailState
                        )
                    }
                    WmpPage.NowPlaying -> {
                        val livePlaybackState by playbackStateFlow.collectAsStateWithLifecycle()
                        WmpNowPlayingView(
                            playbackState = livePlaybackState,
                            lyricsState = lyricsState,
                            palette = palette,
                            selectedVisualizer = wmpVisualizer,
                            imageLoader = imageLoader,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onSelectVisualizer = onSelectVisualizer,
                            onOpenArtist = { artistName -> navigateTo(WmpPage.ArtistDetail(artistName)) },
                            onToggleFavorite = onToggleFavorite,
                            onSeekTo = onSeekTo,
                            onRetryLyrics = onRetryLyrics,
                            onJumpToQueueIndex = onJumpToQueueIndex,
                            onRemoveFromQueue = onRemoveFromQueue
                        )
                    }
                    WmpPage.Settings -> {
                        val livePlaybackState by playbackStateFlow.collectAsStateWithLifecycle()
                        WmpSettingsView(
                            libraryState = libraryState,
                            playbackState = livePlaybackState,
                            selectedAeroColor = wmpAeroColor,
                            palette = palette,
                            topChromePadding = topChromeHeightDp,
                            bottomChromePadding = bottomChromeHeightDp,
                            onSelectInterfaceMode = onSelectInterfaceMode,
                            onSelectAeroColor = onSelectAeroColor,
                            spotifyConnected = spotifyConnected,
                            ytMusicState = ytMusicState,
                            plexState = plexState,
                            plexConnected = plexConnected,
                            plexServerName = plexServerName,
                            plexSyncing = plexSyncing,
                            subsonicState = subsonicState,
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
        }

        // LAYER 2: Compact Top Floating Windows 7 Chrome
        // Single-row Aero Glass bar: Back Orb + Recessed Search Box + Settings Orb
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        topChromeHeightDp = with(density) { size.height.toDp() }
                    }
                }
        ) {
            WmpAeroGlassSurface(
                backdropState = backdropState,
                palette = palette,
                tintAlpha = 0.44f,
                blurRadius = 16.dp,
                saturation = 1.65f,
                elevation = if (currentPage == WmpPage.Library) 2.dp else 8.dp,
                drawTopOuterEdge = false,
                drawBottomOuterEdge = true,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WmpAeroNavOrb(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        enabled = canGoBack,
                        palette = palette,
                        onClick = { goBack() },
                        modifier = Modifier.testTag("wmp_nav_back")
                    )

                    WmpWin7SearchBox(
                        query = searchQuery,
                        onQueryChange = { newQuery ->
                            searchQuery = newQuery
                            if (isSpotifyActive) spotifyActions.onSearchCatalog(newQuery)
                        if (isYtMusicActive) ytMusicActions.onSearchQueryChange(newQuery)
                            if (newQuery.isNotEmpty() && currentPage != WmpPage.Library) {
                                navigateTo(WmpPage.Library)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    WmpAeroGlassIconButton(
                        icon = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.settings_title),
                        active = currentPage == WmpPage.Settings,
                        palette = palette,
                        isCircular = true,
                        onClick = {
                            if (currentPage == WmpPage.Settings) goBack() else navigateTo(WmpPage.Settings)
                        },
                        modifier = Modifier.testTag("wmp_settings_button")
                    )
                }
            }

            if (currentPage == WmpPage.Library) {
                WmpExplorerCommandBar {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(commandBarScrollState)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        visibleCategories.forEach { cat ->
                            WmpCommandBarButton(
                                label = cat.label,
                                selected = selectedCategory == cat,
                                onClick = {
                                    selectedCategory = cat
                                    if (cat == WmpLibraryCategory.HOME && isSpotifyActive) {
                                        spotifyActions.onEnsureHomeLoaded()
                                    }
                                },
                                modifier = Modifier.testTag("wmp_cat_${cat.name.lowercase()}")
                            )
                        }
                        if (libraryState.tracks.isNotEmpty()) {
                            WmpCommandBarButton(
                                label = "Shuffle all",
                                leadingIcon = Icons.Outlined.Shuffle,
                                selected = false,
                                onClick = { onPlayTracks(libraryState.tracks, 0, true) },
                                modifier = Modifier.testTag("wmp_cmd_shuffle_all")
                            )
                        }
                    }
                }
            }
        }

        // LAYER 3: Compact Bottom Floating Aero Glass Transport Dock + Live Plex Download Progress
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        bottomChromeHeightDp = with(density) { size.height.toDp() }
                    }
                }
        ) {
            WmpPlexDownloadProgressStrip(plexState = plexState)
            WmpTransportDockHost(
                backdropState = backdropState,
                playbackStateFlow = playbackStateFlow,
                palette = palette,
                imageLoader = imageLoader,
                isNowPlaying = currentPage == WmpPage.NowPlaying,
                onSeekTo = onSeekTo,
                onTogglePlayPause = onTogglePlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                onToggleShuffle = onToggleShuffle,
                onCycleRepeat = onCycleRepeat,
                onOpenNowPlaying = { navigateTo(WmpPage.NowPlaying) }
            )
        }
    }
}

@Composable
private fun WmpTransportDockHost(
    backdropState: WmpAeroBackdropState,
    playbackStateFlow: StateFlow<PlaybackUiState>,
    palette: WmpAeroPalette,
    imageLoader: ImageLoader,
    isNowPlaying: Boolean,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenNowPlaying: () -> Unit
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    WmpTransportDock(
        backdropState = backdropState,
        playbackState = playbackState,
        palette = palette,
        imageLoader = imageLoader,
        isNowPlaying = isNowPlaying,
        onSeekTo = onSeekTo,
        onTogglePlayPause = onTogglePlayPause,
        onSkipPrevious = onSkipPrevious,
        onSkipNext = onSkipNext,
        onToggleShuffle = onToggleShuffle,
        onCycleRepeat = onCycleRepeat,
        onOpenNowPlaying = onOpenNowPlaying
    )
}

/**
 * Exact Windows 7 Explorer / WMP 12 Recessed Search Box (`SearchBox`):
 * Replaces breadcrumbs in the header for a compact single-row Aero bar.
 */
@Composable
private fun WmpWin7SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(2.dp)

    Row(
        modifier = modifier
            .height(34.dp)
            .clip(shape)
            .drawBehind {
                val cornerPx = 2.dp.toPx()
                val strokePx = 1.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = if (isFocused) 0.99f else 0.92f),
                    cornerRadius = CornerRadius(cornerPx)
                )
                drawLine(
                    color = Color(0xFFD5DCE4),
                    start = Offset(strokePx, strokePx * 1.5f),
                    end = Offset(size.width - strokePx, strokePx * 1.5f),
                    strokeWidth = strokePx
                )
                drawWin7BevelBorder(
                    outerColor = if (isFocused) {
                        Color(0xFF3D7BAD)
                    } else {
                        Color(0xFF475C72).copy(alpha = 0.78f)
                    },
                    innerHighlightColor = if (isFocused) {
                        Color(0xFFB7D9F7).copy(alpha = 0.85f)
                    } else {
                        Color.White.copy(alpha = 0.65f)
                    },
                    cornerRadiusPx = cornerPx,
                    strokePx = strokePx
                )
            }
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = OpenSansFamily,
                fontSize = 13.sp,
                color = Win7Tokens.TextBody
            ),
            cursorBrush = SolidColor(Color(0xFF1766C2)),
            decorationBox = { inner ->
                if (query.isEmpty()) {
                    Text(
                        text = "Search library…",
                        fontFamily = OpenSansFamily,
                        fontSize = 13.sp,
                        fontStyle = FontStyle.Italic,
                        color = Color(0xFF6D7B88)
                    )
                }
                inner()
            },
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { isFocused = it.isFocused }
                .testTag("wmp_search_input")
        )
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.testTag("wmp_search_clear")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_clear_search),
                    tint = Color(0xFF435B75),
                    modifier = Modifier.size(15.dp)
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = Color(0xFF3A73A8),
                modifier = Modifier
                    .padding(end = 7.dp)
                    .size(16.dp)
            )
        }
    }
}

private fun DefaultLibraryTab.toWmpCategory(playlistsAvailable: Boolean): WmpLibraryCategory = when (this) {
    DefaultLibraryTab.HOME -> WmpLibraryCategory.HOME
    DefaultLibraryTab.ARTISTS -> WmpLibraryCategory.ARTISTS
    DefaultLibraryTab.ALBUMS -> WmpLibraryCategory.ALBUMS
    DefaultLibraryTab.SONGS -> WmpLibraryCategory.SONGS
    DefaultLibraryTab.GENRES -> WmpLibraryCategory.GENRES
    DefaultLibraryTab.FAVORITES -> WmpLibraryCategory.FAVORITES
    DefaultLibraryTab.PLAYLISTS -> if (playlistsAvailable) WmpLibraryCategory.PLAYLISTS else WmpLibraryCategory.HOME
}

