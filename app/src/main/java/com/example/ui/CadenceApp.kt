package com.example.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AppInterfaceMode
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyWebPlaybackHost
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlexDownloadProgressBanner
import com.example.ui.screens.AlbumDetailScreen
import com.example.ui.screens.ArtistDetailScreen
import com.example.ui.screens.IpodModeScreen
import com.example.ui.screens.MusicLibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.plex.PlexAlbumDownloadDialog
import com.example.ui.screens.plex.PlexBatchAlbumDownloadDialog
import com.example.ui.screens.plex.PlexLoginScreen
import com.example.ui.screens.plex.PlexTrackDownloadDialog
import com.example.ui.screens.spotify.SpotifyAlbumDetailScreen
import com.example.ui.screens.spotify.SpotifyArtistDetailScreen
import com.example.ui.screens.spotify.SpotifyPlaylistDetailScreen
import com.example.ui.screens.spotify.SpotifySetupScreen
import com.example.ui.screens.subsonic.SubsonicLoginScreen
import com.example.ui.screens.wmp.WmpModeScreen
import com.example.ui.screens.zune.ZuneModeScreen
import com.example.ui.theme.CadenceTheme
import kotlinx.serialization.Serializable

@Serializable
object SetupRoute

@Serializable
object LibraryRoute

@Serializable
object SettingsRoute

@Serializable
data class AlbumDetailRoute(val albumKey: String)

@Serializable
data class ArtistDetailRoute(val artistName: String)

@Serializable
object SpotifyArtistRoute

@Serializable
object SpotifyAlbumRoute

@Serializable
object SpotifyPlaylistRoute

@Composable
fun CadenceApp(
    viewModel: CadenceViewModel = viewModel()
) {
    val context = LocalContext.current
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val spotifyState by viewModel.spotifyState.collectAsStateWithLifecycle()
    val plexState by viewModel.plexState.collectAsStateWithLifecycle()
    val subsonicState by viewModel.subsonicState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = libraryState.settings.darkThemeOverride ?: systemDark
    val interfaceMode = libraryState.settings.interfaceMode

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var isNowPlayingExpanded by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.setForegroundActive(true)
                    viewModel.checkTwoHourAutoRefresh()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    viewModel.persistPlaybackSnapshotNow()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.setForegroundActive(false)
                    viewModel.persistPlaybackSnapshotNow()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            viewModel.setForegroundActive(false)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Android 13+ notification permission for Media3 playback notification
    var requestedNotificationPerm by rememberSaveable { mutableStateOf(false) }
    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    // Android 13+ granular audio-only permission for local device audio library scanning
    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onLocalAudioPermissionResult(granted)
    }

    // Zero-permission Storage Access Framework folder tree picker (works on all Android versions)
    val localFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.addLocalFolderTreeUri(treeUri)
        }
    }

    val requestLocalAudioPermission: () -> Unit = remember(audioPermLauncher, localFolderPickerLauncher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                audioPermLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
            } else {
                localFolderPickerLauncher.launch(null)
            }
        }
    }

    val pickLocalFolder: () -> Unit = remember(localFolderPickerLauncher) {
        { localFolderPickerLauncher.launch(null) }
    }

    // Zero-permission Storage Access Framework folder picker for choosing where downloaded songs are saved
    val plexOfflineFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            viewModel.setPlexOfflineFolderUri(treeUri)
        }
    }

    val pickPlexOfflineFolder: () -> Unit = remember(plexOfflineFolderPickerLauncher) {
        { plexOfflineFolderPickerLauncher.launch(null) }
    }

    val openSpotifySetupGuide: () -> Unit = remember(viewModel) {
        { viewModel.spotifyController.setSetupGuideVisible(true) }
    }

    val openPlexLogin: () -> Unit = remember(viewModel) {
        { viewModel.plexController.setLoginSheetVisible(true) }
    }

    val openSubsonicLogin: () -> Unit = remember(viewModel) {
        { viewModel.subsonicController.setLoginSheetVisible(true) }
    }

    var longPressedPlexTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var longPressedPlexAlbum by remember { mutableStateOf<AlbumSummary?>(null) }

    val handleLongPressTrack: (TrackEntity) -> Unit = remember {
        { track ->
            if (track.isPlexTrack) {
                longPressedPlexTrack = track
            }
        }
    }

    var showBatchAlbumDownloadDialog by remember { mutableStateOf(false) }

    val handleLongPressAlbum: (AlbumSummary) -> Unit = remember {
        { album ->
            if (album.tracks.any { it.isPlexTrack }) {
                longPressedPlexAlbum = album
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.NavigateToLibrary -> {
                    navController.navigate(LibraryRoute) {
                        popUpTo(SetupRoute) { inclusive = true }
                        launchSingleTop = true
                    }
                }
                is UiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.message)
                }
            }
        }
    }

    val playTracksWithPermissionCheck: (List<TrackEntity>, Int, Boolean) -> Unit = remember(viewModel, notificationPermLauncher) {
        { tracks, startIdx, shuffle ->
            if (!requestedNotificationPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestedNotificationPerm = true
                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.playTracks(tracks, startIdx, shuffle)
        }
    }

    val isSpotifyActive = !libraryState.isOffline &&
        libraryState.settings.spotifyEnabled &&
        spotifyState.session.isAuthenticated

    val baseSpotifyActions = remember(viewModel, openSpotifySetupGuide) {
        SpotifyDiscoveryActions(
            onSearchCatalog = viewModel::searchSpotifyCatalog,
            onEnsureHomeLoaded = { viewModel.spotifyController.loadHomeFeed(force = false) },
            onRefreshHome = { viewModel.spotifyController.loadHomeFeed(force = true) },
            onOpenArtist = { artist -> viewModel.spotifyController.openArtistPage(artist) },
            onOpenAlbum = { album -> viewModel.spotifyController.openAlbumPage(album) },
            onOpenPlaylist = { playlist -> viewModel.spotifyController.openPlaylistPage(playlist) },
            onToggleFollowArtist = { artist -> viewModel.spotifyController.toggleFollowArtist(artist) },
            onToggleSaveAlbum = { album, tracks -> viewModel.spotifyController.toggleSaveAlbum(album, tracks) },
            onToggleLikeTrack = { track -> viewModel.spotifyController.toggleLikeCatalogTrack(track) },
            onPlayCatalogTracks = { tracks, startIdx, shuffle ->
                if (!requestedNotificationPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestedNotificationPerm = true
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.playSpotifyCatalogTracks(tracks, startIdx, shuffle)
            },
            onReconnectSpotify = openSpotifySetupGuide
        )
    }

    val modernSpotifyActions = remember(baseSpotifyActions, navController) {
        baseSpotifyActions.copy(
            onOpenArtist = { artist ->
                baseSpotifyActions.onOpenArtist(artist)
                navController.navigate(SpotifyArtistRoute) { launchSingleTop = true }
            },
            onOpenAlbum = { album ->
                baseSpotifyActions.onOpenAlbum(album)
                navController.navigate(SpotifyAlbumRoute) { launchSingleTop = true }
            },
            onOpenPlaylist = { playlist ->
                baseSpotifyActions.onOpenPlaylist(playlist)
                navController.navigate(SpotifyPlaylistRoute) { launchSingleTop = true }
            }
        )
    }

    val startDestination: Any = remember {
        if (libraryState.settings.hasCompletedOnboarding || libraryState.tracks.isNotEmpty() || libraryState.hasLocalAudioPermission) {
            LibraryRoute
        } else {
            SetupRoute
        }
    }

    CadenceTheme(
        darkTheme = isDarkTheme,
        dynamicColor = libraryState.settings.dynamicColorEnabled
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Headless in-app Spotify Web Playback SDK host (mounted only when online, connected & enabled)
            SpotifyWebPlaybackHost(
                isAuthenticated = !libraryState.isOffline &&
                    spotifyState.session.isAuthenticated &&
                    libraryState.settings.spotifyEnabled,
                controller = viewModel.spotifyController.sdkController,
                onProvideToken = { cb -> viewModel.spotifyController.provideAccessTokenForSdk(cb) },
                onSdkEvent = { evt -> viewModel.spotifyController.onSdkEvent(evt) }
            )

            when (interfaceMode) {
                AppInterfaceMode.IPOD -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        val ipodPlaybackState by viewModel.playbackState.collectAsStateWithLifecycle()
                        IpodModeScreen(
                            libraryState = libraryState,
                            playbackState = ipodPlaybackState,
                            chassisColor = libraryState.settings.ipodChassisColor,
                            isDarkMode = isDarkTheme,
                            darkThemeOverride = libraryState.settings.darkThemeOverride,
                            imageLoader = viewModel.imageLoader,
                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                            onSelectChassisColor = viewModel::setIpodChassisColor,
                            onCycleDarkMode = { viewModel.cycleDarkThemeMode(libraryState.settings.darkThemeOverride) },
                            spotifyConnected = spotifyState.session.isAuthenticated,
                            spotifyState = spotifyState,
                            spotifyActions = baseSpotifyActions,
                            plexState = plexState,
                            plexConnected = plexState.session.isConnected,
                            plexServerName = plexState.session.serverName,
                            subsonicState = subsonicState,
                            lyricsState = lyricsState,
                            onRetryLyrics = viewModel::retryLoadLyrics,
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onTogglePlex = viewModel::setPlexEnabled,
                            onToggleSubsonic = viewModel::setSubsonicEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onSelectPlexAudioQuality = viewModel::setPlexAudioQuality,
                            onSelectSubsonicAudioQuality = viewModel::setSubsonicAudioQuality,
                            onSelectPlexStreamCacheLimit = viewModel::setPlexStreamCacheLimit,
                            onSelectPlexPreloadCount = viewModel::setPlexPreloadNextCount,
                            onClearPlexStreamCache = viewModel::clearPlexStreamCache,
                            onTogglePlexSaveOfflineLocally = viewModel::setPlexSaveOfflineLocally,
                            onPickPlexOfflineFolder = pickPlexOfflineFolder,
                            onResetPlexOfflineFolder = viewModel::clearPlexOfflineFolderUri,
                            onRemoveOfflinePlexTrack = { viewModel.removeOfflinePlexTrackById(it) },
                            onRemoveOfflinePlexAlbum = viewModel::removeOfflinePlexAlbum,
                            onClearAllPlexOfflineDownloads = viewModel::clearAllPlexOfflineDownloads,
                            onOpenBatchDownloadAlbums = { showBatchAlbumDownloadDialog = true },
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
                            onOpenPlexLogin = openPlexLogin,
                            onRescanPlexLibrary = { viewModel.plexController.syncLibrary(force = true) },
                            onOpenSubsonicLogin = openSubsonicLogin,
                            onRescanSubsonicLibrary = viewModel::rescanSubsonicLibrary,
                            onDisconnectSubsonic = { viewModel.subsonicController.disconnect() },
                            onSelectAlbumSortOrder = viewModel::setAlbumSortOrder,
                            onRescanLocalLibrary = { viewModel.startLocalLibraryScan() },
                            onPickLocalFolder = pickLocalFolder,
                            onRequestLocalAudioPermission = requestLocalAudioPermission,
                            onPlayTracks = playTracksWithPermissionCheck,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext,
                            onSeekTo = viewModel::seekTo,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onLongPressTrack = handleLongPressTrack,
                            onLongPressAlbum = handleLongPressAlbum
                        )
                    }
                }

                AppInterfaceMode.ZUNE -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        ZuneModeScreen(
                            libraryState = libraryState,
                            currentTrack = currentTrack,
                            playbackStateFlow = viewModel.playbackState,
                            zuneAccentColor = libraryState.settings.zuneAccentColor,
                            imageLoader = viewModel.imageLoader,
                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                            onSelectZuneAccent = viewModel::setZuneAccentColor,
                            spotifyConnected = spotifyState.session.isAuthenticated,
                            spotifyState = spotifyState,
                            spotifyActions = baseSpotifyActions,
                            plexState = plexState,
                            subsonicState = subsonicState,
                            lyricsState = lyricsState,
                            onRetryLyrics = viewModel::retryLoadLyrics,
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onTogglePlex = viewModel::setPlexEnabled,
                            onToggleSubsonic = viewModel::setSubsonicEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onSelectPlexAudioQuality = viewModel::setPlexAudioQuality,
                            onSelectSubsonicAudioQuality = viewModel::setSubsonicAudioQuality,
                            onSelectPlexStreamCacheLimit = viewModel::setPlexStreamCacheLimit,
                            onSelectPlexPreloadCount = viewModel::setPlexPreloadNextCount,
                            onClearPlexStreamCache = viewModel::clearPlexStreamCache,
                            onTogglePlexSaveOfflineLocally = viewModel::setPlexSaveOfflineLocally,
                            onPickPlexOfflineFolder = pickPlexOfflineFolder,
                            onResetPlexOfflineFolder = viewModel::clearPlexOfflineFolderUri,
                            onRemoveOfflinePlexTrack = { viewModel.removeOfflinePlexTrackById(it) },
                            onRemoveOfflinePlexAlbum = viewModel::removeOfflinePlexAlbum,
                            onClearAllPlexOfflineDownloads = viewModel::clearAllPlexOfflineDownloads,
                            onOpenBatchDownloadAlbums = { showBatchAlbumDownloadDialog = true },
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
                            onOpenPlexLogin = openPlexLogin,
                            onRescanPlexLibrary = { viewModel.plexController.syncLibrary(force = true) },
                            onOpenSubsonicLogin = openSubsonicLogin,
                            onRescanSubsonicLibrary = viewModel::rescanSubsonicLibrary,
                            onDisconnectSubsonic = { viewModel.subsonicController.disconnect() },
                            onSelectAlbumSortOrder = viewModel::setAlbumSortOrder,
                            onSelectDefaultLibraryTab = viewModel::setDefaultLibraryTab,
                            onSelectScanMode = viewModel::setScanMode,
                            onRescanLocalLibrary = { viewModel.startLocalLibraryScan() },
                            onPickLocalFolder = pickLocalFolder,
                            onRequestLocalAudioPermission = requestLocalAudioPermission,
                            onPlayTracks = playTracksWithPermissionCheck,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext,
                            onSeekTo = viewModel::seekTo,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onLongPressTrack = handleLongPressTrack,
                            onLongPressAlbum = handleLongPressAlbum,
                            onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onReshuffleHome = viewModel::reshuffleHomePicks
                        )
                    }
                }

                AppInterfaceMode.WINDOWS_MEDIA_PLAYER -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        WmpModeScreen(
                            libraryState = libraryState,
                            currentTrack = currentTrack,
                            playbackStateFlow = viewModel.playbackState,
                            wmpAeroColor = libraryState.settings.wmpAeroColor,
                            wmpVisualizer = libraryState.settings.wmpVisualizer,
                            imageLoader = viewModel.imageLoader,
                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                            onSelectAeroColor = viewModel::setWmpAeroColor,
                            onSelectVisualizer = viewModel::setWmpVisualizer,
                            spotifyConnected = spotifyState.session.isAuthenticated,
                            spotifyState = spotifyState,
                            spotifyActions = baseSpotifyActions,
                            plexState = plexState,
                            plexConnected = plexState.session.isConnected,
                            plexServerName = plexState.session.serverName,
                            plexSyncing = plexState.isSyncingLibrary,
                            subsonicState = subsonicState,
                            lyricsState = lyricsState,
                            onRetryLyrics = viewModel::retryLoadLyrics,
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onTogglePlex = viewModel::setPlexEnabled,
                            onToggleSubsonic = viewModel::setSubsonicEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onSelectPlexAudioQuality = viewModel::setPlexAudioQuality,
                            onSelectSubsonicAudioQuality = viewModel::setSubsonicAudioQuality,
                            onSelectPlexStreamCacheLimit = viewModel::setPlexStreamCacheLimit,
                            onSelectPlexPreloadCount = viewModel::setPlexPreloadNextCount,
                            onClearPlexStreamCache = viewModel::clearPlexStreamCache,
                            onTogglePlexSaveOfflineLocally = viewModel::setPlexSaveOfflineLocally,
                            onPickPlexOfflineFolder = pickPlexOfflineFolder,
                            onResetPlexOfflineFolder = viewModel::clearPlexOfflineFolderUri,
                            onRemoveOfflinePlexTrack = { viewModel.removeOfflinePlexTrackById(it) },
                            onRemoveOfflinePlexAlbum = viewModel::removeOfflinePlexAlbum,
                            onClearAllPlexOfflineDownloads = viewModel::clearAllPlexOfflineDownloads,
                            onOpenBatchDownloadAlbums = { showBatchAlbumDownloadDialog = true },
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
                            onOpenPlexLogin = openPlexLogin,
                            onRescanPlexLibrary = { viewModel.plexController.syncLibrary(force = true) },
                            onOpenSubsonicLogin = openSubsonicLogin,
                            onRescanSubsonicLibrary = viewModel::rescanSubsonicLibrary,
                            onDisconnectSubsonic = { viewModel.subsonicController.disconnect() },
                            onSelectAlbumSortOrder = viewModel::setAlbumSortOrder,
                            onSelectDefaultLibraryTab = viewModel::setDefaultLibraryTab,
                            onSelectScanMode = viewModel::setScanMode,
                            onRescanLocalLibrary = { viewModel.startLocalLibraryScan() },
                            onPickLocalFolder = pickLocalFolder,
                            onRequestLocalAudioPermission = requestLocalAudioPermission,
                            onPlayTracks = playTracksWithPermissionCheck,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext,
                            onSeekTo = viewModel::seekTo,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onLongPressTrack = handleLongPressTrack,
                            onLongPressAlbum = handleLongPressAlbum,
                            onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onReshuffleHome = viewModel::reshuffleHomePicks
                        )
                    }
                }

                AppInterfaceMode.MODERN -> {
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRouteName = backStackEntry?.destination?.route.orEmpty()
                    val isSetupScreen = currentRouteName.contains("SetupRoute")

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            if (!isSetupScreen && (currentTrack != null || plexState.isDownloading)) {
                                Column(modifier = Modifier.navigationBarsPadding()) {
                                    PlexDownloadProgressBanner(
                                        plexState = plexState,
                                        modifier = Modifier.padding(
                                            start = 12.dp,
                                            end = 12.dp,
                                            top = 4.dp,
                                            bottom = if (currentTrack != null) 4.dp else 8.dp
                                        )
                                    )
                                    if (currentTrack != null) {
                                        ModernMiniPlayerHost(
                                            viewModel = viewModel,
                                            onExpand = { isNowPlayingExpanded = true }
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        NavHost(
                            navController = navController,
                            startDestination = startDestination,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                        ) {
                            composable<SetupRoute> {
                                SettingsScreen(
                                    state = libraryState,
                                    spotifyState = spotifyState,
                                    plexState = plexState,
                                    subsonicState = subsonicState,
                                    imageLoader = viewModel.imageLoader,
                                    isDarkTheme = isDarkTheme,
                                    isStandaloneOnboarding = true,
                                    onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                                    onToggleDynamicColor = viewModel::setDynamicColor,
                                    onSelectInterfaceMode = viewModel::setInterfaceMode,
                                    onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                                    onToggleSpotify = viewModel::setSpotifyEnabled,
                                    onTogglePlex = viewModel::setPlexEnabled,
                                    onToggleSubsonic = viewModel::setSubsonicEnabled,
                                    onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                                    onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                                    onSelectPlexAudioQuality = viewModel::setPlexAudioQuality,
                                    onSelectSubsonicAudioQuality = viewModel::setSubsonicAudioQuality,
                                    onSelectPlexStreamCacheLimit = viewModel::setPlexStreamCacheLimit,
                                    onSelectPlexPreloadCount = viewModel::setPlexPreloadNextCount,
                                    onClearPlexStreamCache = viewModel::clearPlexStreamCache,
                                    onTogglePlexSaveOfflineLocally = viewModel::setPlexSaveOfflineLocally,
                                    onPickPlexOfflineFolder = pickPlexOfflineFolder,
                                    onResetPlexOfflineFolder = viewModel::clearPlexOfflineFolderUri,
                                    onRemoveOfflinePlexTrack = { viewModel.removeOfflinePlexTrackById(it) },
                                    onRemoveOfflinePlexAlbum = viewModel::removeOfflinePlexAlbum,
                                    onClearAllPlexOfflineDownloads = viewModel::clearAllPlexOfflineDownloads,
                                    onOpenBatchDownloadAlbums = { showBatchAlbumDownloadDialog = true },
                                    onOpenSpotifySetupGuide = openSpotifySetupGuide,
                                    onDisconnectSpotify = { viewModel.spotifyController.signOut() },
                                    onOpenPlexLogin = openPlexLogin,
                                    onRescanPlexLibrary = { viewModel.plexController.syncLibrary(force = true) },
                                    onDisconnectPlex = { viewModel.plexController.signOut() },
                                    onOpenSubsonicLogin = openSubsonicLogin,
                                    onRescanSubsonicLibrary = viewModel::rescanSubsonicLibrary,
                                    onDisconnectSubsonic = { viewModel.subsonicController.disconnect() },
                                    onSelectAlbumSortOrder = viewModel::setAlbumSortOrder,
                                    onSelectDefaultLibraryTab = viewModel::setDefaultLibraryTab,
                                    onRequestLocalAudioPermission = requestLocalAudioPermission,
                                    onPickLocalFolder = pickLocalFolder,
                                    onRemoveLocalTreeUri = viewModel::removeLocalFolderTreeUri,
                                    onSelectScanMode = viewModel::setScanMode,
                                    onToggleFolderSelection = viewModel::toggleFolderSelection,
                                    onRefreshFolders = viewModel::refreshFolders,
                                    onStartScan = {
                                        viewModel.startLocalLibraryScan(navigateToLibraryAfter = true)
                                    },
                                    onDeepHeaderScan = { viewModel.launchLocalMetadataEnrichment(forceResync = true) },
                                    onContinueToLibrary = viewModel::completeOnboardingWithoutScan
                                )
                            }

                            composable<LibraryRoute> {
                                MusicLibraryScreen(
                                    state = libraryState,
                                    currentTrack = currentTrack,
                                    spotifyState = spotifyState,
                                    isSpotifyActive = isSpotifyActive,
                                    spotifyActions = modernSpotifyActions,
                                    imageLoader = viewModel.imageLoader,
                                    onSelectTab = viewModel::selectLibraryTab,
                                    onToggleSearch = viewModel::setSearchActive,
                                    onSearchQueryChange = viewModel::updateSearchQuery,
                                    onOpenSettings = {
                                        viewModel.refreshPlexStreamCacheStats()
                                        navController.navigate(SettingsRoute) { launchSingleTop = true }
                                    },
                                    onOpenFolders = {
                                        navController.navigate(SettingsRoute) { launchSingleTop = true }
                                    },
                                    onScanAllAudio = {
                                        val canReadLocal = libraryState.hasLocalAudioPermission ||
                                            libraryState.settings.localTreeUris.isNotEmpty()
                                        if (canReadLocal) {
                                            viewModel.startLocalLibraryScan(overrideMode = ScanMode.FULL_SCAN)
                                        } else {
                                            requestLocalAudioPermission()
                                        }
                                    },
                                    onOpenAlbum = { albumKey ->
                                        navController.navigate(AlbumDetailRoute(albumKey))
                                    },
                                    onOpenArtist = { artistName ->
                                        navController.navigate(ArtistDetailRoute(artistName))
                                    },
                                    onPlayTracks = playTracksWithPermissionCheck,
                                    onPlayNext = viewModel::playNextInQueue,
                                    onAddToQueue = viewModel::appendToQueue,
                                    onToggleFavorite = viewModel::toggleFavorite,
                                    onLongPressTrack = handleLongPressTrack,
                                    onLongPressAlbum = handleLongPressAlbum,
                                    onDownloadPlexTrack = handleLongPressTrack,
                                    onRemovePlexDownload = viewModel::removePlexTrackDownload,
                                    onReshuffleHome = viewModel::reshuffleHomePicks
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    state = libraryState,
                                    spotifyState = spotifyState,
                                    plexState = plexState,
                                    subsonicState = subsonicState,
                                    imageLoader = viewModel.imageLoader,
                                    isDarkTheme = isDarkTheme,
                                    isStandaloneOnboarding = false,
                                    onBack = { navController.popBackStack() },
                                    onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                                    onToggleDynamicColor = viewModel::setDynamicColor,
                                    onSelectInterfaceMode = viewModel::setInterfaceMode,
                                    onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                                    onToggleSpotify = viewModel::setSpotifyEnabled,
                                    onTogglePlex = viewModel::setPlexEnabled,
                                    onToggleSubsonic = viewModel::setSubsonicEnabled,
                                    onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                                    onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                                    onSelectPlexAudioQuality = viewModel::setPlexAudioQuality,
                                    onSelectSubsonicAudioQuality = viewModel::setSubsonicAudioQuality,
                                    onSelectPlexStreamCacheLimit = viewModel::setPlexStreamCacheLimit,
                                    onSelectPlexPreloadCount = viewModel::setPlexPreloadNextCount,
                                    onClearPlexStreamCache = viewModel::clearPlexStreamCache,
                                    onTogglePlexSaveOfflineLocally = viewModel::setPlexSaveOfflineLocally,
                                    onPickPlexOfflineFolder = pickPlexOfflineFolder,
                                    onResetPlexOfflineFolder = viewModel::clearPlexOfflineFolderUri,
                                    onRemoveOfflinePlexTrack = { viewModel.removeOfflinePlexTrackById(it) },
                                    onRemoveOfflinePlexAlbum = viewModel::removeOfflinePlexAlbum,
                                    onClearAllPlexOfflineDownloads = viewModel::clearAllPlexOfflineDownloads,
                                    onOpenBatchDownloadAlbums = { showBatchAlbumDownloadDialog = true },
                                    onOpenSpotifySetupGuide = openSpotifySetupGuide,
                                    onDisconnectSpotify = { viewModel.spotifyController.signOut() },
                                    onOpenPlexLogin = openPlexLogin,
                                    onRescanPlexLibrary = { viewModel.plexController.syncLibrary(force = true) },
                                    onDisconnectPlex = { viewModel.plexController.signOut() },
                                    onOpenSubsonicLogin = openSubsonicLogin,
                                    onRescanSubsonicLibrary = viewModel::rescanSubsonicLibrary,
                                    onDisconnectSubsonic = { viewModel.subsonicController.disconnect() },
                                    onSelectAlbumSortOrder = viewModel::setAlbumSortOrder,
                                    onSelectDefaultLibraryTab = viewModel::setDefaultLibraryTab,
                                    onRequestLocalAudioPermission = requestLocalAudioPermission,
                                    onPickLocalFolder = pickLocalFolder,
                                    onRemoveLocalTreeUri = viewModel::removeLocalFolderTreeUri,
                                    onSelectScanMode = viewModel::setScanMode,
                                    onToggleFolderSelection = viewModel::toggleFolderSelection,
                                    onRefreshFolders = viewModel::refreshFolders,
                                    onStartScan = { viewModel.startLocalLibraryScan() },
                                    onDeepHeaderScan = { viewModel.launchLocalMetadataEnrichment(forceResync = true) },
                                    onContinueToLibrary = { navController.popBackStack() }
                                )
                            }

                                    composable<AlbumDetailRoute> { entry ->
                                        val route = entry.toRoute<AlbumDetailRoute>()
                                        val album = libraryState.albums.firstOrNull { it.key == route.albumKey }
                                        AlbumDetailScreen(
                                            album = album,
                                            currentTrackId = currentTrack?.fileId,
                                            imageLoader = viewModel.imageLoader,
                                            onBack = { navController.popBackStack() },
                                            onOpenArtist = { artistName ->
                                                navController.navigate(ArtistDetailRoute(artistName))
                                            },
                                            onPlayTracks = playTracksWithPermissionCheck,
                                            onPlayNext = viewModel::playNextInQueue,
                                            onAddToQueue = viewModel::appendToQueue,
                                            onToggleFavorite = viewModel::toggleFavorite,
                                            onLongPressTrack = handleLongPressTrack,
                                            onLongPressAlbum = handleLongPressAlbum,
                                            onDownloadPlexTrack = handleLongPressTrack,
                                            onRemovePlexDownload = viewModel::removePlexTrackDownload
                                        )
                                    }

                                    composable<ArtistDetailRoute> { entry ->
                                        val route = entry.toRoute<ArtistDetailRoute>()
                                        val targetKey = CadenceRepository.normalizeArtistKey(route.artistName)
                                        val artist = libraryState.artists.firstOrNull {
                                            CadenceRepository.normalizeArtistKey(it.name) == targetKey
                                        }
                                        ArtistDetailScreen(
                                            artist = artist,
                                            imageLoader = viewModel.imageLoader,
                                            onBack = { navController.popBackStack() },
                                            onOpenAlbum = { albumKey ->
                                                navController.navigate(AlbumDetailRoute(albumKey))
                                            },
                                            onShuffleArtist = { tracks ->
                                                playTracksWithPermissionCheck(tracks, 0, true)
                                            },
                                            onLongPressAlbum = handleLongPressAlbum
                                        )
                                    }

                                    composable<SpotifyArtistRoute> {
                                        LaunchedEffect(isSpotifyActive) {
                                            if (!isSpotifyActive) navController.popBackStack()
                                        }
                                        SpotifyArtistDetailScreen(
                                            spotifyState = spotifyState,
                                            currentTrackId = currentTrack?.fileId,
                                            imageLoader = viewModel.imageLoader,
                                            actions = modernSpotifyActions,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable<SpotifyAlbumRoute> {
                                        LaunchedEffect(isSpotifyActive) {
                                            if (!isSpotifyActive) navController.popBackStack()
                                        }
                                        SpotifyAlbumDetailScreen(
                                            spotifyState = spotifyState,
                                            currentTrackId = currentTrack?.fileId,
                                            imageLoader = viewModel.imageLoader,
                                            actions = modernSpotifyActions,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }

                                    composable<SpotifyPlaylistRoute> {
                                        LaunchedEffect(isSpotifyActive) {
                                            if (!isSpotifyActive) navController.popBackStack()
                                        }
                                        SpotifyPlaylistDetailScreen(
                                            spotifyState = spotifyState,
                                            currentTrackId = currentTrack?.fileId,
                                            imageLoader = viewModel.imageLoader,
                                            actions = modernSpotifyActions,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }
                            }

                    // Full-Screen Expandable Now Playing Overlay (Modern App)
                    AnimatedVisibility(
                        visible = isNowPlayingExpanded && currentTrack != null,
                        enter = slideInVertically(animationSpec = tween(320)) { it },
                        exit = slideOutVertically(animationSpec = tween(240)) { it }
                    ) {
                        val livePlaybackState by viewModel.playbackState.collectAsStateWithLifecycle()
                        NowPlayingScreen(
                            playbackState = livePlaybackState,
                            lyricsState = lyricsState,
                            imageLoader = viewModel.imageLoader,
                            onCollapse = { isNowPlayingExpanded = false },
                            onSeekTo = viewModel::seekTo,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleFavorite = viewModel::toggleFavorite,
                            onRetryLyrics = viewModel::retryLoadLyrics,
                            onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                            onRemoveFromQueue = viewModel::removeFromQueue,
                            onRefreshOutputDevice = viewModel::refreshOutputDevice
                        )
                    }
                }
            }

            // Full-Screen Spotify Personal Tier Setup Guide & Connect Overlay (accessible from ALL 4 UI modes)
            AnimatedVisibility(
                visible = spotifyState.showSetupGuide,
                enter = slideInVertically(animationSpec = tween(280)) { it },
                exit = slideOutVertically(animationSpec = tween(220)) { it }
            ) {
                BackHandler {
                    viewModel.spotifyController.setSetupGuideVisible(false)
                }
                SpotifySetupScreen(
                    state = spotifyState,
                    showBackButton = true,
                    onBack = { viewModel.spotifyController.setSetupGuideVisible(false) },
                    onSaveClientId = { viewModel.spotifyController.saveClientId(it) },
                    onLoginWithSpotify = { clientId ->
                        viewModel.spotifyController.startLogin(clientId) { authUri ->
                            runCatching {
                                val browserIntent = Intent(Intent.ACTION_VIEW, authUri).apply {
                                    addCategory(Intent.CATEGORY_BROWSABLE)
                                }
                                context.startActivity(browserIntent)
                            }
                        }
                    },
                    onSubmitManualCallback = { viewModel.spotifyController.handleManualCallbackUrl(it) },
                    onDisconnect = { viewModel.spotifyController.signOut() }
                )
            }

            // Full-Screen Plex Media Server Login & Server Picker Overlay (accessible from ALL 4 UI modes)
            AnimatedVisibility(
                visible = plexState.showLoginSheet,
                enter = slideInVertically(animationSpec = tween(280)) { it },
                exit = slideOutVertically(animationSpec = tween(220)) { it }
            ) {
                BackHandler {
                    viewModel.plexController.setLoginSheetVisible(false)
                }
                PlexLoginScreen(
                    state = plexState,
                    onBack = { viewModel.plexController.setLoginSheetVisible(false) },
                    onStartPlexTvSignIn = {
                        viewModel.plexController.startPlexTvSignIn { authUri ->
                            runCatching {
                                val browserIntent = Intent(Intent.ACTION_VIEW, authUri).apply {
                                    addCategory(Intent.CATEGORY_BROWSABLE)
                                }
                                context.startActivity(browserIntent)
                            }
                        }
                    },
                    onCancelPlexTvSignIn = { viewModel.plexController.cancelPlexTvSignIn() },
                    onRefreshServers = { viewModel.plexController.refreshAvailableServers() },
                    onSelectServer = { server -> viewModel.plexController.selectServer(server) },
                    onConnectDirectServer = { url, token ->
                        viewModel.plexController.connectDirectServer(url, token)
                    },
                    onSyncLibrary = { viewModel.plexController.syncLibrary(force = true) },
                    onDisconnect = { viewModel.plexController.signOut() }
                )
            }

            // Full-Screen Subsonic / Navidrome Server Login & Quality Overlay (accessible from ALL 4 UI modes)
            AnimatedVisibility(
                visible = subsonicState.showLoginSheet,
                enter = slideInVertically(animationSpec = tween(280)) { it },
                exit = slideOutVertically(animationSpec = tween(220)) { it }
            ) {
                BackHandler {
                    viewModel.subsonicController.setLoginSheetVisible(false)
                }
                SubsonicLoginScreen(
                    state = subsonicState,
                    audioQuality = libraryState.settings.subsonicAudioQuality,
                    onConnect = { serverUrl, username, password ->
                        viewModel.setSubsonicEnabled(true)
                        viewModel.subsonicController.connect(serverUrl, username, password)
                    },
                    onRescanLibrary = viewModel::rescanSubsonicLibrary,
                    onSetAudioQuality = viewModel::setSubsonicAudioQuality,
                    onDisconnect = { viewModel.subsonicController.disconnect() },
                    onClose = { viewModel.subsonicController.setLoginSheetVisible(false) }
                )
            }

            // Long-press Plex song offline download dialog (shared across all 4 UI modes)
            longPressedPlexTrack?.let { track ->
                val isDownloaded = track.fileId in plexState.downloadedTrackIds || track.isDownloadedPlexTrack
                val isDownloading = track.fileId in plexState.downloadingTrackIds
                PlexTrackDownloadDialog(
                    track = track,
                    isDownloaded = isDownloaded,
                    isDownloading = isDownloading,
                    defaultQuality = libraryState.settings.plexAudioQuality,
                    defaultFormat = libraryState.settings.plexDownloadFormat,
                    onDismiss = { longPressedPlexTrack = null },
                    onDownload = { quality, format -> viewModel.downloadPlexTrack(track, quality, format) },
                    onRemoveDownload = { viewModel.removePlexTrackDownload(track) },
                    onPlayNow = { playTracksWithPermissionCheck(listOf(track), 0, false) },
                    onPlayNext = { viewModel.playNextInQueue(track) },
                    onAddToQueue = { viewModel.appendToQueue(track) }
                )
            }

            // Long-press Plex album offline download dialog (shared across all 4 UI modes)
            longPressedPlexAlbum?.let { album ->
                PlexAlbumDownloadDialog(
                    album = album,
                    downloadedTrackIds = plexState.downloadedTrackIds,
                    downloadingTrackIds = plexState.downloadingTrackIds,
                    defaultQuality = libraryState.settings.plexAudioQuality,
                    defaultFormat = libraryState.settings.plexDownloadFormat,
                    onDismiss = { longPressedPlexAlbum = null },
                    onDownloadAlbum = { quality, format -> viewModel.downloadPlexAlbum(album, quality, format) },
                    onRemoveAlbumDownloads = { viewModel.removePlexAlbumDownloads(album) },
                    onPlayAlbum = { playTracksWithPermissionCheck(album.tracks, 0, false) }
                )
            }

            // Batch download multiple Plex albums from Settings (shared across all 4 UI modes)
            if (showBatchAlbumDownloadDialog) {
                PlexBatchAlbumDownloadDialog(
                    albums = libraryState.albums,
                    plexState = plexState,
                    imageLoader = viewModel.imageLoader,
                    defaultQuality = libraryState.settings.plexAudioQuality,
                    defaultFormat = libraryState.settings.plexDownloadFormat,
                    onDismiss = { showBatchAlbumDownloadDialog = false },
                    onDownloadAlbums = { albums, quality, format ->
                        viewModel.downloadPlexAlbums(albums, quality, format)
                    },
                    onCancelActiveDownloads = viewModel::cancelPlexDownloads
                )
            }
        }
    }
}

@Composable
private fun ModernMiniPlayerHost(
    viewModel: CadenceViewModel,
    onExpand: () -> Unit
) {
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    MiniPlayerBar(
        playbackState = playbackState,
        imageLoader = viewModel.imageLoader,
        onTogglePlayPause = viewModel::togglePlayPause,
        onSkipNext = viewModel::skipNext,
        onExpand = onExpand
    )
}
