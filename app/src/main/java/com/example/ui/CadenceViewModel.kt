package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import java.io.File
import com.example.data.local.AlbumSortOrder
import com.example.data.local.AppInterfaceMode
import com.example.data.local.CadenceDatabase
import com.example.data.local.CadencePreferences
import com.example.data.local.CadenceSettings
import com.example.data.local.DefaultLibraryTab
import com.example.data.local.HOME_AUTO_REFRESH_INTERVAL_MS
import com.example.data.local.IpodChassisColor
import com.example.data.local.LocalFolderEntity
import com.example.data.local.PersistedHomePicks
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.data.local.PlexStreamCacheLimit
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.WmpAeroColor
import com.example.data.local.WmpVisualizerPreset
import com.example.data.local.ZuneAccentColor
import com.example.data.local.LocalMusicScanner
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import com.example.data.repository.ArtistSummary
import com.example.data.repository.CadenceRepository
import com.example.data.repository.GenreSummary
import com.example.data.repository.LibraryTab
import com.example.data.repository.NetworkConnectivityMonitor
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.lyrics.LyricsRepository
import com.example.lyrics.LyricsUiState
import com.example.playback.AudioVisualizerBridge
import com.example.playback.PlaybackController
import com.example.playback.PlaybackUiState
import com.example.plex.PlexController
import com.example.plex.PlexUiState
import com.example.spotify.SpotifyController
import com.example.spotify.SpotifyTrackItem
import com.example.spotify.SpotifyUiState
import com.example.subsonic.SubsonicAudioQuality
import com.example.subsonic.SubsonicController
import com.example.subsonic.SubsonicUiState
import com.example.ytmusic.YtMusicController
import com.example.ytmusic.YtMusicUiState
import com.example.ui.screens.HomeRandomPicks
import com.example.ui.screens.HomeStaticShelves
import com.example.ui.screens.RecentlyPlayedEntry
import com.example.ui.screens.buildHomeRandomPicks
import com.example.ui.screens.buildHomeStaticShelves
import com.example.ui.screens.buildRecentlyPlayedEntries
import com.example.ui.screens.resolveHomeRandomPicks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiEvent {
    data object NavigateToLibrary : UiEvent
    data class ShowMessage(val message: String) : UiEvent
}

@Immutable
data class CadenceLibraryState(
    val settings: CadenceSettings = CadenceSettings(),
    val tracks: List<TrackEntity> = emptyList(),
    val recentlyPlayedTracks: List<TrackEntity> = emptyList(),
    val recentlyPlayedEntries: List<RecentlyPlayedEntry> = emptyList(),
    val homeRandomPicks: HomeRandomPicks = HomeRandomPicks(emptyList(), emptyList(), emptyList()),
    val homeStaticShelves: HomeStaticShelves = HomeStaticShelves(emptyList(), emptyList(), emptyList(), emptyList()),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val genres: List<GenreSummary> = emptyList(),
    val folders: List<LocalFolderEntity> = emptyList(),
    val selectedTab: LibraryTab = LibraryTab.HOME,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val hasLocalAudioPermission: Boolean = false,
    val isOffline: Boolean = false
)

class CadenceViewModel(application: Application) : AndroidViewModel(application) {

    private val database = CadenceDatabase.getInstance(application)
    private val preferences = CadencePreferences(application)
    private val repository = CadenceRepository(
        dao = database.cadenceDao(),
        preferences = preferences,
        localScanner = LocalMusicScanner(application, database.cadenceDao())
    )
    val playbackController = PlaybackController(
        appContext = application,
        scope = viewModelScope,
        onStreamCacheUpdated = { plexController.refreshStreamCacheStats() },
        onPlexStreamError = { plexController.checkServerReachability(syncIfEmpty = false, evictPool = true) }
    )

    val imageLoader: ImageLoader = CadenceImageLoader.get(application)

    private val _selectedTab = MutableStateFlow(LibraryTab.HOME)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    private val _hasLocalAudioPermission = MutableStateFlow(
        LocalMusicScanner.hasAudioLibraryPermission(application)
    )
    private val networkStateFlow = NetworkConnectivityMonitor
        .observeNetworkState(application)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = NetworkConnectivityMonitor.currentNetworkState(application)
        )
    private val isOnlineFlow: StateFlow<Boolean> = networkStateFlow
        .map { it.isOnline }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = networkStateFlow.value.isOnline
        )

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private enum class ActivePlaybackSource { LOCAL, SPOTIFY, YTMUSIC_WEB }

    private val _activeSource = MutableStateFlow(ActivePlaybackSource.LOCAL)

    val spotifyController: SpotifyController = SpotifyController(
        context = application,
        scope = viewModelScope,
        onNotify = { msg -> _events.tryEmit(UiEvent.ShowMessage(msg)) },
        onBeforeSpotifyPlayback = {
            _activeSource.value = ActivePlaybackSource.SPOTIFY
            if (playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
        },
        onLoginSuccess = {
            viewModelScope.launch {
                preferences.setSpotifyEnabled(true)
            }
        }
    )

    val spotifyState: StateFlow<SpotifyUiState> = spotifyController.uiState

    val plexController = PlexController(
        context = application,
        scope = viewModelScope,
        onNotify = { msg -> _events.tryEmit(UiEvent.ShowMessage(msg)) },
        onConnectedSuccess = {
            viewModelScope.launch {
                preferences.setPlexEnabled(true)
            }
        }
    )

    val plexState: StateFlow<PlexUiState> = plexController.uiState

    val subsonicController = SubsonicController(
        context = application,
        scope = viewModelScope,
        onNotify = { msg -> _events.tryEmit(UiEvent.ShowMessage(msg)) },
        onConnectedSuccess = {
            viewModelScope.launch {
                preferences.setSubsonicEnabled(true)
            }
        }
    )

    val subsonicState: StateFlow<SubsonicUiState> = subsonicController.uiState

    val ytMusicController = YtMusicController(
        context = application,
        scope = viewModelScope,
        onNotify = { msg -> _events.tryEmit(UiEvent.ShowMessage(msg)) },
        onPlayResolvedTracks = { tracks, startIndex, shuffle ->
            _activeSource.value = ActivePlaybackSource.LOCAL
            spotifyController.pauseIfPlaying()
            playbackController.playTracks(tracks, startIndex, shuffle)
        },
        onStartWebPlayback = {
            _activeSource.value = ActivePlaybackSource.YTMUSIC_WEB
            spotifyController.pauseIfPlaying()
            if (playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
        }
    )

    val ytMusicState: StateFlow<YtMusicUiState> = ytMusicController.uiState

    private val lyricsRepository = LyricsRepository(
        context = application,
        subsonicLyricsFetcher = { songId, artist, title ->
            subsonicController.fetchLyrics(songId, artist, title)
        }
    )
    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()
    private var lyricsJob: Job? = null

    val playbackState: StateFlow<PlaybackUiState> = combine(
        _activeSource,
        playbackController.state,
        spotifyController.unifiedPlaybackState,
        ytMusicController.queueState,
        ytMusicController.webPlaybackState
    ) { source, localState, spotifyPbState, ytQueuePair, ytWebState ->
        when (source) {
            ActivePlaybackSource.SPOTIFY -> {
                if (spotifyPbState.currentTrack != null || spotifyPbState.isBuffering || !spotifyPbState.playbackError.isNullOrBlank()) {
                    spotifyPbState
                } else {
                    localState
                }
            }
            ActivePlaybackSource.YTMUSIC_WEB -> {
                val (ytQueue, ytIndex) = ytQueuePair
                if (ytQueue.isNotEmpty()) {
                    ytWebState.copy(
                        queue = ytQueue,
                        currentIndex = ytIndex.coerceIn(0, ytQueue.lastIndex)
                    )
                } else {
                    ytWebState
                }
            }
            ActivePlaybackSource.LOCAL -> {
                val (ytQueue, ytIndex) = ytQueuePair
                if (localState.currentTrack?.isYtMusicTrack == true && ytQueue.isNotEmpty()) {
                    localState.copy(
                        queue = ytQueue,
                        currentIndex = ytIndex.coerceIn(0, ytQueue.lastIndex)
                    )
                } else {
                    localState
                }
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = playbackController.state.value
    )

    /**
     * Narrow track-only stream that emits ONLY when the active song changes (never on 500ms position ticks),
     * preventing full library and scrolling list recompositions during playback.
     */
    val currentTrack: StateFlow<TrackEntity?> = playbackState
        .map { it.currentTrack }
        .distinctUntilChanged { a, b ->
            a?.fileId == b?.fileId &&
                a?.isFavorite == b?.isFavorite &&
                a?.artworkUrl == b?.artworkUrl &&
                a?.title == b?.title
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = playbackController.state.value.currentTrack
        )

    private val uiControlsFlow = combine(
        _selectedTab,
        _searchQuery,
        _isSearchActive,
        _syncStatus,
        _hasLocalAudioPermission
    ) { tab, query, searchActive, syncStatus, hasAudioPerm ->
        UiControls(
            tab = tab,
            query = query,
            searchActive = searchActive,
            syncStatus = syncStatus,
            hasLocalAudioPermission = hasAudioPerm
        )
    }.distinctUntilChanged()

    private val subsonicSourceFlow = combine(
        subsonicController.subsonicTracks,
        subsonicController.uiState.map { it.session.isConnected }.distinctUntilChanged(),
        ytMusicController.ytMusicTracks
    ) { subTracks, subConnected, ytTracks ->
        Triple(subTracks, subConnected, ytTracks)
    }.distinctUntilChanged()

    private val externalSourcesFlow = combine(
        spotifyController.spotifyTracks,
        spotifyController.uiState.map { it.session.isAuthenticated }.distinctUntilChanged(),
        plexController.plexTracks,
        plexController.uiState.map { px ->
            (px.session.isConnected || px.downloadedTrackIds.isNotEmpty()) to px.isServerReachable
        }.distinctUntilChanged(),
        subsonicSourceFlow
    ) { spotifyTracks, spAuth, plexTracks, pxFlags, subsonicAndYt ->
        ExternalSourcesSnapshot(
            spotifyTracks = spotifyTracks,
            spotifyAuthenticated = spAuth,
            plexTracks = plexTracks,
            plexAvailable = pxFlags.first,
            plexServerReachable = pxFlags.second,
            subsonicTracks = subsonicAndYt.first,
            subsonicConnected = subsonicAndYt.second,
            ytMusicTracks = subsonicAndYt.third
        )
    }.distinctUntilChanged()

    private val externalSyncOverlayFlow = combine(
        spotifyController.uiState.map { sp ->
            ExternalSyncInfo(sp.isLoadingLibrary, sp.syncProgressLabel ?: "Syncing Spotify library…", sp.syncProcessed, sp.syncTotal)
        }.distinctUntilChanged(),
        plexController.uiState.map { px ->
            PlexSyncInfo(px.isSyncingLibrary, px.syncProgressLabel ?: "Syncing Plex library…", px.syncProcessed, px.syncTotal, px.downloadStatusLabel)
        }.distinctUntilChanged(),
        subsonicController.uiState.map { sub ->
            ExternalSyncInfo(sub.isSyncingLibrary, sub.syncProgressLabel.ifBlank { "Syncing Subsonic library…" }, sub.syncProcessed, sub.syncTotal)
        }.distinctUntilChanged()
    ) { spSync, pxSync, subSync ->
        Triple(spSync, pxSync, subSync)
    }.distinctUntilChanged()

    private val libraryDataSettingsFlow = repository.settings
        .map { settings ->
            LibraryDataSettings(
                localMusicEnabled = settings.localMusicEnabled,
                spotifyEnabled = settings.spotifyEnabled,
                ytMusicEnabled = settings.ytMusicEnabled,
                plexEnabled = settings.plexEnabled,
                subsonicEnabled = settings.subsonicEnabled,
                albumSortOrder = settings.albumSortOrder
            )
        }
        .distinctUntilChanged()

    private val dataFlow = combine(
        libraryDataSettingsFlow,
        repository.allTracks,
        repository.allFolders,
        externalSourcesFlow,
        isOnlineFlow
    ) { settings, localTracks, folders, external, isOnline ->
        val effectiveLocal = if (settings.localMusicEnabled) localTracks else emptyList()
        val effectiveSpotify = if (isOnline && settings.spotifyEnabled && external.spotifyAuthenticated) {
            external.spotifyTracks
        } else {
            emptyList()
        }
        val effectivePlex = if (settings.plexEnabled && external.plexAvailable) {
            if (isOnline && external.plexServerReachable) {
                external.plexTracks
            } else {
                // When device is offline or Plex server cannot be reached, show only saved offline Plex tracks
                external.plexTracks.filter { it.isDownloadedPlexTrack }
            }
        } else {
            emptyList()
        }
        val effectiveSubsonic = if (isOnline && settings.subsonicEnabled && external.subsonicConnected) {
            external.subsonicTracks
        } else {
            emptyList()
        }
        val effectiveYtMusic = if (settings.ytMusicEnabled && !settings.spotifyEnabled) {
            // Keep cached YouTube Music tracks visible across brief offline/network-validation blips
            external.ytMusicTracks
        } else {
            emptyList()
        }
        // 1) Avoid duplicating shared offline Plex downloads if Local Music also scanned Music/Gonk Music
        val offlinePlexMediaKeys = effectivePlex
            .asSequence()
            .filter { it.isDownloadedPlexTrack }
            .mapNotNull { normalizeMediaUriKey(it.mediaUri) }
            .toSet()
        val deduplicatedLocal = if (offlinePlexMediaKeys.isEmpty()) {
            effectiveLocal
        } else {
            effectiveLocal.filterNot { local ->
                val key = normalizeMediaUriKey(local.mediaUri)
                key != null && key in offlinePlexMediaKeys
            }
        }
        // 2) If a song already exists locally on the device AND also in Plex, do not duplicate it
        // in the unified library (keep the local copy, while preserving shared offline Plex URI matches above).
        val deduplicatedPlex = if (deduplicatedLocal.isEmpty() || effectivePlex.isEmpty()) {
            effectivePlex
        } else {
            val localByTitle = deduplicatedLocal.groupBy { normalizeLibraryMatchText(it.title) }
            effectivePlex.filterNot { plexTrack ->
                val plexUriKey = normalizeMediaUriKey(plexTrack.mediaUri)
                val isOwnSharedOfflineUri = plexTrack.isDownloadedPlexTrack &&
                    plexUriKey != null &&
                    effectiveLocal.any { normalizeMediaUriKey(it.mediaUri) == plexUriKey }
                if (isOwnSharedOfflineUri) {
                    false
                } else {
                    val normTitle = normalizeLibraryMatchText(plexTrack.title)
                    val candidates = if (normTitle.isNotEmpty()) localByTitle[normTitle].orEmpty() else emptyList()
                    candidates.any { localTrack -> tracksRepresentSameSong(localTrack, plexTrack) }
                }
            }
        }
        val mergedTracks = deduplicatedLocal + effectiveSpotify + effectiveYtMusic + deduplicatedPlex + effectiveSubsonic
        val tracksById = mergedTracks.associateBy { it.fileId }
        val albumAndArtistTracks = mergedTracks.filter { it.isIncludedInAlbumsAndArtists }
        val builtAlbums = CadenceRepository.buildAlbums(albumAndArtistTracks, settings.albumSortOrder)
        val builtArtists = CadenceRepository.buildArtists(albumAndArtistTracks, settings.albumSortOrder)
        val builtGenres = CadenceRepository.buildGenres(mergedTracks)
        DataSnapshot(
            tracks = mergedTracks,
            tracksById = tracksById,
            albums = builtAlbums,
            artists = builtArtists,
            genres = builtGenres,
            homeStaticShelves = buildHomeStaticShelves(mergedTracks, builtAlbums, builtGenres),
            folders = folders,
            isOffline = !isOnline
        )
    }.flowOn(Dispatchers.Default)

    private val libraryMetaFlow = combine(
        repository.settings,
        preferences.recentlyPlayedIdsFlow,
        preferences.homePicksFlow
    ) { settings, recentIds, persistedPicks ->
        Triple(settings, recentIds, persistedPicks)
    }.distinctUntilChanged()

    private val ytmArtistArtFlow: kotlinx.coroutines.flow.Flow<Map<String, String>> = ytMusicController.uiState
        .map { state ->
            buildMap {
                state.library.artists.forEach { artist ->
                    val url = artist.bestThumbnailUrl?.takeIf { it.isNotBlank() } ?: return@forEach
                    val key = artist.name.trim().lowercase()
                    if (key.isNotEmpty()) put(key, url)
                }
            }
        }
        .distinctUntilChanged()

    val libraryState: StateFlow<CadenceLibraryState> = combine(
        dataFlow,
        libraryMetaFlow,
        uiControlsFlow,
        externalSyncOverlayFlow,
        ytmArtistArtFlow
    ) { data, (settings, recentIds, persistedPicks), controls, (spSync, pxSync, subSync), ytmArtistArt ->
        val enrichedArtists = if (ytmArtistArt.isEmpty()) {
            data.artists
        } else {
            data.artists.map { artist ->
                val ytmUrl = ytmArtistArt[artist.name.trim().lowercase()]
                if (ytmUrl != null && ytmUrl != artist.artworkUrl) {
                    artist.copy(artworkUrl = ytmUrl)
                } else {
                    artist
                }
            }
        }
        val recentlyPlayed = recentIds.mapNotNull { data.tracksById[it] }
        val recentlyPlayedEntries = buildRecentlyPlayedEntries(
            recentTracks = recentlyPlayed,
            albums = data.albums,
            artists = enrichedArtists
        )
        val homeRandomPicks = resolveHomeRandomPicks(
            persisted = persistedPicks,
            tracks = data.tracks,
            albums = data.albums,
            artists = enrichedArtists
        )
        val effectiveSyncStatus = when {
            controls.syncStatus !is SyncStatus.Idle -> controls.syncStatus
            !data.isOffline && settings.spotifyEnabled && spSync.isSyncing -> {
                SyncStatus.Syncing(
                    label = spSync.label,
                    processed = spSync.processed,
                    total = spSync.total
                )
            }
            !data.isOffline && settings.plexEnabled && pxSync.isSyncing -> {
                SyncStatus.Syncing(
                    label = pxSync.label,
                    processed = pxSync.processed,
                    total = pxSync.total
                )
            }
            !data.isOffline && settings.subsonicEnabled && subSync.isSyncing -> {
                SyncStatus.Syncing(
                    label = subSync.label,
                    processed = subSync.processed,
                    total = subSync.total
                )
            }
            !pxSync.downloadStatusLabel.isNullOrBlank() -> {
                SyncStatus.Syncing(
                    label = pxSync.downloadStatusLabel,
                    processed = 0,
                    total = 0
                )
            }
            else -> controls.syncStatus
        }
        CadenceLibraryState(
            settings = settings,
            tracks = data.tracks,
            recentlyPlayedTracks = recentlyPlayed,
            recentlyPlayedEntries = recentlyPlayedEntries,
            homeRandomPicks = homeRandomPicks,
            homeStaticShelves = data.homeStaticShelves,
            albums = data.albums,
            artists = enrichedArtists,
            genres = data.genres,
            folders = data.folders,
            selectedTab = controls.tab,
            searchQuery = controls.query,
            isSearchActive = controls.searchActive,
            syncStatus = effectiveSyncStatus,
            hasLocalAudioPermission = controls.hasLocalAudioPermission,
            isOffline = data.isOffline
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CadenceLibraryState(
            hasLocalAudioPermission = LocalMusicScanner.hasAudioLibraryPermission(application)
        )
    )

    private var scanJob: Job? = null
    private var enrichJob: Job? = null
    private var hasAttemptedPlaybackRestore = false
    private var hasAppliedInitialDefaultTab = false

    init {
        playbackController.connect()
        observePlaybackPreferences()
        observeConnectivityRestore()
        observeAutomaticMetadataSync()
        observePlaybackDurationBackfill()
        observePlaybackPersistence()
        observeRecentlyPlayedTracking()
        observeLyricsForActiveTrack()
        observeAndScheduleHomeAutoRefresh()
        restoreLastPlaybackOnLaunch()
        autoScanIfReadyAndEmpty()
    }

    private fun observeAndScheduleHomeAutoRefresh() {
        viewModelScope.launch {
            while (isActive) {
                val persisted = preferences.readHomePicks()
                val now = System.currentTimeMillis()
                val needsImmediateRefresh = persisted.isEmpty || persisted.isStale(now, HOME_AUTO_REFRESH_INTERVAL_MS)
                if (needsImmediateRefresh) {
                    // Wait until at least one library source is hydrated before generating/saving Home picks
                    val readyState = libraryState.first {
                        it.tracks.isNotEmpty() || it.albums.isNotEmpty() || it.artists.isNotEmpty()
                    }
                    if (persisted.lastRefreshedAtMs == 0L) {
                        // On first-ever seed, allow a short settling window for disk caches to finish hydrating
                        delay(1_200L)
                    }
                    // Only run periodic refreshes when foregrounded (background refresh defers to next resume)
                    if (isForegroundActive || persisted.isEmpty) {
                        val latestState = libraryState.value.takeIf {
                            it.tracks.isNotEmpty() || it.albums.isNotEmpty() || it.artists.isNotEmpty()
                        } ?: readyState
                        refreshHomePicksAndStaleSources(
                            state = latestState,
                            forceReshuffle = false
                        )
                    }
                    delay(HOME_AUTO_REFRESH_INTERVAL_MS)
                } else {
                    val elapsedMs = (now - persisted.lastRefreshedAtMs).coerceAtLeast(0L)
                    val remainingMs = (HOME_AUTO_REFRESH_INTERVAL_MS - elapsedMs)
                        .coerceIn(60_000L, HOME_AUTO_REFRESH_INTERVAL_MS)
                    delay(remainingMs)
                }
            }
        }
    }

    fun checkTwoHourAutoRefresh() {
        viewModelScope.launch {
            val persisted = preferences.readHomePicks()
            val now = System.currentTimeMillis()
            if (!persisted.isEmpty && !persisted.isStale(now, HOME_AUTO_REFRESH_INTERVAL_MS)) {
                return@launch
            }
            val currentState = libraryState.value
            if (currentState.tracks.isEmpty() && currentState.albums.isEmpty() && currentState.artists.isEmpty()) {
                return@launch
            }
            refreshHomePicksAndStaleSources(state = currentState, forceReshuffle = false)
        }
    }

    fun reshuffleHomePicks() {
        viewModelScope.launch {
            val currentState = libraryState.value
            if (currentState.tracks.isEmpty() && currentState.albums.isEmpty() && currentState.artists.isEmpty()) {
                return@launch
            }
            refreshHomePicksAndStaleSources(state = currentState, forceReshuffle = true)
        }
    }

    private suspend fun refreshHomePicksAndStaleSources(
        state: CadenceLibraryState,
        forceReshuffle: Boolean
    ) {
        val persisted = preferences.readHomePicks()
        val now = System.currentTimeMillis()
        if (!forceReshuffle && !persisted.isEmpty && !persisted.isStale(now, HOME_AUTO_REFRESH_INTERVAL_MS)) {
            return
        }
        val nextSeed = if (persisted.lastRefreshedAtMs == 0L && !forceReshuffle) {
            persisted.shuffleSeed.coerceAtLeast(1)
        } else {
            (persisted.shuffleSeed + 1).coerceAtLeast(1)
        }
        val fresh = withContext(Dispatchers.Default) {
            buildHomeRandomPicks(
                tracks = state.tracks,
                albums = state.albums,
                artists = state.artists,
                shuffleSeed = nextSeed
            )
        }
        preferences.saveHomePicks(
            PersistedHomePicks(
                randomAlbumKeys = fresh.randomAlbums.map { it.key },
                randomArtistNames = fresh.randomArtists.map { it.name },
                rediscoverTrackIds = fresh.rediscoverTracks.map { it.fileId },
                lastRefreshedAtMs = now,
                shuffleSeed = nextSeed
            )
        )
        if (!forceReshuffle && isOnlineFlow.value) {
            val settings = state.settings
            if (settings.spotifyEnabled && spotifyController.uiState.value.session.isAuthenticated) {
                spotifyController.refreshIfStale(HOME_AUTO_REFRESH_INTERVAL_MS)
            }
            if (settings.ytMusicEnabled && !settings.spotifyEnabled) {
                if (!ytMusicController.uiState.value.homeFeed.hasLoaded) {
                    ytMusicController.loadHome()
                }
                if (ytMusicController.uiState.value.session.isAuthenticated &&
                    !ytMusicController.uiState.value.library.hasLoaded
                ) {
                    ytMusicController.loadLibrary()
                }
            }
            if (settings.plexEnabled && plexController.uiState.value.session.isConnected) {
                plexController.checkServerReachability(syncIfEmpty = true)
            }
            if (settings.subsonicEnabled && subsonicController.uiState.value.session.isConnected) {
                subsonicController.syncIfStale(HOME_AUTO_REFRESH_INTERVAL_MS)
            }
        }
    }

    private fun observeRecentlyPlayedTracking() {
        viewModelScope.launch {
            var lastRecordedId: String? = null
            playbackState
                .map { it.currentTrack?.fileId to it.isPlaying }
                .distinctUntilChanged()
                .collect { (fileId, isPlaying) ->
                    if (!fileId.isNullOrBlank() && isPlaying && fileId != lastRecordedId) {
                        lastRecordedId = fileId
                        preferences.recordRecentlyPlayed(fileId)
                    }
                }
        }
    }

    @Volatile
    private var pendingLyricsTrack: TrackEntity? = null

    private fun observeLyricsForActiveTrack() {
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b -> a?.fileId == b?.fileId }
                .collect { track ->
                    if (track == null) {
                        pendingLyricsTrack = null
                        loadLyricsForTrack(null, forceRefresh = false)
                    } else if (!isForegroundActive) {
                        // Defer network lyrics lookups while screen is off / app is backgrounded
                        pendingLyricsTrack = track
                        lyricsJob?.cancel()
                    } else {
                        pendingLyricsTrack = null
                        loadLyricsForTrack(track, forceRefresh = false)
                    }
                }
        }
    }

    fun retryLoadLyrics() {
        pendingLyricsTrack = null
        loadLyricsForTrack(playbackState.value.currentTrack, forceRefresh = true)
    }

    private fun loadLyricsForTrack(track: TrackEntity?, forceRefresh: Boolean) {
        lyricsJob?.cancel()
        if (track == null) {
            _lyricsState.value = LyricsUiState()
            return
        }
        lyricsJob = viewModelScope.launch {
            _lyricsState.value = LyricsUiState(
                trackFileId = track.fileId,
                isLoading = true
            )
            val resolved = runCatching {
                lyricsRepository.getLyrics(track, forceRefresh = forceRefresh)
            }.getOrNull()
            _lyricsState.value = LyricsUiState(
                trackFileId = track.fileId,
                isLoading = false,
                lyrics = resolved,
                errorMessage = if (resolved == null) "No lyrics found for \"${track.title}\"" else null
            )
        }
    }

    private fun observeConnectivityRestore() {
        viewModelScope.launch {
            var previousNet = networkStateFlow.value
            var hasSeenFirst = false
            networkStateFlow.collect { net ->
                if (!hasSeenFirst) {
                    hasSeenFirst = true
                    previousNet = net
                    if (!net.isOnline) {
                        plexController.markServerUnreachable()
                    }
                    return@collect
                }
                val networkSwitched = net.networkHandle != previousNet.networkHandle ||
                    net.transportMask != previousNet.transportMask
                if (!net.isOnline) {
                    // Immediately update library on loss of connectivity
                    plexController.markServerUnreachable()
                } else if (!previousNet.isOnline || networkSwitched) {
                    val settings = repository.settings.first()
                    if (!previousNet.isOnline) {
                        if (settings.spotifyEnabled && spotifyController.uiState.value.session.isAuthenticated) {
                            spotifyController.syncUnifiedLibrary(force = false)
                            val home = spotifyController.uiState.value.homeFeed
                            if (!home.hasLoaded || home.isEmpty) {
                                spotifyController.loadHomeFeed(force = false)
                            }
                        }
                        if (settings.subsonicEnabled &&
                            subsonicController.uiState.value.session.isConnected &&
                            subsonicController.subsonicTracks.value.isEmpty()
                        ) {
                            subsonicController.syncLibrary(force = false)
                        }
                    }
                    // Immediately re-verify Plex server reachability on reconnect OR transport switch (e.g. Wi-Fi <-> Cellular/VPN)
                    if (settings.plexEnabled && plexController.uiState.value.session.isConnected) {
                        plexController.checkServerReachability(syncIfEmpty = true, evictPool = true)
                        if (isForegroundActive) {
                            plexController.setForegroundReachabilityMonitoring(true)
                        }
                    }
                    // Recover YouTube Music WebView playback and retry library load if incomplete
                    if (settings.ytMusicEnabled) {
                        ytMusicController.onNetworkChanged(isOnline = true)
                    }
                }
                previousNet = net
            }
        }
    }

    @Volatile
    private var isForegroundActive: Boolean = false

    fun setForegroundActive(active: Boolean) {
        if (isForegroundActive == active) return
        isForegroundActive = active
        playbackController.setForegroundActive(active)
        spotifyController.setForegroundActive(active)
        ytMusicController.setForegroundActive(active)
        if (active) {
            // Load any lyrics that were deferred while playing with screen off
            val pending = pendingLyricsTrack
            if (pending != null && pending.fileId == playbackState.value.currentTrack?.fileId) {
                pendingLyricsTrack = null
                loadLyricsForTrack(pending, forceRefresh = false)
            }
            if (!isOnlineFlow.value) {
                plexController.markServerUnreachable()
                plexController.setForegroundReachabilityMonitoring(false)
            } else {
                plexController.setForegroundReachabilityMonitoring(true)
            }
        } else {
            plexController.setForegroundReachabilityMonitoring(false)
        }
    }

    private fun observePlaybackPreferences() {
        viewModelScope.launch {
            var lastSettings: CadenceSettings? = null
            repository.settings.collect { settings ->
                if (!hasAppliedInitialDefaultTab) {
                    hasAppliedInitialDefaultTab = true
                    _selectedTab.value = resolveLibraryTab(
                        preferred = settings.defaultLibraryTab,
                        playlistsAvailable = settings.spotifyEnabled
                    )
                }
                val prev = lastSettings
                lastSettings = settings
                if (prev == null || prev.interfaceMode != settings.interfaceMode) {
                    AudioVisualizerBridge.setVisualizerModeEnabled(
                        settings.interfaceMode == AppInterfaceMode.WINDOWS_MEDIA_PLAYER
                    )
                }
                if (prev == null || prev.gaplessPlaybackEnabled != settings.gaplessPlaybackEnabled) {
                    playbackController.setGaplessPlaybackEnabled(settings.gaplessPlaybackEnabled)
                    spotifyController.setGaplessPlaybackEnabled(settings.gaplessPlaybackEnabled)
                }
                if (prev == null || prev.plexPreloadNextCount != settings.plexPreloadNextCount) {
                    playbackController.setPlexPreloadNextCount(settings.plexPreloadNextCount)
                }
                if (prev == null || prev.spotifyAudioQuality != settings.spotifyAudioQuality) {
                    spotifyController.setAudioQuality(settings.spotifyAudioQuality)
                }
                if (prev == null || prev.plexAudioQuality != settings.plexAudioQuality) {
                    plexController.setAudioQuality(settings.plexAudioQuality)
                }
                if (prev == null || prev.plexStreamCacheLimit != settings.plexStreamCacheLimit) {
                    plexController.setStreamCacheLimit(settings.plexStreamCacheLimit)
                }
                if (prev == null || prev.plexOfflineFolderUri != settings.plexOfflineFolderUri) {
                    plexController.setCustomOfflineFolderUri(settings.plexOfflineFolderUri, migrateExisting = false)
                }
                if (prev == null || prev.plexSaveOfflineLocally != settings.plexSaveOfflineLocally) {
                    plexController.setSaveOfflineLocally(settings.plexSaveOfflineLocally, migrateExisting = false)
                }
                if (prev == null || prev.subsonicAudioQuality != settings.subsonicAudioQuality) {
                    subsonicController.setAudioQuality(settings.subsonicAudioQuality)
                }
            }
        }
        viewModelScope.launch {
            combine(
                repository.settings.map { it.spotifyEnabled }.distinctUntilChanged(),
                spotifyController.uiState.map { it.session.isAuthenticated to it.isLoadingLibrary }.distinctUntilChanged(),
                isOnlineFlow
            ) { spotifyEnabled, (isAuth, isLoadingLib), isOnline ->
                val spotifyActive = isOnline && spotifyEnabled && isAuth
                spotifyActive to isLoadingLib
            }.distinctUntilChanged().collect { (spotifyActive, isLoadingLib) ->
                if (!spotifyActive && _selectedTab.value == LibraryTab.PLAYLISTS) {
                    _selectedTab.value = LibraryTab.HOME
                }
                if (!spotifyActive) {
                    if (spotifyController.uiState.value.catalogSearchQuery.isNotBlank()) {
                        spotifyController.clearCatalogSearch()
                    }
                } else {
                    if (!isLoadingLib &&
                        !spotifyController.uiState.value.homeFeed.hasLoaded &&
                        !spotifyController.uiState.value.homeFeed.isLoading
                    ) {
                        spotifyController.loadHomeFeed(force = false)
                    }
                }
            }
        }
    }

    private fun resolveLibraryTab(
        preferred: DefaultLibraryTab,
        playlistsAvailable: Boolean
    ): LibraryTab = when (preferred) {
        DefaultLibraryTab.HOME -> LibraryTab.HOME
        DefaultLibraryTab.ARTISTS -> LibraryTab.ARTISTS
        DefaultLibraryTab.ALBUMS -> LibraryTab.ALBUMS
        DefaultLibraryTab.SONGS -> LibraryTab.SONGS
        DefaultLibraryTab.GENRES -> LibraryTab.GENRES
        DefaultLibraryTab.FAVORITES -> LibraryTab.FAVORITES
        DefaultLibraryTab.PLAYLISTS -> if (playlistsAvailable) LibraryTab.PLAYLISTS else LibraryTab.HOME
    }

    private fun restoreLastPlaybackOnLaunch() {
        viewModelScope.launch {
            if (hasAttemptedPlaybackRestore) return@launch
            hasAttemptedPlaybackRestore = true
            val snapshot = preferences.readLastPlayback()
            val allTracks = database.cadenceDao().getTracksSnapshot()
            if (allTracks.isEmpty()) return@launch
            val byId = allTracks.associateBy { it.fileId }
            playbackController.syncLiveSessionIfPresent(byId)

            val savedTrackId = snapshot.trackFileId ?: return@launch
            val savedTrack = byId[savedTrackId] ?: return@launch
            val restoredQueue = snapshot.queueFileIds
                .mapNotNull { byId[it] }
                .ifEmpty { listOf(savedTrack) }
                .let { list -> if (list.any { it.fileId == savedTrackId }) list else listOf(savedTrack) + list }
            val startIndex = restoredQueue.indexOfFirst { it.fileId == savedTrackId }.coerceAtLeast(0)

            playbackController.restorePreparedTrack(
                tracks = restoredQueue,
                startIndex = startIndex,
                positionMs = snapshot.positionMs,
                shuffle = snapshot.shuffleEnabled,
                repeatMode = snapshot.repeatMode,
                libraryTracksById = byId
            )
        }
    }

    private fun observePlaybackPersistence() {
        viewModelScope.launch {
            var lastSavedTrackId: String? = null
            var lastSavedQueueSize = -1
            var lastSavedBucket = -1L
            var lastSavedPlaying: Boolean? = null
            var lastSavedShuffle: Boolean? = null
            var lastSavedRepeat: com.example.data.repository.RepeatMode? = null

            playbackController.state.collect { pState ->
                val active = pState.currentTrack ?: return@collect
                val posMs = pState.positionMs.coerceAtLeast(0L)
                // Persist position at most every 30s while playing (pause, track switch, ON_PAUSE/ON_STOP/onTaskRemoved save immediately)
                val posBucket = posMs / 30_000L

                val trackOrQueueChanged = active.fileId != lastSavedTrackId ||
                    pState.queue.size != lastSavedQueueSize ||
                    pState.shuffleEnabled != lastSavedShuffle ||
                    pState.repeatMode != lastSavedRepeat
                val pausedOrBucketChanged = (lastSavedPlaying == true && !pState.isPlaying) ||
                    posBucket != lastSavedBucket

                if (trackOrQueueChanged) {
                    lastSavedTrackId = active.fileId
                    lastSavedQueueSize = pState.queue.size
                    lastSavedBucket = posBucket
                    lastSavedPlaying = pState.isPlaying
                    lastSavedShuffle = pState.shuffleEnabled
                    lastSavedRepeat = pState.repeatMode
                    preferences.saveLastPlayback(
                        trackFileId = active.fileId,
                        queueFileIds = pState.queue.map { it.fileId },
                        positionMs = posMs,
                        shuffleEnabled = pState.shuffleEnabled,
                        repeatMode = pState.repeatMode
                    )
                } else if (pausedOrBucketChanged) {
                    lastSavedBucket = posBucket
                    lastSavedPlaying = pState.isPlaying
                    preferences.saveLastPlaybackPosition(
                        trackFileId = active.fileId,
                        positionMs = posMs
                    )
                } else {
                    lastSavedPlaying = pState.isPlaying
                }
            }
        }
    }

    fun persistPlaybackSnapshotNow() {
        val pState = playbackController.state.value
        val active = pState.currentTrack ?: return
        val livePosMs = playbackController.captureLivePositionMs()
        val queueIds = pState.queue.map { it.fileId }.ifEmpty { listOf(active.fileId) }
        val shuffle = pState.shuffleEnabled
        val repeat = pState.repeatMode
        viewModelScope.launch {
            preferences.saveLastPlayback(
                trackFileId = active.fileId,
                queueFileIds = queueIds,
                positionMs = livePosMs,
                shuffleEnabled = shuffle,
                repeatMode = repeat
            )
        }
    }

    private fun autoScanIfReadyAndEmpty() {
        viewModelScope.launch {
            refreshLocalPermissionState()
            val settings = repository.settings.first()
            val canReadLocal = _hasLocalAudioPermission.value || settings.localTreeUris.isNotEmpty()
            if (canReadLocal && database.cadenceDao().getTracksSnapshot().isEmpty()) {
                startLocalLibraryScan()
            }
        }
    }

    private fun observeAutomaticMetadataSync() {
        viewModelScope.launch {
            repository.allTracks.collect { tracks ->
                // Keep the currently playing track fresh as background artwork/metadata arrives
                val activeTrack = playbackController.state.value.currentTrack
                if (activeTrack != null) {
                    val refreshed = tracks.firstOrNull { it.fileId == activeTrack.fileId }
                    if (refreshed != null && refreshed != activeTrack) {
                        playbackController.updateTrackMetadata(refreshed)
                    }
                }

                val hasPendingMetadata = tracks.any {
                    !it.tagsEnriched || it.metadataVersion < TrackEntity.CURRENT_METADATA_VERSION
                }
                if (hasPendingMetadata && scanJob?.isActive != true && enrichJob?.isActive != true) {
                    launchLocalMetadataEnrichment()
                }
            }
        }
    }

    private fun observePlaybackDurationBackfill() {
        viewModelScope.launch {
            playbackController.state
                .map { Triple(it.currentTrack?.fileId, it.currentTrack?.durationMs ?: 0L, it.durationMs) }
                .distinctUntilChanged()
                .collect { (fileId, trackDurationMs, playerDurationMs) ->
                    if (!fileId.isNullOrBlank() && playerDurationMs > 0L && trackDurationMs <= 0L) {
                        repository.updateTrackDurationIfMissing(fileId, playerDurationMs)
                    }
                }
        }
    }

    override fun onCleared() {
        val pState = playbackController.state.value
        val active = pState.currentTrack
        if (active != null) {
            val livePos = playbackController.captureLivePositionMs()
            val queueIds = pState.queue.map { it.fileId }.ifEmpty { listOf(active.fileId) }
            val prefs = preferences
            val shuffle = pState.shuffleEnabled
            val repeat = pState.repeatMode
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                runCatching {
                    prefs.saveLastPlayback(
                        trackFileId = active.fileId,
                        queueFileIds = queueIds,
                        positionMs = livePos,
                        shuffleEnabled = shuffle,
                        repeatMode = repeat
                    )
                }
            }
        }
        plexController.setForegroundReachabilityMonitoring(false)
        spotifyController.release()
        ytMusicController.release()
        playbackController.release()
        super.onCleared()
    }

    fun refreshLocalPermissionState() {
        _hasLocalAudioPermission.value = LocalMusicScanner.hasAudioLibraryPermission(getApplication())
    }

    fun onLocalAudioPermissionResult(granted: Boolean) {
        _hasLocalAudioPermission.value = granted
        if (granted) {
            startLocalLibraryScan()
        } else {
            _events.tryEmit(
                UiEvent.ShowMessage("Audio permission denied. You can still add folders with the folder picker.")
            )
        }
    }

    fun addLocalFolderTreeUri(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                getApplication<Application>().contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            preferences.addLocalTreeUri(treeUri.toString())
            val updated = repository.settings.first()
            _syncStatus.value = SyncStatus.Syncing("Scanning added folder…")
            repository.refreshLocalFolders(updated.localTreeUris)
            // Automatically select the newly added folder so Selected Folders mode includes it
            val rootFolderId = "saf_tree::$treeUri"
            repository.toggleFolderSelection(rootFolderId, true)
            startLocalLibraryScan()
        }
    }

    fun removeLocalFolderTreeUri(treeUri: String) {
        viewModelScope.launch {
            preferences.removeLocalTreeUri(treeUri)
            val updated = repository.settings.first()
            repository.refreshLocalFolders(updated.localTreeUris)
            startLocalLibraryScan()
        }
    }

    fun setInterfaceMode(mode: AppInterfaceMode) {
        viewModelScope.launch {
            preferences.setInterfaceMode(mode)
        }
    }

    fun setIpodUiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setIpodUiEnabled(enabled)
        }
    }

    fun toggleTheme(currentlyDark: Boolean) {
        viewModelScope.launch {
            preferences.setDarkThemeOverride(!currentlyDark)
        }
    }

    fun cycleDarkThemeMode(currentOverride: Boolean?) {
        val next: Boolean? = when (currentOverride) {
            null -> false  // Device -> Light
            false -> true  // Light -> Dark
            true -> null   // Dark -> Device
        }
        viewModelScope.launch {
            preferences.setDarkThemeMode(next)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setDynamicColorEnabled(enabled)
        }
    }

    fun setIpodChassisColor(color: IpodChassisColor) {
        viewModelScope.launch {
            preferences.setIpodChassisColor(color)
        }
    }

    fun setZuneAccentColor(color: ZuneAccentColor) {
        viewModelScope.launch {
            preferences.setZuneAccentColor(color)
        }
    }

    fun setWmpAeroColor(color: WmpAeroColor) {
        viewModelScope.launch {
            preferences.setWmpAeroColor(color)
        }
    }

    fun setWmpVisualizer(preset: WmpVisualizerPreset) {
        viewModelScope.launch {
            preferences.setWmpVisualizer(preset)
        }
    }

    fun selectLibraryTab(tab: LibraryTab) {
        _selectedTab.value = tab
        if (tab == LibraryTab.HOME && isSpotifyActive()) {
            spotifyController.loadHomeFeed(force = false)
        }
    }

    fun isSpotifyActive(): Boolean =
        !libraryState.value.isOffline &&
            libraryState.value.settings.spotifyEnabled &&
            spotifyState.value.session.isAuthenticated

    fun setSearchActive(active: Boolean) {
        _isSearchActive.value = active
        if (!active) {
            _searchQuery.value = ""
            spotifyController.clearCatalogSearch()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        if (isSpotifyActive()) {
            spotifyController.searchCatalog(query)
        } else {
            spotifyController.clearCatalogSearch()
        }
    }

    fun searchSpotifyCatalog(query: String) {
        if (isSpotifyActive()) {
            spotifyController.searchCatalog(query)
        } else {
            spotifyController.clearCatalogSearch()
        }
    }

    fun playSpotifyCatalogTracks(
        tracks: List<SpotifyTrackItem>,
        startIndex: Int = 0,
        shuffle: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        _activeSource.value = ActivePlaybackSource.SPOTIFY
        if (playbackController.state.value.isPlaying) {
            playbackController.togglePlayPause()
        }
        spotifyController.playCatalogTracks(tracks, startIndex, shuffle)
    }

    fun setScanMode(mode: ScanMode) {
        viewModelScope.launch {
            preferences.setScanMode(mode)
        }
    }

    fun setAlbumSortOrder(order: AlbumSortOrder) {
        viewModelScope.launch {
            preferences.setAlbumSortOrder(order)
        }
    }

    fun setDefaultLibraryTab(tab: DefaultLibraryTab) {
        viewModelScope.launch {
            preferences.setDefaultLibraryTab(tab)
            _selectedTab.value = resolveLibraryTab(
                preferred = tab,
                playlistsAvailable = isSpotifyActive()
            )
        }
    }

    fun setLocalMusicEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLocalMusicEnabled(enabled)
            val current = playbackController.state.value.currentTrack
            if (!enabled &&
                _activeSource.value == ActivePlaybackSource.LOCAL &&
                playbackController.state.value.isPlaying &&
                current?.isPlexTrack != true &&
                current?.isSubsonicTrack != true
            ) {
                playbackController.togglePlayPause()
            }
        }
    }

    fun setSpotifyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSpotifyEnabled(enabled)
            if (enabled) {
                val current = playbackController.state.value.currentTrack
                if (_activeSource.value == ActivePlaybackSource.LOCAL &&
                    playbackController.state.value.isPlaying &&
                    current?.isYtMusicTrack == true
                ) {
                    playbackController.togglePlayPause()
                }
                if (!spotifyController.uiState.value.session.isAuthenticated) {
                    spotifyController.setSetupGuideVisible(true)
                } else if (spotifyController.spotifyTracks.value.isEmpty()) {
                    spotifyController.syncUnifiedLibrary()
                }
            } else {
                spotifyController.pauseIfPlaying()
            }
        }
    }

    fun setYtMusicEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setYtMusicEnabled(enabled)
            if (enabled) {
                spotifyController.pauseIfPlaying()
                if (!ytMusicController.uiState.value.homeFeed.hasLoaded) {
                    ytMusicController.loadHome()
                }
                if (ytMusicController.uiState.value.session.isAuthenticated &&
                    !ytMusicController.uiState.value.library.hasLoaded
                ) {
                    ytMusicController.loadLibrary()
                }
            } else {
                val current = playbackController.state.value.currentTrack
                if (_activeSource.value == ActivePlaybackSource.LOCAL &&
                    playbackController.state.value.isPlaying &&
                    current?.isYtMusicTrack == true
                ) {
                    playbackController.togglePlayPause()
                }
            }
        }
    }

    fun setSubsonicEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSubsonicEnabled(enabled)
            if (enabled) {
                if (!subsonicController.uiState.value.session.isConnected) {
                    subsonicController.setLoginSheetVisible(true)
                } else if (subsonicController.subsonicTracks.value.isEmpty()) {
                    subsonicController.syncLibrary(force = false)
                }
            } else {
                val current = playbackController.state.value.currentTrack
                if (_activeSource.value == ActivePlaybackSource.LOCAL &&
                    playbackController.state.value.isPlaying &&
                    current?.isSubsonicTrack == true
                ) {
                    playbackController.togglePlayPause()
                }
            }
        }
    }

    fun setSubsonicAudioQuality(quality: SubsonicAudioQuality) {
        subsonicController.setAudioQuality(quality)
        viewModelScope.launch {
            preferences.setSubsonicAudioQuality(quality)
        }
    }

    fun rescanSubsonicLibrary() {
        if (libraryState.value.isOffline) {
            _events.tryEmit(
                UiEvent.ShowMessage("Device is offline. Connect to the internet to rescan your Subsonic library.")
            )
            return
        }
        if (!subsonicController.uiState.value.session.isConnected) {
            _events.tryEmit(
                UiEvent.ShowMessage("Connect to a Subsonic or Navidrome server first.")
            )
            return
        }
        subsonicController.syncLibrary(force = true)
    }

    fun setPlexEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPlexEnabled(enabled)
            if (enabled) {
                if (!plexController.uiState.value.session.isConnected) {
                    plexController.setLoginSheetVisible(true)
                } else {
                    plexController.checkServerReachability(syncIfEmpty = true)
                }
            } else {
                val current = playbackController.state.value.currentTrack
                if (_activeSource.value == ActivePlaybackSource.LOCAL &&
                    playbackController.state.value.isPlaying &&
                    current?.isPlexTrack == true
                ) {
                    playbackController.togglePlayPause()
                }
            }
        }
    }

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        playbackController.setGaplessPlaybackEnabled(enabled)
        spotifyController.setGaplessPlaybackEnabled(enabled)
        viewModelScope.launch {
            preferences.setGaplessPlaybackEnabled(enabled)
        }
    }

    fun setSpotifyAudioQuality(quality: SpotifyAudioQuality) {
        spotifyController.setAudioQuality(quality)
        viewModelScope.launch {
            preferences.setSpotifyAudioQuality(quality)
        }
    }

    fun setPlexAudioQuality(quality: PlexAudioQuality) {
        plexController.setAudioQuality(quality)
        viewModelScope.launch {
            preferences.setPlexAudioQuality(quality)
        }
    }

    fun setPlexStreamCacheLimit(limit: PlexStreamCacheLimit) {
        plexController.setStreamCacheLimit(limit)
        viewModelScope.launch {
            preferences.setPlexStreamCacheLimit(limit)
        }
    }

    fun setPlexPreloadNextCount(count: Int) {
        val clamped = count.coerceIn(0, 3)
        playbackController.setPlexPreloadNextCount(clamped)
        viewModelScope.launch {
            preferences.setPlexPreloadNextCount(clamped)
        }
    }

    fun setPlexSaveOfflineLocally(enabled: Boolean) {
        plexController.setSaveOfflineLocally(enabled, migrateExisting = true)
        viewModelScope.launch {
            preferences.setPlexSaveOfflineLocally(enabled)
        }
    }

    fun setPlexOfflineFolderUri(treeUri: Uri) {
        viewModelScope.launch {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                getApplication<Application>().contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val uriString = treeUri.toString()
            preferences.setPlexOfflineFolderUri(uriString)
            preferences.setPlexSaveOfflineLocally(true)
            plexController.setCustomOfflineFolderUri(uriString, migrateExisting = true)
        }
    }

    fun clearPlexOfflineFolderUri() {
        viewModelScope.launch {
            preferences.setPlexOfflineFolderUri(null)
            plexController.setCustomOfflineFolderUri(null, migrateExisting = false)
            _events.tryEmit(
                UiEvent.ShowMessage("Offline download folder reset to Music/${com.example.plex.PlexDownloadManager.SHARED_MUSIC_FOLDER_NAME}")
            )
        }
    }

    fun checkPlexReachability() {
        if (!isOnlineFlow.value) {
            plexController.markServerUnreachable()
            return
        }
        val settings = libraryState.value.settings
        if (settings.plexEnabled && plexController.uiState.value.session.isConnected) {
            plexController.checkServerReachability(syncIfEmpty = true)
        }
    }

    fun clearPlexStreamCache() {
        plexController.clearStreamCache()
    }

    fun refreshPlexStreamCacheStats() {
        plexController.refreshStreamCacheStats()
    }

    fun removeOfflinePlexTrackById(fileId: String, title: String = "") {
        val resolvedTitle = title.ifBlank {
            plexController.uiState.value.offlineItems.firstOrNull { it.fileId == fileId }?.title ?: "Offline track"
        }
        plexController.removeTrackDownload(fileId, resolvedTitle)
    }

    fun removeOfflinePlexAlbum(albumName: String, trackFileIds: List<String>) {
        plexController.removeOfflineAlbum(albumName, trackFileIds)
    }

    fun clearAllPlexOfflineDownloads() {
        plexController.clearAllOfflineDownloads()
    }

    fun rescanPlexLibrary() {
        if (libraryState.value.isOffline) {
            _events.tryEmit(
                UiEvent.ShowMessage("Device is offline. Connect to the internet to rescan your Plex library.")
            )
            return
        }
        if (!plexController.uiState.value.session.isConnected) {
            _events.tryEmit(
                UiEvent.ShowMessage("Sign in to a Plex server first to rescan your Plex library.")
            )
            return
        }
        plexController.syncLibrary(force = true)
    }

    fun setPlexDownloadFormat(format: PlexDownloadFormat) {
        viewModelScope.launch {
            preferences.setPlexDownloadFormat(format)
        }
    }

    fun downloadPlexTrack(
        track: TrackEntity,
        quality: PlexAudioQuality = libraryState.value.settings.plexAudioQuality,
        format: PlexDownloadFormat = libraryState.value.settings.plexDownloadFormat
    ) {
        if (!track.isPlexTrack) return
        if (quality != PlexAudioQuality.ORIGINAL) {
            setPlexDownloadFormat(format)
        }
        plexController.downloadTrack(track.fileId, quality, format)
    }

    fun removePlexTrackDownload(track: TrackEntity) {
        if (!track.isPlexTrack) return
        plexController.removeTrackDownload(track.fileId, track.title)
    }

    fun downloadPlexAlbum(
        album: AlbumSummary,
        quality: PlexAudioQuality = libraryState.value.settings.plexAudioQuality,
        format: PlexDownloadFormat = libraryState.value.settings.plexDownloadFormat
    ) {
        if (quality != PlexAudioQuality.ORIGINAL) {
            setPlexDownloadFormat(format)
        }
        plexController.downloadAlbum(album.name, album.tracks, quality, format)
    }

    fun downloadPlexAlbums(
        albums: List<AlbumSummary>,
        quality: PlexAudioQuality = libraryState.value.settings.plexAudioQuality,
        format: PlexDownloadFormat = libraryState.value.settings.plexDownloadFormat
    ) {
        if (albums.isEmpty()) return
        if (quality != PlexAudioQuality.ORIGINAL) {
            setPlexDownloadFormat(format)
        }
        plexController.downloadAlbums(albums, quality, format)
    }

    fun cancelPlexDownloads() {
        plexController.cancelActiveDownloads()
    }

    fun removePlexAlbumDownloads(album: AlbumSummary) {
        plexController.removeAlbumDownloads(album.name, album.tracks)
    }

    fun downloadYtMusicTrack(track: TrackEntity) {
        ytMusicController.downloadTrack(track)
    }

    fun removeYtMusicTrackDownload(track: TrackEntity) {
        ytMusicController.removeTrackDownload(track)
    }

    fun downloadYtMusicAlbum(album: AlbumSummary) {
        ytMusicController.downloadAlbum(album.name, album.tracks)
    }

    fun removeYtMusicAlbumDownloads(album: AlbumSummary) {
        ytMusicController.removeAlbumDownloads(album.name, album.tracks)
    }

    fun toggleFolderSelection(folderId: String, selected: Boolean) {
        viewModelScope.launch {
            repository.toggleFolderSelection(folderId, selected)
        }
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val selected = tracks.getOrNull(startIndex) ?: tracks.first()
        viewModelScope.launch {
            preferences.recordRecentlyPlayed(selected.fileId)
        }
        if (selected.isSpotifyTrack) {
            _activeSource.value = ActivePlaybackSource.SPOTIFY
            ytMusicController.pauseWebIfPlaying()
            if (playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
            spotifyController.playSpotifyTracks(tracks, startIndex, shuffle)
        } else if (selected.isYtMusicTrack) {
            _activeSource.value = ActivePlaybackSource.LOCAL
            spotifyController.pauseIfPlaying()
            ytMusicController.playTrackEntities(tracks, startIndex, shuffle)
        } else {
            _activeSource.value = ActivePlaybackSource.LOCAL
            spotifyController.pauseIfPlaying()
            ytMusicController.pauseWebIfPlaying()
            val localOnly = tracks.filterNot { it.isSpotifyTrack || it.isYtMusicTrack }
            val mappedIdx = localOnly.indexOfFirst { it.fileId == selected.fileId }.coerceAtLeast(0)
            playbackController.playTracks(localOnly, mappedIdx, shuffle)
        }
    }

    fun togglePlayPause() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.togglePlayPause()
            ActivePlaybackSource.YTMUSIC_WEB -> ytMusicController.toggleWebPlayPause()
            ActivePlaybackSource.LOCAL -> playbackController.togglePlayPause()
        }
    }

    fun skipPrevious() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.skipPrevious()
            ActivePlaybackSource.YTMUSIC_WEB -> {
                if (ytMusicController.captureWebPositionMs() > 3_000L) {
                    ytMusicController.seekWebTo(0L)
                } else if (!ytMusicController.skipPrevious()) {
                    ytMusicController.seekWebTo(0L)
                }
            }
            ActivePlaybackSource.LOCAL -> {
                val active = playbackController.state.value.currentTrack
                if (active?.isYtMusicTrack == true) {
                    if (playbackController.captureLivePositionMs() > 3_000L) {
                        playbackController.seekTo(0L)
                    } else if (!ytMusicController.skipPrevious()) {
                        playbackController.seekTo(0L)
                    }
                } else {
                    playbackController.skipPrevious()
                }
            }
        }
    }

    fun skipNext() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.skipNext()
            ActivePlaybackSource.YTMUSIC_WEB -> ytMusicController.skipNext()
            ActivePlaybackSource.LOCAL -> {
                val active = playbackController.state.value.currentTrack
                if (active?.isYtMusicTrack == true) {
                    if (!ytMusicController.skipNext()) {
                        playbackController.skipNext()
                    }
                } else {
                    playbackController.skipNext()
                }
            }
        }
    }

    fun seekTo(positionMs: Long) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.seekTo(positionMs)
            ActivePlaybackSource.YTMUSIC_WEB -> ytMusicController.seekWebTo(positionMs)
            ActivePlaybackSource.LOCAL -> playbackController.seekTo(positionMs)
        }
    }

    fun toggleShuffle() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.toggleShuffle()
            ActivePlaybackSource.YTMUSIC_WEB -> Unit
            ActivePlaybackSource.LOCAL -> playbackController.toggleShuffle()
        }
    }

    fun cycleRepeatMode() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.cycleRepeatMode()
            ActivePlaybackSource.YTMUSIC_WEB -> Unit
            ActivePlaybackSource.LOCAL -> playbackController.cycleRepeatMode()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.jumpToQueueIndex(index)
            ActivePlaybackSource.YTMUSIC_WEB -> ytMusicController.jumpToQueueIndex(index)
            ActivePlaybackSource.LOCAL -> {
                if (playbackController.state.value.currentTrack?.isYtMusicTrack == true) {
                    if (!ytMusicController.jumpToQueueIndex(index)) {
                        playbackController.jumpToQueueIndex(index)
                    }
                } else {
                    playbackController.jumpToQueueIndex(index)
                }
            }
        }
    }

    fun removeFromQueue(index: Int) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.removeFromQueue(index)
            ActivePlaybackSource.YTMUSIC_WEB -> ytMusicController.removeFromQueue(index)
            ActivePlaybackSource.LOCAL -> {
                if (playbackController.state.value.currentTrack?.isYtMusicTrack == true) {
                    if (!ytMusicController.removeFromQueue(index)) {
                        playbackController.removeFromQueue(index)
                    }
                } else {
                    playbackController.removeFromQueue(index)
                }
            }
        }
    }

    fun playNextInQueue(track: TrackEntity) {
        if (track.isSpotifyTrack) {
            _activeSource.value = ActivePlaybackSource.SPOTIFY
            spotifyController.playNextInQueue(track)
        } else {
            _activeSource.value = ActivePlaybackSource.LOCAL
            playbackController.playNextInQueue(track)
        }
    }

    fun appendToQueue(track: TrackEntity) {
        if (track.isSpotifyTrack) {
            _activeSource.value = ActivePlaybackSource.SPOTIFY
            spotifyController.appendToQueue(track)
        } else {
            _activeSource.value = ActivePlaybackSource.LOCAL
            playbackController.appendToQueue(track)
        }
    }

    fun refreshOutputDevice() {
        playbackController.refreshOutputDevice()
    }

    fun toggleFavorite(track: TrackEntity) {
        if (track.isSpotifyTrack) {
            spotifyController.toggleLibrarySaved(
                uri = track.fileId,
                label = track.title,
                currentlyFavorited = track.isFavorite
            )
            return
        }
        if (track.isPlexTrack) {
            val next = !track.isFavorite
            plexController.toggleFavorite(track)
            playbackController.updateTrackMetadata(track.copy(isFavorite = next))
            return
        }
        if (track.isSubsonicTrack) {
            val next = !track.isFavorite
            subsonicController.toggleStar(track)
            playbackController.updateTrackMetadata(track.copy(isFavorite = next))
            return
        }
        if (track.isYtMusicTrack) {
            val next = !track.isFavorite
            ytMusicController.toggleLikeTrack(track)
            playbackController.updateTrackMetadata(track.copy(isFavorite = next))
            return
        }
        viewModelScope.launch {
            val next = !track.isFavorite
            repository.toggleTrackFavorite(track.fileId, next)
            playbackController.updateTrackMetadata(track.copy(isFavorite = next))
        }
    }

    fun refreshFolders() {
        viewModelScope.launch {
            val settings = repository.settings.first()
            _syncStatus.value = SyncStatus.Syncing("Scanning local folders…")
            try {
                repository.refreshLocalFolders(settings.localTreeUris)
                _syncStatus.value = SyncStatus.Idle
            } catch (e: Exception) {
                _syncStatus.value = SyncStatus.Error(e.localizedMessage ?: "Failed to scan local folders.")
            }
        }
    }

    fun startLocalLibraryScan(
        overrideMode: ScanMode? = null,
        navigateToLibraryAfter: Boolean = false
    ) {
        scanJob?.cancel()
        enrichJob?.cancel()
        scanJob = viewModelScope.launch {
            refreshLocalPermissionState()
            val settings = repository.settings.first()
            if (settings.spotifyEnabled && spotifyController.uiState.value.session.isAuthenticated) {
                spotifyController.syncUnifiedLibrary(force = true)
            }
            if (settings.plexEnabled && plexController.uiState.value.session.isConnected) {
                plexController.syncLibrary(force = true)
            }
            if (settings.subsonicEnabled && subsonicController.uiState.value.session.isConnected) {
                subsonicController.syncLibrary(force = true)
            }
            if (!settings.localMusicEnabled) {
                _syncStatus.value = SyncStatus.Idle
                return@launch
            }
            val mode = overrideMode ?: settings.scanMode
            if (overrideMode != null) {
                preferences.setScanMode(overrideMode)
            }
            val canReadLocal = _hasLocalAudioPermission.value || settings.localTreeUris.isNotEmpty()
            if (!canReadLocal) {
                _syncStatus.value = SyncStatus.Idle
                _events.tryEmit(
                    UiEvent.ShowMessage("Grant audio permission or add a local music folder to scan.")
                )
                return@launch
            }

            val selectedIds = database.cadenceDao()
                .getFoldersSnapshot()
                .filter { it.isSelected }
                .map { it.folderId }
                .toSet()

            _syncStatus.value = SyncStatus.Syncing("Scanning local storage…")
            try {
                val count = repository.scanLocalLibrary(
                    scanMode = mode,
                    selectedFolderIds = selectedIds,
                    treeUris = settings.localTreeUris
                ) { update ->
                    _syncStatus.value = SyncStatus.Syncing(
                        label = update.phaseLabel,
                        processed = update.processed,
                        total = update.total,
                        isEnrichingHeaders = update.isEnrichingHeaders
                    )
                }
                preferences.setOnboardingCompleted(true)
                if (navigateToLibraryAfter) {
                    _events.tryEmit(UiEvent.NavigateToLibrary)
                }
                _events.tryEmit(
                    UiEvent.ShowMessage(
                        if (count > 0) "Indexed $count local audio files" else "No local audio files found in selected folders"
                    )
                )

                if (count > 0) {
                    launchLocalMetadataEnrichment()
                } else {
                    _syncStatus.value = SyncStatus.Idle
                }
            } catch (e: Exception) {
                _syncStatus.value = SyncStatus.Error(e.localizedMessage ?: "Local audio scan failed.")
            }
        }
    }

    fun launchLocalMetadataEnrichment(forceResync: Boolean = false) {
        enrichJob?.cancel()
        enrichJob = viewModelScope.launch {
            try {
                if (forceResync) {
                    val allLocal = database.cadenceDao().getTracksSnapshot()
                    if (allLocal.isNotEmpty()) {
                        database.cadenceDao().upsertTracks(allLocal.map { it.copy(tagsEnriched = false, metadataVersion = 0) })
                    }
                }
                repository.enrichLocalTracks { update ->
                    _syncStatus.value = SyncStatus.Syncing(
                        label = update.phaseLabel,
                        processed = update.processed,
                        total = update.total,
                        isEnrichingHeaders = true
                    )
                }
                _syncStatus.value = SyncStatus.Idle
            } catch (e: Exception) {
                _syncStatus.value = SyncStatus.Error(e.localizedMessage ?: "Local metadata scan interrupted.")
            }
        }
    }

    fun completeOnboardingWithoutScan() {
        viewModelScope.launch {
            preferences.setOnboardingCompleted(true)
            _events.tryEmit(UiEvent.NavigateToLibrary)
        }
    }

    private data class UiControls(
        val tab: LibraryTab,
        val query: String,
        val searchActive: Boolean,
        val syncStatus: SyncStatus,
        val hasLocalAudioPermission: Boolean
    )

    private data class ExternalSourcesSnapshot(
        val spotifyTracks: List<TrackEntity>,
        val spotifyAuthenticated: Boolean,
        val plexTracks: List<TrackEntity>,
        val plexAvailable: Boolean,
        val plexServerReachable: Boolean,
        val subsonicTracks: List<TrackEntity>,
        val subsonicConnected: Boolean,
        val ytMusicTracks: List<TrackEntity>
    )

    private fun normalizeMediaUriKey(uriStr: String): String? {
        if (uriStr.isBlank()) return null
        val lower = uriStr.trim().lowercase()
        if (lower.startsWith("content://media/") && lower.contains("/audio/media/")) {
            val id = lower.substringAfterLast('/').takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            if (id != null) return "mediastore_audio:$id"
        }
        return lower
    }

    private fun normalizeLibraryMatchText(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.lowercase()
            .replace("&", " and ")
            .replace(NON_ALNUM_REGEX, " ")
            .trim()
    }

    private fun isGenericAlbumName(normalizedAlbum: String): Boolean {
        return normalizedAlbum.isEmpty() ||
            normalizedAlbum == "unknown album" ||
            normalizedAlbum == "single" ||
            normalizedAlbum == "offline media"
    }

    private fun tracksRepresentSameSong(local: TrackEntity, plex: TrackEntity): Boolean {
        val localTitle = normalizeLibraryMatchText(local.title)
        val plexTitle = normalizeLibraryMatchText(plex.title)
        if (localTitle.isEmpty() || localTitle != plexTitle) return false

        val localArtists = setOf(
            normalizeLibraryMatchText(local.artist),
            normalizeLibraryMatchText(local.albumArtist)
        ).filter { it.isNotEmpty() }
        val plexArtists = setOf(
            normalizeLibraryMatchText(plex.artist),
            normalizeLibraryMatchText(plex.albumArtist)
        ).filter { it.isNotEmpty() }
        val artistMatches = localArtists.any { la ->
            plexArtists.any { pa -> la == pa || la.contains(pa) || pa.contains(la) }
        }
        if (!artistMatches) return false

        // Reject clearly different versions/remixes when both durations are known and differ by > 4s
        if (local.durationMs > 0L && plex.durationMs > 0L) {
            if (kotlin.math.abs(local.durationMs - plex.durationMs) > 4_000L) {
                return false
            }
        }

        val localAlbum = normalizeLibraryMatchText(local.album)
        val plexAlbum = normalizeLibraryMatchText(plex.album)
        if (localAlbum == plexAlbum) return true
        if (localAlbum.isNotEmpty() && plexAlbum.isNotEmpty() &&
            (localAlbum.contains(plexAlbum) || plexAlbum.contains(localAlbum))
        ) {
            return true
        }
        // If one side has a generic/missing album tag, accept match when durations closely align
        if ((isGenericAlbumName(localAlbum) || isGenericAlbumName(plexAlbum)) &&
            local.durationMs > 0L &&
            plex.durationMs > 0L &&
            kotlin.math.abs(local.durationMs - plex.durationMs) <= 2_500L
        ) {
            return true
        }
        return false
    }

    private data class ExternalSyncInfo(
        val isSyncing: Boolean,
        val label: String,
        val processed: Int,
        val total: Int
    )

    private data class PlexSyncInfo(
        val isSyncing: Boolean,
        val label: String,
        val processed: Int,
        val total: Int,
        val downloadStatusLabel: String?
    )

    private data class LibraryDataSettings(
        val localMusicEnabled: Boolean,
        val spotifyEnabled: Boolean,
        val ytMusicEnabled: Boolean,
        val plexEnabled: Boolean,
        val subsonicEnabled: Boolean,
        val albumSortOrder: AlbumSortOrder
    )

    private data class DataSnapshot(
        val tracks: List<TrackEntity>,
        val tracksById: Map<String, TrackEntity>,
        val albums: List<AlbumSummary>,
        val artists: List<ArtistSummary>,
        val genres: List<GenreSummary>,
        val homeStaticShelves: HomeStaticShelves,
        val folders: List<LocalFolderEntity>,
        val isOffline: Boolean
    )

    companion object {
        private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    }
}

/**
 * Process-wide singleton Coil [ImageLoader] so recreating [MainActivity] / [CadenceViewModel]
 * in the same process never opens a duplicate DiskCache journal on `artwork_cache`.
 */
private object CadenceImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: android.content.Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: buildLoader(context.applicationContext).also { instance = it }
        }
    }

    private fun buildLoader(appContext: android.content.Context): ImageLoader {
        return ImageLoader.Builder(appContext)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, "artwork_cache"))
                    .maxSizeBytes(100L * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .allowHardware(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}
