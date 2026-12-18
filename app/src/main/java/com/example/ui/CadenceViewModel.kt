package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.ImageLoader
import com.example.data.local.AppInterfaceMode
import com.example.data.local.CadenceDatabase
import com.example.data.local.CadencePreferences
import com.example.data.local.CadenceSettings
import com.example.data.local.IpodChassisColor
import com.example.data.local.LocalFolderEntity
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
import com.example.data.repository.ScanMode
import com.example.data.repository.SyncStatus
import com.example.playback.PlaybackController
import com.example.playback.PlaybackUiState
import com.example.spotify.SpotifyController
import com.example.spotify.SpotifyTrackItem
import com.example.spotify.SpotifyUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiEvent {
    data object NavigateToLibrary : UiEvent
    data class ShowMessage(val message: String) : UiEvent
}

data class CadenceLibraryState(
    val settings: CadenceSettings = CadenceSettings(),
    val tracks: List<TrackEntity> = emptyList(),
    val albums: List<AlbumSummary> = emptyList(),
    val artists: List<ArtistSummary> = emptyList(),
    val genres: List<GenreSummary> = emptyList(),
    val folders: List<LocalFolderEntity> = emptyList(),
    val selectedTab: LibraryTab = LibraryTab.ALBUMS,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.Idle,
    val hasLocalAudioPermission: Boolean = false
)

class CadenceViewModel(application: Application) : AndroidViewModel(application) {

    private val database = CadenceDatabase.getInstance(application)
    private val preferences = CadencePreferences(application)
    private val repository = CadenceRepository(
        dao = database.cadenceDao(),
        preferences = preferences,
        localScanner = LocalMusicScanner(application, database.cadenceDao())
    )
    val playbackController = PlaybackController(application, viewModelScope)

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(application)
            .crossfade(true)
            .build()
    }

    private val _selectedTab = MutableStateFlow(LibraryTab.ALBUMS)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    private val _hasLocalAudioPermission = MutableStateFlow(
        LocalMusicScanner.hasAudioLibraryPermission(application)
    )

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private enum class ActivePlaybackSource { LOCAL, SPOTIFY }

    private val _activeSource = MutableStateFlow(ActivePlaybackSource.LOCAL)

    val spotifyController = SpotifyController(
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

    val playbackState: StateFlow<PlaybackUiState> = combine(
        _activeSource,
        playbackController.state,
        spotifyController.unifiedPlaybackState
    ) { source, localState, spotifyPbState ->
        when (source) {
            ActivePlaybackSource.SPOTIFY -> {
                if (spotifyPbState.currentTrack != null || spotifyPbState.isBuffering || !spotifyPbState.playbackError.isNullOrBlank()) {
                    spotifyPbState
                } else {
                    localState
                }
            }
            ActivePlaybackSource.LOCAL -> localState
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = playbackController.state.value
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
    }

    private val dataFlow = combine(
        repository.settings,
        repository.allTracks,
        repository.allFolders,
        spotifyController.spotifyTracks,
        spotifyController.uiState
    ) { settings, localTracks, folders, spotifyTracks, spState ->
        val effectiveLocal = if (settings.localMusicEnabled) localTracks else emptyList()
        val effectiveSpotify = if (settings.spotifyEnabled && spState.session.isAuthenticated) {
            spotifyTracks
        } else {
            emptyList()
        }
        val mergedTracks = effectiveLocal + effectiveSpotify
        val albumAndArtistTracks = mergedTracks.filter { it.isIncludedInAlbumsAndArtists }
        DataSnapshot(
            settings = settings,
            tracks = mergedTracks,
            albums = CadenceRepository.buildAlbums(albumAndArtistTracks),
            artists = CadenceRepository.buildArtists(albumAndArtistTracks),
            genres = CadenceRepository.buildGenres(mergedTracks),
            folders = folders
        )
    }.flowOn(Dispatchers.Default)

    val libraryState: StateFlow<CadenceLibraryState> = combine(
        dataFlow,
        uiControlsFlow,
        spotifyController.uiState
    ) { data, controls, spState ->
        val effectiveSyncStatus = if (controls.syncStatus is SyncStatus.Idle &&
            data.settings.spotifyEnabled &&
            spState.isLoadingLibrary
        ) {
            SyncStatus.Syncing(
                label = spState.syncProgressLabel ?: "Syncing Spotify library…",
                processed = spState.syncProcessed,
                total = spState.syncTotal
            )
        } else {
            controls.syncStatus
        }
        CadenceLibraryState(
            settings = data.settings,
            tracks = data.tracks,
            albums = data.albums,
            artists = data.artists,
            genres = data.genres,
            folders = data.folders,
            selectedTab = controls.tab,
            searchQuery = controls.query,
            isSearchActive = controls.searchActive,
            syncStatus = effectiveSyncStatus,
            hasLocalAudioPermission = controls.hasLocalAudioPermission
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CadenceLibraryState(
            hasLocalAudioPermission = LocalMusicScanner.hasAudioLibraryPermission(application)
        )
    )

    private var scanJob: Job? = null
    private var enrichJob: Job? = null
    private var hasAttemptedPlaybackRestore = false

    init {
        playbackController.connect()
        observePlaybackPreferences()
        observeAutomaticMetadataSync()
        observePlaybackDurationBackfill()
        observePlaybackPersistence()
        restoreLastPlaybackOnLaunch()
        autoScanIfReadyAndEmpty()
    }

    private fun observePlaybackPreferences() {
        viewModelScope.launch {
            repository.settings.collect { settings ->
                playbackController.setGaplessPlaybackEnabled(settings.gaplessPlaybackEnabled)
                spotifyController.setGaplessPlaybackEnabled(settings.gaplessPlaybackEnabled)
                spotifyController.setAudioQuality(settings.spotifyAudioQuality)
            }
        }
        viewModelScope.launch {
            combine(
                repository.settings,
                spotifyController.uiState
            ) { settings, spState ->
                settings.spotifyEnabled && spState.session.isAuthenticated
            }.collect { spotifyActive ->
                if (!spotifyActive) {
                    if (_selectedTab.value == LibraryTab.HOME || _selectedTab.value == LibraryTab.PLAYLISTS) {
                        _selectedTab.value = LibraryTab.ALBUMS
                    }
                    if (spotifyController.uiState.value.catalogSearchQuery.isNotBlank()) {
                        spotifyController.clearCatalogSearch()
                    }
                } else if (!spotifyController.uiState.value.homeFeed.hasLoaded &&
                    !spotifyController.uiState.value.homeFeed.isLoading
                ) {
                    spotifyController.loadHomeFeed(force = false)
                }
            }
        }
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
                val posBucket = posMs / 3_000L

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
            playbackController.state.collect { pState ->
                val active = pState.currentTrack
                if (active != null && pState.durationMs > 0L && active.durationMs <= 0L) {
                    repository.updateTrackDurationIfMissing(active.fileId, pState.durationMs)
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
            kotlinx.coroutines.runBlocking {
                runCatching {
                    preferences.saveLastPlayback(
                        trackFileId = active.fileId,
                        queueFileIds = queueIds,
                        positionMs = livePos,
                        shuffleEnabled = pState.shuffleEnabled,
                        repeatMode = pState.repeatMode
                    )
                }
            }
        }
        spotifyController.release()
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
        libraryState.value.settings.spotifyEnabled && spotifyState.value.session.isAuthenticated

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

    fun setLocalMusicEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setLocalMusicEnabled(enabled)
            if (!enabled && _activeSource.value == ActivePlaybackSource.LOCAL && playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
        }
    }

    fun setSpotifyEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSpotifyEnabled(enabled)
            if (enabled) {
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

    fun toggleFolderSelection(folderId: String, selected: Boolean) {
        viewModelScope.launch {
            repository.toggleFolderSelection(folderId, selected)
        }
    }

    fun playTracks(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val selected = tracks.getOrNull(startIndex) ?: tracks.first()
        if (selected.isSpotifyTrack) {
            _activeSource.value = ActivePlaybackSource.SPOTIFY
            if (playbackController.state.value.isPlaying) {
                playbackController.togglePlayPause()
            }
            spotifyController.playSpotifyTracks(tracks, startIndex, shuffle)
        } else {
            _activeSource.value = ActivePlaybackSource.LOCAL
            spotifyController.pauseIfPlaying()
            val localOnly = tracks.filterNot { it.isSpotifyTrack }
            val mappedIdx = localOnly.indexOfFirst { it.fileId == selected.fileId }.coerceAtLeast(0)
            playbackController.playTracks(localOnly, mappedIdx, shuffle)
        }
    }

    fun togglePlayPause() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.togglePlayPause()
            ActivePlaybackSource.LOCAL -> playbackController.togglePlayPause()
        }
    }

    fun skipPrevious() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.skipPrevious()
            ActivePlaybackSource.LOCAL -> playbackController.skipPrevious()
        }
    }

    fun skipNext() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.skipNext()
            ActivePlaybackSource.LOCAL -> playbackController.skipNext()
        }
    }

    fun seekTo(positionMs: Long) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.seekTo(positionMs)
            ActivePlaybackSource.LOCAL -> playbackController.seekTo(positionMs)
        }
    }

    fun toggleShuffle() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.toggleShuffle()
            ActivePlaybackSource.LOCAL -> playbackController.toggleShuffle()
        }
    }

    fun cycleRepeatMode() {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.cycleRepeatMode()
            ActivePlaybackSource.LOCAL -> playbackController.cycleRepeatMode()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.jumpToQueueIndex(index)
            ActivePlaybackSource.LOCAL -> playbackController.jumpToQueueIndex(index)
        }
    }

    fun removeFromQueue(index: Int) {
        when (_activeSource.value) {
            ActivePlaybackSource.SPOTIFY -> spotifyController.removeFromQueue(index)
            ActivePlaybackSource.LOCAL -> playbackController.removeFromQueue(index)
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

    private data class DataSnapshot(
        val settings: CadenceSettings,
        val tracks: List<TrackEntity>,
        val albums: List<AlbumSummary>,
        val artists: List<ArtistSummary>,
        val genres: List<GenreSummary>,
        val folders: List<LocalFolderEntity>
    )
}
