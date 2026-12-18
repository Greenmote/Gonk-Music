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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.data.local.AppInterfaceMode
import com.example.data.local.TrackEntity
import com.example.data.repository.CadenceRepository
import com.example.data.repository.ScanMode
import com.example.spotify.SpotifyDiscoveryActions
import com.example.spotify.SpotifyWebPlaybackHost
import com.example.ui.components.BottomNavTab
import com.example.ui.components.CadenceBottomNavBar
import com.example.ui.components.CadenceNavigationRail
import com.example.ui.components.MiniPlayerBar
import com.example.ui.screens.AlbumDetailScreen
import com.example.ui.screens.ArtistDetailScreen
import com.example.ui.screens.IpodModeScreen
import com.example.ui.screens.MusicLibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.spotify.SpotifyAlbumDetailScreen
import com.example.ui.screens.spotify.SpotifyArtistDetailScreen
import com.example.ui.screens.spotify.SpotifyPlaylistDetailScreen
import com.example.ui.screens.spotify.SpotifySetupScreen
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
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val spotifyState by viewModel.spotifyState.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = libraryState.settings.darkThemeOverride ?: systemDark
    val interfaceMode = libraryState.settings.interfaceMode

    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    var isNowPlayingExpanded by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.persistPlaybackSnapshotNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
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

    val requestLocalAudioPermission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audioPermLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            localFolderPickerLauncher.launch(null)
        }
    }

    val pickLocalFolder: () -> Unit = {
        localFolderPickerLauncher.launch(null)
    }

    val openSpotifySetupGuide: () -> Unit = {
        viewModel.spotifyController.setSetupGuideVisible(true)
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

    val playTracksWithPermissionCheck: (List<TrackEntity>, Int, Boolean) -> Unit = { tracks, startIdx, shuffle ->
        if (!requestedNotificationPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestedNotificationPerm = true
            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        viewModel.playTracks(tracks, startIdx, shuffle)
    }

    val isSpotifyActive = libraryState.settings.spotifyEnabled && spotifyState.session.isAuthenticated

    val baseSpotifyActions = remember(viewModel, openSpotifySetupGuide) {
        SpotifyDiscoveryActions(
            onSearchCatalog = viewModel::searchSpotifyCatalog,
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
            // Headless in-app Spotify Web Playback SDK host (active across all 4 UI modes when connected & enabled)
            SpotifyWebPlaybackHost(
                isAuthenticated = spotifyState.session.isAuthenticated && libraryState.settings.spotifyEnabled,
                controller = viewModel.spotifyController.sdkController,
                onProvideToken = { cb -> viewModel.spotifyController.provideAccessTokenForSdk(cb) },
                onSdkEvent = { evt -> viewModel.spotifyController.onSdkEvent(evt) }
            )

            when (interfaceMode) {
                AppInterfaceMode.IPOD -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        IpodModeScreen(
                            libraryState = libraryState,
                            playbackState = playbackState,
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
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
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
                            onToggleFavorite = viewModel::toggleFavorite
                        )
                    }
                }

                AppInterfaceMode.ZUNE -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        ZuneModeScreen(
                            libraryState = libraryState,
                            playbackState = playbackState,
                            zuneAccentColor = libraryState.settings.zuneAccentColor,
                            imageLoader = viewModel.imageLoader,
                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                            onSelectZuneAccent = viewModel::setZuneAccentColor,
                            spotifyConnected = spotifyState.session.isAuthenticated,
                            spotifyState = spotifyState,
                            spotifyActions = baseSpotifyActions,
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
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
                            onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                            onRemoveFromQueue = viewModel::removeFromQueue
                        )
                    }
                }

                AppInterfaceMode.WINDOWS_MEDIA_PLAYER -> {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) }
                    ) { _ ->
                        WmpModeScreen(
                            libraryState = libraryState,
                            playbackState = playbackState,
                            wmpAeroColor = libraryState.settings.wmpAeroColor,
                            wmpVisualizer = libraryState.settings.wmpVisualizer,
                            imageLoader = viewModel.imageLoader,
                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                            onSelectAeroColor = viewModel::setWmpAeroColor,
                            onSelectVisualizer = viewModel::setWmpVisualizer,
                            spotifyConnected = spotifyState.session.isAuthenticated,
                            spotifyState = spotifyState,
                            spotifyActions = baseSpotifyActions,
                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                            onToggleSpotify = viewModel::setSpotifyEnabled,
                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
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
                            onJumpToQueueIndex = viewModel::jumpToQueueIndex,
                            onRemoveFromQueue = viewModel::removeFromQueue
                        )
                    }
                }

                AppInterfaceMode.MODERN -> {
                    val backStackEntry by navController.currentBackStackEntryAsState()
                    val currentRouteName = backStackEntry?.destination?.route.orEmpty()
                    val isSetupScreen = currentRouteName.contains("SetupRoute")

                    val selectedBottomTab = when {
                        currentRouteName.contains("SettingsRoute") -> BottomNavTab.SETTINGS
                        else -> BottomNavTab.LIBRARY
                    }

                    val navigateTopTab: (BottomNavTab) -> Unit = { tab ->
                        val target: Any = when (tab) {
                            BottomNavTab.LIBRARY -> LibraryRoute
                            BottomNavTab.SETTINGS -> SettingsRoute
                        }
                        navController.navigate(target) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useNavRail = maxWidth >= 600.dp && !isSetupScreen

                        Row(modifier = Modifier.fillMaxSize()) {
                            if (useNavRail) {
                                CadenceNavigationRail(
                                    selectedTab = selectedBottomTab,
                                    onSelectTab = navigateTopTab
                                )
                            }

                            Scaffold(
                                modifier = Modifier.weight(1f),
                                snackbarHost = { SnackbarHost(snackbarHostState) },
                                bottomBar = {
                                    if (!isSetupScreen) {
                                        Column {
                                            if (playbackState.currentTrack != null) {
                                                MiniPlayerBar(
                                                    playbackState = playbackState,
                                                    imageLoader = viewModel.imageLoader,
                                                    onTogglePlayPause = viewModel::togglePlayPause,
                                                    onSkipNext = viewModel::skipNext,
                                                    onExpand = { isNowPlayingExpanded = true }
                                                )
                                            }
                                            if (!useNavRail) {
                                                CadenceBottomNavBar(
                                                    selectedTab = selectedBottomTab,
                                                    onSelectTab = navigateTopTab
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
                                            isDarkTheme = isDarkTheme,
                                            isStandaloneOnboarding = true,
                                            onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                                            onToggleDynamicColor = viewModel::setDynamicColor,
                                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                                            onToggleSpotify = viewModel::setSpotifyEnabled,
                                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
                                            onDisconnectSpotify = { viewModel.spotifyController.signOut() },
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
                                            playbackState = playbackState,
                                            spotifyState = spotifyState,
                                            isSpotifyActive = isSpotifyActive,
                                            spotifyActions = modernSpotifyActions,
                                            imageLoader = viewModel.imageLoader,
                                            onSelectTab = viewModel::selectLibraryTab,
                                            onToggleSearch = viewModel::setSearchActive,
                                            onSearchQueryChange = viewModel::updateSearchQuery,
                                            onOpenFolders = { navigateTopTab(BottomNavTab.SETTINGS) },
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
                                            onToggleFavorite = viewModel::toggleFavorite
                                        )
                                    }

                                    composable<SettingsRoute> {
                                        SettingsScreen(
                                            state = libraryState,
                                            spotifyState = spotifyState,
                                            isDarkTheme = isDarkTheme,
                                            isStandaloneOnboarding = false,
                                            onToggleTheme = { viewModel.toggleTheme(isDarkTheme) },
                                            onToggleDynamicColor = viewModel::setDynamicColor,
                                            onSelectInterfaceMode = viewModel::setInterfaceMode,
                                            onToggleLocalMusic = viewModel::setLocalMusicEnabled,
                                            onToggleSpotify = viewModel::setSpotifyEnabled,
                                            onToggleGaplessPlayback = viewModel::setGaplessPlaybackEnabled,
                                            onSelectSpotifyAudioQuality = viewModel::setSpotifyAudioQuality,
                                            onOpenSpotifySetupGuide = openSpotifySetupGuide,
                                            onDisconnectSpotify = { viewModel.spotifyController.signOut() },
                                            onRequestLocalAudioPermission = requestLocalAudioPermission,
                                            onPickLocalFolder = pickLocalFolder,
                                            onRemoveLocalTreeUri = viewModel::removeLocalFolderTreeUri,
                                            onSelectScanMode = viewModel::setScanMode,
                                            onToggleFolderSelection = viewModel::toggleFolderSelection,
                                            onRefreshFolders = viewModel::refreshFolders,
                                            onStartScan = { viewModel.startLocalLibraryScan() },
                                            onDeepHeaderScan = { viewModel.launchLocalMetadataEnrichment(forceResync = true) },
                                            onContinueToLibrary = { navigateTopTab(BottomNavTab.LIBRARY) }
                                        )
                                    }

                                    composable<AlbumDetailRoute> { entry ->
                                        val route = entry.toRoute<AlbumDetailRoute>()
                                        val album = libraryState.albums.firstOrNull { it.key == route.albumKey }
                                        AlbumDetailScreen(
                                            album = album,
                                            playbackState = playbackState,
                                            imageLoader = viewModel.imageLoader,
                                            onBack = { navController.popBackStack() },
                                            onOpenArtist = { artistName ->
                                                navController.navigate(ArtistDetailRoute(artistName))
                                            },
                                            onPlayTracks = playTracksWithPermissionCheck,
                                            onPlayNext = viewModel::playNextInQueue,
                                            onAddToQueue = viewModel::appendToQueue,
                                            onToggleFavorite = viewModel::toggleFavorite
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
                                            }
                                        )
                                    }

                                    composable<SpotifyArtistRoute> {
                                        LaunchedEffect(isSpotifyActive) {
                                            if (!isSpotifyActive) navController.popBackStack()
                                        }
                                        SpotifyArtistDetailScreen(
                                            spotifyState = spotifyState,
                                            currentTrackId = playbackState.currentTrack?.fileId,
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
                                            currentTrackId = playbackState.currentTrack?.fileId,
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
                                            currentTrackId = playbackState.currentTrack?.fileId,
                                            imageLoader = viewModel.imageLoader,
                                            actions = modernSpotifyActions,
                                            onBack = { navController.popBackStack() }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Full-Screen Expandable Now Playing Overlay (Modern App)
                    AnimatedVisibility(
                        visible = isNowPlayingExpanded && playbackState.currentTrack != null,
                        enter = slideInVertically(animationSpec = tween(320)) { it },
                        exit = slideOutVertically(animationSpec = tween(240)) { it }
                    ) {
                        NowPlayingScreen(
                            playbackState = playbackState,
                            imageLoader = viewModel.imageLoader,
                            onCollapse = { isNowPlayingExpanded = false },
                            onSeekTo = viewModel::seekTo,
                            onTogglePlayPause = viewModel::togglePlayPause,
                            onSkipPrevious = viewModel::skipPrevious,
                            onSkipNext = viewModel::skipNext,
                            onToggleShuffle = viewModel::toggleShuffle,
                            onCycleRepeat = viewModel::cycleRepeatMode,
                            onToggleFavorite = viewModel::toggleFavorite,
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
        }
    }
}
