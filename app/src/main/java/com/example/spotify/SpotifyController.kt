package com.example.spotify

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.example.data.local.HOME_AUTO_REFRESH_INTERVAL_MS
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.repository.RepeatMode
import com.example.playback.PlaybackUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates Spotify PKCE authentication, complete paginated Spotify library sync
 * (Liked Songs, Saved Albums + inline/extra tracks, Followed Artists, and all Playlists),
 * Spotify Liked Songs favorite toggling, persistent local caching, and strictly in-app
 * Web Playback SDK audio playback across all 4 UI modes.
 */
class SpotifyController(
    context: Context,
    private val scope: CoroutineScope,
    private val onNotify: (String) -> Unit,
    private val onBeforeSpotifyPlayback: () -> Unit,
    private val onLoginSuccess: () -> Unit = {}
) {
    val authManager = SpotifyAuthManager(context.applicationContext)
    val apiClient = SpotifyApiClient(authManager)
    val sdkController = SpotifyWebSdkController()
    private val libraryCache = SpotifyLibraryCache(context.applicationContext)

    private val _uiState = MutableStateFlow(SpotifyUiState())
    val uiState: StateFlow<SpotifyUiState> = _uiState.asStateFlow()

    private val _spotifyTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
    val spotifyTracks: StateFlow<List<TrackEntity>> = _spotifyTracks.asStateFlow()

    private val _unifiedPlaybackState = MutableStateFlow(
        PlaybackUiState(outputDeviceName = "Gonk Music (Spotify)")
    )
    val unifiedPlaybackState: StateFlow<PlaybackUiState> = _unifiedPlaybackState.asStateFlow()

    private var positionTickerJob: Job? = null
    private var librarySyncJob: Job? = null
    private var interTrackGapJob: Job? = null
    private var catalogSearchJob: Job? = null
    private var homeFeedJob: Job? = null
    private var detailLoadJob: Job? = null
    private var homeFeedRequestSeq: Long = 0L
    private var lastHomeFeedRefreshedMs: Long = 0L
    private var artistDetailRequestSeq: Long = 0L
    private var albumDetailRequestSeq: Long = 0L
    private var hasLoadedInitialData = false
    private var activeQueue: List<TrackEntity> = emptyList()
    private var activeIndex: Int = -1
    private var hasTransferredToInAppDevice: Boolean = false

    @Volatile
    private var gaplessPlaybackEnabled: Boolean = true

    @Volatile
    private var preferredAudioQuality: SpotifyAudioQuality = SpotifyAudioQuality.AUTOMATIC

    private var lastReportedTrackUri: String? = null
    private var lastManualActionMs: Long = 0L

    private val _isForegroundActive = MutableStateFlow(true)
    private var lastBackgroundedElapsedMs: Long = 0L

    fun setForegroundActive(active: Boolean) {
        if (_isForegroundActive.value == active) return
        if (!active) {
            lastBackgroundedElapsedMs = SystemClock.elapsedRealtime()
        } else if (lastBackgroundedElapsedMs > 0L) {
            val elapsed = (SystemClock.elapsedRealtime() - lastBackgroundedElapsedMs).coerceAtLeast(0L)
            lastBackgroundedElapsedMs = 0L
            val pb = _unifiedPlaybackState.value
            if (pb.isPlaying && pb.durationMs > 0L && elapsed > 0L) {
                val nextPos = (pb.positionMs + elapsed).coerceAtMost(pb.durationMs)
                _unifiedPlaybackState.update { it.copy(positionMs = nextPos) }
            }
        }
        _isForegroundActive.value = active
        sdkController.setWebViewActive(active || _unifiedPlaybackState.value.isPlaying)
    }

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        if (gaplessPlaybackEnabled == enabled) return
        gaplessPlaybackEnabled = enabled
        if (enabled) {
            interTrackGapJob?.cancel()
            interTrackGapJob = null
        }
    }

    fun setAudioQuality(quality: SpotifyAudioQuality) {
        if (preferredAudioQuality == quality) return
        preferredAudioQuality = quality
        sdkController.setAudioQualityPreference(quality.name)
    }

    // Raw catalog collected during unified sync so toggling favorites updates TrackEntity reactively
    private val rawCatalogTracks = LinkedHashMap<String, SpotifyTrackItem>()
    private val savedAlbumTrackUris = HashSet<String>()
    private val savedAlbumIds = HashSet<String>()
    private val albumYearsById = HashMap<String, Int>()
    private val artistGenresByName = HashMap<String, String>()

    init {
        observeSession()
        observeOAuthCallbacks()
        observePlaybackTickerLifecycle()
    }

    private fun observeSession() {
        scope.launch {
            authManager.sessionFlow.collect { session ->
                val wasAuthed = _uiState.value.session.isAuthenticated
                _uiState.update { current ->
                    current.copy(
                        session = session,
                        playback = if (!session.isAuthenticated) {
                            SpotifyPlaybackState()
                        } else if (current.playback.sdkState == SpotifySdkConnectionState.IDLE) {
                            current.playback.copy(sdkState = SpotifySdkConnectionState.INITIALIZING)
                        } else {
                            current.playback
                        }
                    )
                }
                if (session.isAuthenticated && (!wasAuthed || !hasLoadedInitialData)) {
                    hasLoadedInitialData = true
                    loadInitialSpotifyData()
                } else if (!session.isAuthenticated) {
                    hasLoadedInitialData = false
                    hasTransferredToInAppDevice = false
                    rawCatalogTracks.clear()
                    savedAlbumTrackUris.clear()
                    savedAlbumIds.clear()
                    albumYearsById.clear()
                    artistGenresByName.clear()
                    activeQueue = emptyList()
                    activeIndex = -1
                    _spotifyTracks.value = emptyList()
                    _unifiedPlaybackState.value = PlaybackUiState(outputDeviceName = "Gonk Music (Spotify)")
                }
            }
        }
    }

    private fun observeOAuthCallbacks() {
        scope.launch {
            SpotifyOAuthCallbackBus.callbacks.collect { uri ->
                SpotifyOAuthCallbackBus.clearReplay()
                handleOAuthCallbackUri(uri)
            }
        }
    }

    private fun observePlaybackTickerLifecycle() {
        scope.launch {
            combine(
                _isForegroundActive,
                _unifiedPlaybackState.map { it.isPlaying }.distinctUntilChanged()
            ) { foreground, playing ->
                foreground to playing
            }.distinctUntilChanged().collect { (foreground, playing) ->
                sdkController.setWebViewActive(foreground || playing)
                if (foreground && playing) {
                    if (positionTickerJob?.isActive != true) {
                        positionTickerJob = scope.launch {
                            while (isActive) {
                                delay(500L)
                                val pb = _unifiedPlaybackState.value
                                if (!pb.isPlaying) break
                                if (pb.durationMs > 0L) {
                                    val nextPos = (pb.positionMs + 500L).coerceAtMost(pb.durationMs)
                                    if (nextPos != pb.positionMs) {
                                        _unifiedPlaybackState.update { u -> u.copy(positionMs = nextPos) }
                                    }
                                }
                            }
                            positionTickerJob = null
                        }
                    }
                } else {
                    positionTickerJob?.cancel()
                    positionTickerJob = null
                }
            }
        }
    }

    fun saveClientId(clientId: String) {
        scope.launch {
            authManager.saveClientId(clientId)
                .onSuccess {
                    _uiState.update { it.copy(authError = null) }
                    onNotify("Spotify Client ID saved.")
                }
                .onFailure { err ->
                    _uiState.update { it.copy(authError = err.message) }
                }
        }
    }

    fun startLogin(clientIdOverride: String? = null, onLaunchBrowser: (Uri) -> Unit) {
        scope.launch {
            _uiState.update { it.copy(isAuthenticating = true, authError = null) }
            authManager.buildAuthorizationUri(clientIdOverride)
                .onSuccess { uri ->
                    _uiState.update { it.copy(isAuthenticating = false) }
                    onLaunchBrowser(uri)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            authError = err.message ?: "Could not start Spotify login."
                        )
                    }
                }
        }
    }

    fun handleManualCallbackUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(authError = "Paste the full redirect URL containing code and state.") }
            return
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
        if (parsed == null) {
            _uiState.update { it.copy(authError = "Invalid redirect URL format.") }
            return
        }
        handleOAuthCallbackUri(parsed)
    }

    fun handleOAuthCallbackUri(uri: Uri) {
        scope.launch {
            _uiState.update { it.copy(isAuthenticating = true, authError = null) }
            authManager.handleAuthCallback(uri)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            authError = null,
                            showSetupGuide = false
                        )
                    }
                    onLoginSuccess()
                    onNotify("Connected to Spotify!")
                    loadInitialSpotifyData()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            authError = err.message ?: "Spotify login failed."
                        )
                    }
                }
        }
    }

    fun setSetupGuideVisible(visible: Boolean) {
        _uiState.update { it.copy(showSetupGuide = visible, authError = null) }
    }

    fun signOut() {
        scope.launch {
            librarySyncJob?.cancel()
            catalogSearchJob?.cancel()
            homeFeedJob?.cancel()
            detailLoadJob?.cancel()
            sdkController.disconnect()
            authManager.signOut(keepClientId = true)
            libraryCache.clear()
            lastHomeFeedRefreshedMs = 0L
            hasTransferredToInAppDevice = false
            rawCatalogTracks.clear()
            savedAlbumTrackUris.clear()
            savedAlbumIds.clear()
            albumYearsById.clear()
            artistGenresByName.clear()
            activeQueue = emptyList()
            activeIndex = -1
            _spotifyTracks.value = emptyList()
            _unifiedPlaybackState.value = PlaybackUiState(outputDeviceName = "Gonk Music (Spotify)")
            _uiState.update {
                SpotifyUiState(
                    session = authManager.currentSession(),
                    showSetupGuide = false
                )
            }
            onNotify("Disconnected from Spotify.")
        }
    }

    fun provideAccessTokenForSdk(callback: (String) -> Unit) {
        scope.launch {
            authManager.getValidAccessToken(forceRefresh = false)
                .onSuccess { token -> callback(token) }
                .onFailure { err ->
                    _uiState.update { st ->
                        st.copy(
                            playback = st.playback.copy(
                                sdkState = SpotifySdkConnectionState.ERROR,
                                errorMessage = err.message ?: "Could not retrieve Spotify token."
                            )
                        )
                    }
                }
        }
    }

    fun onSdkEvent(event: SpotifySdkEvent) {
        when (event) {
            is SpotifySdkEvent.Ready -> {
                hasTransferredToInAppDevice = false
                sdkController.setAudioQualityPreference(preferredAudioQuality.name)
                _uiState.update { st ->
                    st.copy(
                        playback = st.playback.copy(
                            sdkState = SpotifySdkConnectionState.READY,
                            sdkDeviceId = event.deviceId,
                            activeDeviceId = event.deviceId,
                            activeDeviceName = "Gonk Music (In-App)",
                            errorMessage = null
                        )
                    )
                }
                _unifiedPlaybackState.update { it.copy(outputDeviceName = "Gonk Music (Spotify)", playbackError = null) }
            }

            is SpotifySdkEvent.NotReady -> {
                hasTransferredToInAppDevice = false
                _uiState.update { st ->
                    st.copy(
                        playback = st.playback.copy(
                            sdkState = SpotifySdkConnectionState.NOT_READY,
                            sdkDeviceId = null
                        )
                    )
                }
            }

            is SpotifySdkEvent.PlayerStateChanged -> {
                val previousUri = lastReportedTrackUri
                val nextUri = event.trackUri
                if (!nextUri.isNullOrBlank()) {
                    lastReportedTrackUri = nextUri
                }
                val isAutoAdvance = !previousUri.isNullOrBlank() &&
                    !nextUri.isNullOrBlank() &&
                    previousUri != nextUri &&
                    event.isPlaying &&
                    event.positionMs < 2_500L &&
                    (System.currentTimeMillis() - lastManualActionMs) > 1_500L

                if (isAutoAdvance && !gaplessPlaybackEnabled) {
                    interTrackGapJob?.cancel()
                    interTrackGapJob = scope.launch {
                        sdkController.pause()
                        delay(INTER_TRACK_GAP_MS)
                        sdkController.resume()
                    }
                }

                if (event.isPlaying) {
                    onBeforeSpotifyPlayback()
                }
                val matchedTrack = resolveTrackEntityFromSdkEvent(event)
                if (matchedTrack != null) {
                    val idxInQueue = activeQueue.indexOfFirst { it.fileId == matchedTrack.fileId }
                    if (idxInQueue >= 0) {
                        activeIndex = idxInQueue
                    } else if (activeQueue.isEmpty()) {
                        activeQueue = listOf(matchedTrack)
                        activeIndex = 0
                    }
                }

                _uiState.update { st ->
                    st.copy(
                        playback = st.playback.copy(
                            currentTrackUri = event.trackUri ?: st.playback.currentTrackUri,
                            currentTrackName = event.trackName ?: st.playback.currentTrackName,
                            currentArtistName = event.artistName ?: st.playback.currentArtistName,
                            currentAlbumName = event.albumName ?: st.playback.currentAlbumName,
                            currentAlbumArtUrl = event.albumArtUrl ?: st.playback.currentAlbumArtUrl,
                            isPlaying = event.isPlaying,
                            isBuffering = false,
                            positionMs = event.positionMs,
                            durationMs = event.durationMs,
                            volumePercent = event.volumePercent,
                            errorMessage = null
                        )
                    )
                }

                _unifiedPlaybackState.update { u ->
                    val resolvedTrack = matchedTrack ?: u.currentTrack
                    u.copy(
                        currentTrack = resolvedTrack,
                        queue = activeQueue,
                        currentIndex = activeIndex,
                        isPlaying = event.isPlaying,
                        isBuffering = false,
                        positionMs = event.positionMs,
                        durationMs = if (event.durationMs > 0L) event.durationMs else (resolvedTrack?.durationMs ?: u.durationMs),
                        playbackError = null
                    )
                }
            }

            is SpotifySdkEvent.Error -> {
                _uiState.update { st ->
                    st.copy(
                        playback = st.playback.copy(
                            sdkState = if (event.category == "autoplay_failed") st.playback.sdkState else SpotifySdkConnectionState.ERROR,
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = event.message
                        )
                    )
                }
                _unifiedPlaybackState.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        playbackError = event.message
                    )
                }
                if (event.category == "account_error" || event.category == "autoplay_failed") {
                    onNotify(event.message)
                }
            }
        }
    }

    fun dismissPlaybackError() {
        _uiState.update { st -> st.copy(playback = st.playback.copy(errorMessage = null)) }
        _unifiedPlaybackState.update { it.copy(playbackError = null) }
    }

    fun loadInitialSpotifyData() {
        scope.launch {
            // Hydrate cached full Spotify library immediately on launch so songs appear instantly
            val cached = libraryCache.load()
            if (cached.isNotEmpty() && _spotifyTracks.value.isEmpty()) {
                val cachedSavedMap = cached.associate { it.fileId to it.isFavorite }
                cached.forEach { entity ->
                    if (entity.folderId == TrackEntity.SPOTIFY_FOLDER_SAVED_ALBUM) {
                        savedAlbumTrackUris.add(entity.fileId)
                    }
                    rawCatalogTracks.putIfAbsent(
                        entity.fileId,
                        SpotifyTrackItem(
                            id = entity.fileId.substringAfterLast(':'),
                            uri = entity.fileId,
                            name = entity.title,
                            artists = entity.artist,
                            primaryArtistId = null,
                            albumId = null,
                            albumName = entity.album,
                            albumArtist = entity.albumArtist,
                            albumArtUrl = entity.artworkUrl,
                            releaseYear = entity.year,
                            durationMs = entity.durationMs,
                            trackNumber = entity.trackNumber ?: 0,
                            discNumber = entity.discNumber ?: 0
                        )
                    )
                }
                _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + cachedSavedMap) }
                _spotifyTracks.value = cached
            }

            // Hydrate cached Spotify Home feed immediately so switching to Home never refreshes on launch
            val cachedHomeFeed = libraryCache.loadHomeFeed()
            val homeFeedSyncedAt = libraryCache.lastHomeFeedSyncMs()
            if (cachedHomeFeed != null && !_uiState.value.homeFeed.hasLoaded) {
                lastHomeFeedRefreshedMs = homeFeedSyncedAt
                _uiState.update { st ->
                    st.copy(homeFeed = cachedHomeFeed)
                }
            }

            val now = System.currentTimeMillis()
            val lastLibrarySync = libraryCache.lastLibrarySyncMs()
            val hasFreshLibraryCache = cached.isNotEmpty() &&
                lastLibrarySync > 0L &&
                (now - lastLibrarySync) in 0L until HOME_AUTO_REFRESH_INTERVAL_MS

            if (!hasFreshLibraryCache || _uiState.value.session.userProduct.isBlank()) {
                apiClient.getCurrentUserProfile().onSuccess { profile ->
                    authManager.updateUserProfile(profile.displayName, profile.product)
                    if (!profile.product.equals("premium", ignoreCase = true)) {
                        _uiState.update { st ->
                            st.copy(
                                playback = st.playback.copy(
                                    errorMessage = "Connected as Spotify Free. Browsing works, while in-app playback requires Spotify Premium."
                                )
                            )
                        }
                    }
                }
            }

            if (!hasFreshLibraryCache) {
                syncUnifiedLibrary(force = false)
            }
        }
    }

    fun refreshIfStale(maxAgeMs: Long = HOME_AUTO_REFRESH_INTERVAL_MS) {
        if (!_uiState.value.session.isAuthenticated) return
        val now = System.currentTimeMillis()
        val lastLibSync = libraryCache.lastLibrarySyncMs()
        if (_spotifyTracks.value.isEmpty() || lastLibSync <= 0L || (now - lastLibSync) >= maxAgeMs) {
            syncUnifiedLibrary(force = false)
        }
        val lastHomeSync = maxOf(lastHomeFeedRefreshedMs, libraryCache.lastHomeFeedSyncMs())
        val homeFeed = _uiState.value.homeFeed
        if (!homeFeed.hasLoaded || homeFeed.isEmpty || lastHomeSync <= 0L || (now - lastHomeSync) >= maxAgeMs) {
            loadHomeFeed(force = true)
        }
    }

    /**
     * Full paginated sync of the user's entire Spotify library:
     * 1. ALL Saved Albums (GET /v1/me/albums, paginated) -> extracts inline tracks immediately and paginates >50-track albums;
     *    ONLY these tracks appear in Albums & Artists views.
     * 2. ALL Liked Songs (GET /v1/me/tracks, paginated to completion) -> marked as Favourites (appear in Songs & Favourites;
     *    do NOT create Albums/Artists entries unless their album is saved).
     * 3. ALL Followed Artists (GET /v1/me/following?type=artist, paginated) -> genre enrichment.
     * 4. ALL Playlists (GET /v1/me/playlists, paginated) -> paginates all items of every playlist (appear in Songs).
     *
     * Streams updates progressively to the UI and caches the completed library locally.
     */
    fun syncUnifiedLibrary(force: Boolean = false) {
        if (!_uiState.value.session.isAuthenticated) return
        if (!force && librarySyncJob?.isActive == true) return
        librarySyncJob?.cancel()
        librarySyncJob = scope.launch {
            _uiState.update {
                it.copy(
                    isLoadingLibrary = true,
                    syncProgressLabel = "Syncing Spotify library…",
                    syncProcessed = 0,
                    syncTotal = 0,
                    libraryError = null
                )
            }

            val freshCatalog = LinkedHashMap<String, SpotifyTrackItem>()
            val freshSavedAlbumTrackUris = HashSet<String>()
            val freshSavedAlbumIds = HashSet<String>()
            val likedSavedMap = HashMap<String, Boolean>()

            // Snapshot prior saved-album state so transient network/rate-limit/offline failures NEVER wipe Albums & Artists
            val previousSavedAlbums = _uiState.value.savedAlbums
            val previousSavedAlbumTrackUris = savedAlbumTrackUris.toSet()
            val previousSavedAlbumIds = savedAlbumIds.toSet()
            val previousSavedAlbumTracks = rawCatalogTracks.values.filter { track ->
                track.uri in previousSavedAlbumTrackUris ||
                    (track.albumId != null && track.albumId in previousSavedAlbumIds)
            }

            // 1. ALL Saved Albums + all of their tracks FIRST so Albums & Artists populate immediately
            val collectedAlbums = mutableListOf<SpotifyAlbumItem>()
            val albumSavedMap = HashMap<String, Boolean>()
            var nextAlbumsUrl: String? = null
            var albumsTotal = 0
            var albumPages = 0
            var savedAlbumsFetchSucceeded = false
            var savedAlbumsFetchComplete = false
            var savedAlbumsError: String? = null
            while (albumPages < MAX_PAGINATION_PAGES && isActive) {
                val res = apiClient.getSavedAlbums(nextUrl = nextAlbumsUrl, limit = 50)
                if (res.isFailure) {
                    if (albumPages == 0) {
                        savedAlbumsError = res.exceptionOrNull()?.message
                    }
                    break
                }
                val page = res.getOrThrow()
                if (albumPages == 0) {
                    savedAlbumsFetchSucceeded = true
                    albumsTotal = page.total
                }
                collectedAlbums.addAll(page.items)
                page.items.forEach { album ->
                    albumSavedMap[album.uri] = true
                    freshSavedAlbumIds.add(album.id)
                    album.releaseYear?.toIntOrNull()?.let { albumYearsById[album.id] = it }
                    album.inlineTracks.forEach { track ->
                        freshSavedAlbumTrackUris.add(track.uri)
                        freshCatalog[track.uri] = track
                    }
                }
                nextAlbumsUrl = page.nextUrl
                albumPages++

                _uiState.update { st ->
                    st.copy(
                        syncProgressLabel = "Syncing Spotify albums…",
                        syncProcessed = collectedAlbums.size,
                        syncTotal = albumsTotal.coerceAtLeast(collectedAlbums.size),
                        savedLibraryStatus = st.savedLibraryStatus + albumSavedMap
                    )
                }

                if (albumPages <= 3 || albumPages % 3 == 0 || nextAlbumsUrl == null) {
                    mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)
                }
                if (nextAlbumsUrl == null) {
                    savedAlbumsFetchComplete = true
                    break
                }
                if (albumPages > 4) delay(40L)
            }

            // Expand any saved albums that had >50 tracks or missing inline tracks
            val albumsNeedingMore = collectedAlbums.filter {
                it.inlineTracks.isEmpty() || !it.inlineTracksNextUrl.isNullOrBlank()
            }
            albumsNeedingMore.forEachIndexed { idx, album ->
                if (!isActive) return@forEachIndexed
                if (idx > 0) delay(45L)
                var nextTrackUrl = album.inlineTracksNextUrl
                var subPages = 0
                while (subPages < 20 && isActive) {
                    val page = apiClient.getAlbumTracksPage(album, nextUrl = nextTrackUrl, limit = 50).getOrNull() ?: break
                    page.items.forEach { track ->
                        freshSavedAlbumTrackUris.add(track.uri)
                        freshCatalog[track.uri] = track
                    }
                    nextTrackUrl = page.nextUrl
                    subPages++
                    if (nextTrackUrl == null) break
                }
                if ((idx + 1) % 3 == 0 || idx == albumsNeedingMore.lastIndex) {
                    mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)
                }
            }

            val reconciledSaved = reconcileSavedAlbumSets(
                previousAlbums = previousSavedAlbums,
                previousTrackUris = previousSavedAlbumTrackUris,
                previousAlbumIds = previousSavedAlbumIds,
                fetchedAlbums = collectedAlbums,
                fetchedTrackUris = freshSavedAlbumTrackUris,
                fetchedAlbumIds = freshSavedAlbumIds,
                fetchSucceeded = savedAlbumsFetchSucceeded,
                fetchComplete = savedAlbumsFetchComplete
            )
            if (!savedAlbumsFetchComplete) {
                previousSavedAlbumTracks.forEach { cachedTrack ->
                    freshCatalog.putIfAbsent(cachedTrack.uri, cachedTrack)
                }
            }
            freshSavedAlbumTrackUris.clear()
            freshSavedAlbumTrackUris.addAll(reconciledSaved.trackUris)
            freshSavedAlbumIds.clear()
            freshSavedAlbumIds.addAll(reconciledSaved.albumIds)

            _uiState.update { it.copy(savedAlbums = reconciledSaved.albums) }
            savedAlbumTrackUris.clear()
            savedAlbumTrackUris.addAll(reconciledSaved.trackUris)
            savedAlbumIds.clear()
            savedAlbumIds.addAll(reconciledSaved.albumIds)
            mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)

            // 2. ALL Liked Songs (paginated to completion)
            val collectedLiked = mutableListOf<SpotifyTrackItem>()
            var nextLikedUrl: String? = null
            var likedTotal = 0
            var likedPages = 0
            var likedSongsFetchSucceeded = false
            var likedSongsFetchComplete = false
            while (likedPages < MAX_PAGINATION_PAGES && isActive) {
                val res = apiClient.getLikedSongs(nextUrl = nextLikedUrl, limit = 50)
                if (res.isFailure) break
                val page = res.getOrThrow()
                if (likedPages == 0) {
                    likedSongsFetchSucceeded = true
                    likedTotal = page.total
                }
                collectedLiked.addAll(page.items)
                page.items.forEach { track ->
                    // Preserve canonical Saved Album metadata if this track is already in a saved album
                    freshCatalog.putIfAbsent(track.uri, track)
                    likedSavedMap[track.uri] = true
                }
                nextLikedUrl = page.nextUrl
                likedPages++

                _uiState.update { st ->
                    st.copy(
                        syncProgressLabel = "Syncing Spotify liked songs…",
                        syncProcessed = collectedLiked.size,
                        syncTotal = likedTotal.coerceAtLeast(collectedLiked.size),
                        likedSongsTotal = likedTotal
                    )
                }

                // Stream songs progressively into all 4 UIs as pages arrive
                if (likedPages <= 4 || likedPages % 3 == 0 || nextLikedUrl == null) {
                    mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)
                }
                if (nextLikedUrl == null) {
                    likedSongsFetchComplete = true
                    break
                }
                if (likedPages > 6) delay(40L)
            }

            if (likedSongsFetchSucceeded) {
                _uiState.update { st ->
                    val mergedLiked = if (likedSongsFetchComplete) {
                        collectedLiked.distinctBy { it.uri }
                    } else {
                        (collectedLiked + st.likedSongs).distinctBy { it.uri }
                    }
                    st.copy(
                        likedSongs = mergedLiked,
                        likedSongsNextUrl = null,
                        likedSongsTotal = likedTotal.coerceAtLeast(mergedLiked.size),
                        savedLibraryStatus = st.savedLibraryStatus + likedSavedMap
                    )
                }
            }

            // 3. ALL Followed Artists (for genre metadata)
            val collectedArtists = mutableListOf<SpotifyArtistItem>()
            var nextArtistsUrl: String? = null
            var artistPages = 0
            var followedArtistsFetchSucceeded = false
            while (artistPages < MAX_PAGINATION_PAGES && isActive) {
                val res = apiClient.getFollowedArtists(nextUrl = nextArtistsUrl, limit = 50)
                if (res.isFailure) break
                val page = res.getOrThrow()
                if (artistPages == 0) {
                    followedArtistsFetchSucceeded = true
                }
                collectedArtists.addAll(page.items)
                page.items.forEach { artist ->
                    val primaryGenre = artist.genres.firstOrNull()?.replaceFirstChar { it.uppercase() }
                    if (!primaryGenre.isNullOrBlank()) {
                        artistGenresByName[artist.name.lowercase()] = primaryGenre
                    }
                }
                nextArtistsUrl = page.nextUrl
                artistPages++
                if (nextArtistsUrl == null) break
            }
            if (followedArtistsFetchSucceeded) {
                _uiState.update { st ->
                    val followedMap = collectedArtists.associate { it.uri to true }
                    st.copy(
                        followedArtists = collectedArtists.distinctBy { a -> a.id },
                        savedLibraryStatus = st.savedLibraryStatus + followedMap
                    )
                }
            }

            // 4. ALL Playlists + ALL items in each playlist (paginated to completion)
            val collectedPlaylists = mutableListOf<SpotifyPlaylistItem>()
            var nextPlaylistsUrl: String? = null
            var playlistPages = 0
            var playlistsFetchSucceeded = false
            while (playlistPages < MAX_PAGINATION_PAGES && isActive) {
                val res = apiClient.getPlaylists(nextUrl = nextPlaylistsUrl, limit = 50)
                if (res.isFailure) break
                val page = res.getOrThrow()
                if (playlistPages == 0) {
                    playlistsFetchSucceeded = true
                }
                collectedPlaylists.addAll(page.items)
                nextPlaylistsUrl = page.nextUrl
                playlistPages++
                if (nextPlaylistsUrl == null) break
            }
            val uniquePlaylists = if (playlistsFetchSucceeded) {
                collectedPlaylists.distinctBy { it.id }
            } else {
                _uiState.value.playlists
            }
            if (playlistsFetchSucceeded) {
                _uiState.update { it.copy(playlists = uniquePlaylists) }
            }
            // Refresh personalized Home feed once followed artists, saved albums & playlists are synced,
            // without cancelling an already-running Home load.
            val currentHome = _uiState.value.homeFeed
            if (homeFeedJob?.isActive != true) {
                val shouldRefreshHome = !currentHome.hasLoaded ||
                    currentHome.isEmpty ||
                    (currentHome.quickPicks.size < 4 && uniquePlaylists.isNotEmpty()) ||
                    (currentHome.madeForYouPlaylists.isEmpty() && uniquePlaylists.isNotEmpty())
                if (shouldRefreshHome) {
                    loadHomeFeed(force = true)
                }
            }

            if (playlistsFetchSucceeded) {
                uniquePlaylists.forEachIndexed { idx, playlist ->
                    if (!isActive) return@forEachIndexed
                    _uiState.update { st ->
                        st.copy(
                            syncProgressLabel = "Syncing Spotify playlists…",
                            syncProcessed = idx + 1,
                            syncTotal = uniquePlaylists.size
                        )
                    }
                    var nextItemsUrl: String? = null
                    var itemPages = 0
                    while (itemPages < MAX_PLAYLIST_ITEM_PAGES && isActive) {
                        val page = apiClient.getPlaylistItemsPage(
                            playlistId = playlist.id,
                            nextUrl = nextItemsUrl,
                            limit = 100
                        ).getOrNull() ?: break
                        page.items.forEach { track ->
                            freshCatalog.putIfAbsent(track.uri, track)
                        }
                        nextItemsUrl = page.nextUrl
                        itemPages++
                        if (nextItemsUrl == null) break
                        delay(35L)
                    }
                    if ((idx + 1) % 3 == 0 || idx == uniquePlaylists.lastIndex) {
                        mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)
                    }
                }
            }

            // Replace catalog cleanly with the complete synced library & persist cache
            val anyEndpointSucceeded = savedAlbumsFetchSucceeded ||
                likedSongsFetchSucceeded ||
                followedArtistsFetchSucceeded ||
                playlistsFetchSucceeded
            if (freshCatalog.isNotEmpty() && anyEndpointSucceeded) {
                if (!savedAlbumsFetchComplete) {
                    previousSavedAlbumTracks.forEach { cachedTrack ->
                        freshCatalog.putIfAbsent(cachedTrack.uri, cachedTrack)
                    }
                }
                if (savedAlbumsFetchComplete && likedSongsFetchComplete && playlistsFetchSucceeded) {
                    rawCatalogTracks.clear()
                }
                rawCatalogTracks.putAll(freshCatalog)
                savedAlbumTrackUris.clear()
                savedAlbumTrackUris.addAll(freshSavedAlbumTrackUris)
                savedAlbumIds.clear()
                savedAlbumIds.addAll(freshSavedAlbumIds)
                _uiState.update { st ->
                    val nextSavedStatus = if (likedSongsFetchComplete) {
                        val authoritativeSaved = HashMap<String, Boolean>()
                        rawCatalogTracks.keys.forEach { uri ->
                            authoritativeSaved[uri] = likedSavedMap[uri] == true
                        }
                        st.savedLibraryStatus + albumSavedMap + authoritativeSaved
                    } else {
                        st.savedLibraryStatus + albumSavedMap + likedSavedMap
                    }
                    st.copy(savedLibraryStatus = nextSavedStatus)
                }
                rebuildUnifiedTrackEntities()
                libraryCache.save(_spotifyTracks.value)
            }

            _uiState.update {
                it.copy(
                    isLoadingLibrary = false,
                    syncProgressLabel = null,
                    syncProcessed = 0,
                    syncTotal = 0,
                    libraryError = if (!savedAlbumsFetchSucceeded && savedAlbumsError != null) {
                        savedAlbumsError
                    } else {
                        null
                    }
                )
            }
        }
    }

    private fun mergeAndEmitProgress(
        freshCatalog: LinkedHashMap<String, SpotifyTrackItem>,
        freshSavedAlbumTrackUris: Set<String>,
        freshSavedAlbumIds: Set<String>,
        likedSavedMap: Map<String, Boolean>
    ) {
        if (freshCatalog.isEmpty()) return
        rawCatalogTracks.putAll(freshCatalog)
        savedAlbumTrackUris.addAll(freshSavedAlbumTrackUris)
        savedAlbumIds.addAll(freshSavedAlbumIds)
        if (likedSavedMap.isNotEmpty()) {
            _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + likedSavedMap) }
        }
        rebuildUnifiedTrackEntities()
    }

    private fun rebuildUnifiedTrackEntities() {
        val savedStatus = _uiState.value.savedLibraryStatus
        val entities = rawCatalogTracks.values.map { track ->
            val inSavedAlbum = track.uri in savedAlbumTrackUris ||
                (track.albumId != null && track.albumId in savedAlbumIds)
            track.toUnifiedTrackEntity(
                isSaved = savedStatus[track.uri] == true,
                isFromSavedAlbum = inSavedAlbum,
                year = track.releaseYear ?: track.albumId?.let { albumYearsById[it] },
                genre = resolveGenreForArtists(track.albumArtist ?: track.artists)
            )
        }
        _spotifyTracks.value = entities

        // Keep active playback track & queue favorite flags synchronized across all 4 UIs
        val current = _unifiedPlaybackState.value.currentTrack
        if (current != null && current.isSpotifyTrack) {
            val updatedFavorite = savedStatus[current.fileId] == true
            val queueChanged = activeQueue.any { it.isSpotifyTrack && (savedStatus[it.fileId] == true) != it.isFavorite }
            if (updatedFavorite != current.isFavorite || queueChanged) {
                val updatedCurrent = current.copy(isFavorite = updatedFavorite)
                activeQueue = activeQueue.map { item ->
                    if (item.isSpotifyTrack) item.copy(isFavorite = savedStatus[item.fileId] == true) else item
                }
                _unifiedPlaybackState.update { u ->
                    u.copy(currentTrack = updatedCurrent, queue = activeQueue)
                }
            }
        }
    }

    private fun resolveGenreForArtists(artists: String): String {
        val primary = artists.substringBefore(",").trim().lowercase()
        return artistGenresByName[primary] ?: "Spotify"
    }

    /**
     * Likes or unlikes a Spotify track in the user's Spotify Liked Songs via the Spotify Web API
     * (with optimistic UI update and automatic rollback on error).
     */
    fun toggleLibrarySaved(uri: String, label: String, currentlyFavorited: Boolean? = null) {
        scope.launch {
            val currentlySaved = currentlyFavorited ?: (_uiState.value.savedLibraryStatus[uri] == true)
            val nextSaved = !currentlySaved

            // Optimistic immediate UI update across Library, Favorites, Now Playing, iPod, Zune, and WMP
            applySavedStatusLocally(uri, nextSaved)

            val result = if (nextSaved) {
                apiClient.saveToLibrary(uri)
            } else {
                apiClient.removeFromLibrary(uri)
            }
            result
                .onSuccess {
                    libraryCache.save(_spotifyTracks.value)
                    onNotify(
                        if (nextSaved) "Liked \"$label\" on Spotify"
                        else "Removed \"$label\" from Spotify Liked Songs"
                    )
                }
                .onFailure { err ->
                    // Revert optimistic toggle if Spotify API failed
                    applySavedStatusLocally(uri, currentlySaved)
                    onNotify(err.message ?: "Could not update Spotify Liked Songs.")
                }
        }
    }

    private fun applySavedStatusLocally(uri: String, isSaved: Boolean) {
        _uiState.update { st ->
            val updatedLiked = when {
                !uri.startsWith("spotify:track:") -> st.likedSongs
                !isSaved -> st.likedSongs.filterNot { it.uri == uri }
                st.likedSongs.any { it.uri == uri } -> st.likedSongs
                else -> {
                    val item = rawCatalogTracks[uri]
                    if (item != null) listOf(item) + st.likedSongs else st.likedSongs
                }
            }
            st.copy(
                likedSongs = updatedLiked,
                savedLibraryStatus = st.savedLibraryStatus + (uri to isSaved)
            )
        }
        rebuildUnifiedTrackEntities()
    }

    /**
     * Debounced full Spotify catalog search (tracks, artists, albums, playlists).
     */
    fun searchCatalog(rawQuery: String) {
        val query = rawQuery.trim()
        if (!_uiState.value.session.isAuthenticated) {
            clearCatalogSearch()
            return
        }
        if (query.length < 2) {
            catalogSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    catalogSearchQuery = rawQuery,
                    isSearchingCatalog = false,
                    searchResults = SpotifySearchResults(query = rawQuery)
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                catalogSearchQuery = rawQuery,
                isSearchingCatalog = true
            )
        }
        catalogSearchJob?.cancel()
        catalogSearchJob = scope.launch {
            delay(320L)
            apiClient.searchCatalog(query = query, limit = 10)
                .onSuccess { results ->
                    _uiState.update {
                        it.copy(
                            isSearchingCatalog = false,
                            searchResults = results
                        )
                    }
                    // Hydrate saved/liked/followed badges for returned catalog items
                    val urisToCheck = buildList {
                        results.tracks.forEach { add(it.uri) }
                        results.albums.forEach { add(it.uri) }
                        results.artists.forEach { add(it.uri) }
                    }
                    if (urisToCheck.isNotEmpty()) {
                        apiClient.checkLibraryContains(urisToCheck).onSuccess { statusMap ->
                            _uiState.update { st ->
                                st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSearchingCatalog = false,
                            searchResults = SpotifySearchResults(
                                query = query,
                                errorMessage = err.message ?: "Spotify catalog search failed."
                            )
                        )
                    }
                }
        }
    }

    fun clearCatalogSearch() {
        catalogSearchJob?.cancel()
        _uiState.update {
            it.copy(
                catalogSearchQuery = "",
                isSearchingCatalog = false,
                searchResults = SpotifySearchResults()
            )
        }
    }

    /**
     * Loads a full, authentic Spotify Home experience using two-phase progressive streaming:
     * - Phase 1 (fast core): fetches Recently Played, Top Tracks, and Top Artists in parallel with
     *   timeouts and immediately renders Quick Picks, Jump Back In, Made For You, Favorite Artists,
     *   On Repeat, Recently Played, and From Your Library.
     * - Phase 2 (gentle paced enrichment): streams in external recent playlists, fresh artist
     *   releases, "This Is" / "Radio" mixes, and "More like [Artist]" shelves in small paced batches
     *   so Spotify's rate limit is never tripped.
     */
    fun loadHomeFeed(force: Boolean = false) {
        if (!_uiState.value.session.isAuthenticated) return
        val existing = _uiState.value.homeFeed
        val now = System.currentTimeMillis()
        val effectiveLastRefresh = maxOf(lastHomeFeedRefreshedMs, libraryCache.lastHomeFeedSyncMs())
        val isWithinRefreshWindow = effectiveLastRefresh > 0L &&
            (now - effectiveLastRefresh) in 0L until HOME_AUTO_REFRESH_INTERVAL_MS
        if (!force && (homeFeedJob?.isActive == true || (existing.hasLoaded && !existing.isEmpty && isWithinRefreshWindow))) {
            return
        }

        homeFeedJob?.cancel()
        val requestId = ++homeFeedRequestSeq
        homeFeedJob = scope.launch {
            if (!force && !existing.hasLoaded && isWithinRefreshWindow) {
                val diskCached = libraryCache.loadHomeFeed()
                if (diskCached != null) {
                    lastHomeFeedRefreshedMs = libraryCache.lastHomeFeedSyncMs()
                    _uiState.update { st -> st.copy(homeFeed = diskCached) }
                    return@launch
                }
            }
            // Seed immediate local library snapshot if Home is currently empty so the screen never sits blank
            val initialSnapshot = _uiState.value
            val seededQuickPicks = if (initialSnapshot.homeFeed.quickPicks.isEmpty()) {
                buildQuickPicks(
                    snapshot = initialSnapshot,
                    recentPlaylists = emptyList(),
                    recentAlbums = emptyList(),
                    topArtists = initialSnapshot.followedArtists
                )
            } else {
                initialSnapshot.homeFeed.quickPicks
            }
            val seededSavedAlbums = initialSnapshot.homeFeed.recentlySavedAlbums.ifEmpty {
                initialSnapshot.savedAlbums.take(12)
            }
            val seededMadeForYou = initialSnapshot.homeFeed.madeForYouPlaylists.ifEmpty {
                deriveLocalMadeForYou(initialSnapshot.playlists)
            }
            _uiState.update { st ->
                st.copy(
                    homeFeed = st.homeFeed.copy(
                        quickPicks = seededQuickPicks,
                        madeForYouPlaylists = seededMadeForYou,
                        recentlySavedAlbums = seededSavedAlbums,
                        isLoading = true,
                        errorMessage = null
                    )
                )
            }

            try {
                // Phase 1: Fast Core endpoints (4 lightweight calls with per-call timeout)
                val (recentRes, topTracksShortRes, topArtistsShortRes, topArtistsMedRes) = supervisorScope {
                    val dRecent = async {
                        withTimeoutOrNull(HOME_CORE_TIMEOUT_MS) {
                            apiClient.getRecentlyPlayedWithContexts(limit = 30)
                        } ?: Result.failure(IllegalStateException("Timed out loading recently played."))
                    }
                    val dTopTracks = async {
                        withTimeoutOrNull(HOME_CORE_TIMEOUT_MS) {
                            apiClient.getUserTopTracks(limit = 15, timeRange = "short_term")
                        } ?: Result.failure(IllegalStateException("Timed out loading top tracks."))
                    }
                    val dTopArtistsShort = async {
                        withTimeoutOrNull(HOME_CORE_TIMEOUT_MS) {
                            apiClient.getUserTopArtists(limit = 12, timeRange = "short_term")
                        } ?: Result.failure(IllegalStateException("Timed out loading top artists."))
                    }
                    val dTopArtistsMed = async {
                        withTimeoutOrNull(HOME_CORE_TIMEOUT_MS) {
                            apiClient.getUserTopArtists(limit = 12, timeRange = "medium_term")
                        } ?: Result.failure(IllegalStateException("Timed out loading medium-term artists."))
                    }
                    Quad(
                        dRecent.await(),
                        dTopTracks.await(),
                        dTopArtistsShort.await(),
                        dTopArtistsMed.await()
                    )
                }

                if (requestId != homeFeedRequestSeq || !isActive) return@launch

                val recentPayload = recentRes.getOrNull() ?: SpotifyRecentlyPlayedResponse()
                val recentTracks = recentPayload.tracks
                val recentContextUris = recentPayload.contextUris

                var topTracks = topTracksShortRes.getOrNull().orEmpty()
                if (topTracks.size < 6) {
                    val medTracks = withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                        apiClient.getUserTopTracks(limit = 15, timeRange = "medium_term").getOrNull()
                    }.orEmpty()
                    topTracks = (topTracks + medTracks).distinctBy { it.uri }
                }

                val topArtistsShort = topArtistsShortRes.getOrNull().orEmpty()
                val topArtistsMed = topArtistsMedRes.getOrNull().orEmpty()
                val snapshot = _uiState.value
                val mergedTopArtists = (topArtistsShort + topArtistsMed)
                    .distinctBy { it.id }
                    .ifEmpty { snapshot.followedArtists.take(15) }

                val needsReconnect = listOf(recentRes, topTracksShortRes, topArtistsShortRes).any { res ->
                    val msg = res.exceptionOrNull()?.message.orEmpty()
                    msg.contains("403", ignoreCase = true) ||
                        msg.contains("scope", ignoreCase = true) ||
                        msg.contains("Forbidden", ignoreCase = true)
                }

                val syncedPlaylists = snapshot.playlists
                val syncedPlaylistsById = syncedPlaylists.associateBy { it.id }
                val savedAlbums = snapshot.savedAlbums
                val savedAlbumsById = savedAlbums.associateBy { it.id }

                val recentPlaylistIds = recentContextUris
                    .mapNotNull { SpotifyApiClient.extractPlaylistIdFromUri(it) }
                    .distinct()
                val initialRecentPlaylists = recentPlaylistIds.mapNotNull { syncedPlaylistsById[it] }
                val recentAlbums = extractRecentAlbums(recentTracks, savedAlbumsById)

                val quickPicks = buildQuickPicks(
                    snapshot = snapshot,
                    recentPlaylists = initialRecentPlaylists,
                    recentAlbums = recentAlbums,
                    topArtists = mergedTopArtists
                )
                val jumpBackIn = buildJumpBackIn(
                    recentPlaylists = initialRecentPlaylists,
                    recentAlbums = recentAlbums,
                    savedAlbums = savedAlbums
                )
                val localMadeForYou = deriveLocalMadeForYou(syncedPlaylists)
                val initialMadeForYou = localMadeForYou.ifEmpty { syncedPlaylists.take(8) }

                // Immediately publish Phase 1 so Spotify Home appears right away!
                _uiState.update { st ->
                    val prev = st.homeFeed
                    st.copy(
                        homeFeed = prev.copy(
                            quickPicks = quickPicks.ifEmpty { prev.quickPicks },
                            jumpBackIn = jumpBackIn.ifEmpty { prev.jumpBackIn },
                            recentlyPlayedTracks = recentTracks.ifEmpty { prev.recentlyPlayedTracks },
                            topTracks = topTracks.ifEmpty { prev.topTracks },
                            topArtists = mergedTopArtists.ifEmpty { prev.topArtists },
                            madeForYouPlaylists = initialMadeForYou.ifEmpty { prev.madeForYouPlaylists },
                            recentlySavedAlbums = savedAlbums.take(12).ifEmpty { prev.recentlySavedAlbums },
                            isLoading = false,
                            hasLoaded = true,
                            needsScopeReconnect = needsReconnect,
                            errorMessage = null
                        )
                    )
                }
                val phase1Feed = _uiState.value.homeFeed
                if (!phase1Feed.isEmpty) {
                    lastHomeFeedRefreshedMs = System.currentTimeMillis()
                    libraryCache.saveHomeFeed(phase1Feed)
                }

                // Hydrate like/follow badges for Phase 1 items immediately
                val coreUris = buildList {
                    recentTracks.forEach { add(it.uri) }
                    topTracks.forEach { add(it.uri) }
                    mergedTopArtists.forEach { add(it.uri) }
                }.distinct()
                if (coreUris.isNotEmpty() && isActive) {
                    withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                        apiClient.checkLibraryContains(coreUris)
                    }?.onSuccess { statusMap ->
                        _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap) }
                    }
                }

                // Phase 2: Gentle paced enrichment (max 2 concurrent requests per step to avoid HTTP 429)
                val missingPlaylistIds = recentPlaylistIds.filter { it !in syncedPlaylistsById }.take(2)
                if (missingPlaylistIds.isNotEmpty() && requestId == homeFeedRequestSeq && isActive) {
                    val fetchedRecentPlaylists = supervisorScope {
                        missingPlaylistIds.map { plId ->
                            async {
                                withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                                    apiClient.getPlaylistSummary(plId).getOrNull()
                                }
                            }
                        }.mapNotNull { it.await() }
                    }
                    if (fetchedRecentPlaylists.isNotEmpty() && requestId == homeFeedRequestSeq && isActive) {
                        val resolvedById = syncedPlaylistsById + fetchedRecentPlaylists.associateBy { it.id }
                        val fullRecentPlaylists = recentPlaylistIds.mapNotNull { resolvedById[it] }
                        val latestSnap = _uiState.value
                        val enrichedQuickPicks = buildQuickPicks(
                            snapshot = latestSnap,
                            recentPlaylists = fullRecentPlaylists,
                            recentAlbums = recentAlbums,
                            topArtists = mergedTopArtists
                        )
                        val enrichedJumpBackIn = buildJumpBackIn(
                            recentPlaylists = fullRecentPlaylists,
                            recentAlbums = recentAlbums,
                            savedAlbums = latestSnap.savedAlbums
                        )
                        _uiState.update { st ->
                            st.copy(
                                homeFeed = st.homeFeed.copy(
                                    quickPicks = enrichedQuickPicks.ifEmpty { st.homeFeed.quickPicks },
                                    jumpBackIn = enrichedJumpBackIn.ifEmpty { st.homeFeed.jumpBackIn }
                                )
                            )
                        }
                    }
                    delay(HOME_ENRICH_PACING_MS)
                }

                // Step 2b: Fresh releases from up to 4 top/followed artists (2 at a time)
                val releaseSeeds = (mergedTopArtists + _uiState.value.followedArtists).distinctBy { it.id }.take(4)
                val collectedReleases = mutableListOf<SpotifyAlbumItem>()
                for (batch in releaseSeeds.chunked(2)) {
                    if (requestId != homeFeedRequestSeq || !isActive) return@launch
                    val batchReleases = supervisorScope {
                        batch.map { artist ->
                            async {
                                withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                                    apiClient.getArtistAlbums(
                                        artistId = artist.id,
                                        limit = 6,
                                        maxPages = 1,
                                        includeGroups = "album,single"
                                    ).getOrNull()
                                }.orEmpty()
                            }
                        }.flatMap { it.await() }
                    }
                    collectedReleases.addAll(batchReleases)
                    delay(HOME_ENRICH_PACING_MS)
                }
                val browseNew = if (collectedReleases.size < 6 && requestId == homeFeedRequestSeq && isActive) {
                    withTimeoutOrNull(5_000L) { apiClient.getNewReleases(limit = 10).getOrNull() }.orEmpty()
                } else {
                    emptyList()
                }
                val combinedReleases = (collectedReleases + browseNew)
                    .distinctBy { "${it.name.trim().lowercase()}::${it.artists.trim().lowercase()}" }
                    .sortedByDescending { it.releaseDate ?: it.releaseYear.orEmpty() }
                    .take(18)
                if (combinedReleases.isNotEmpty() && requestId == homeFeedRequestSeq && isActive) {
                    _uiState.update { st ->
                        st.copy(homeFeed = st.homeFeed.copy(newReleases = combinedReleases))
                    }
                }

                // Step 2c: Official "This Is [Artist]" and "[Artist] Radio" playlists (paced 2 at a time)
                val radioSeeds = mergedTopArtists.take(3)
                val thisIsPlaylists = mutableListOf<SpotifyPlaylistItem>()
                val radioPlaylists = mutableListOf<SpotifyPlaylistItem>()
                for (artist in radioSeeds) {
                    if (requestId != homeFeedRequestSeq || !isActive) return@launch
                    val (thisIs, radio) = supervisorScope {
                        val dThisIs = async {
                            withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                                apiClient.searchPlaylists("This Is ${artist.name}", limit = 3).getOrNull().orEmpty()
                                    .firstOrNull { pl ->
                                        pl.name.contains("This Is", ignoreCase = true) &&
                                            pl.name.contains(artist.name, ignoreCase = true)
                                    }
                            }
                        }
                        val dRadio = async {
                            withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                                apiClient.searchPlaylists("${artist.name} Radio", limit = 4).getOrNull().orEmpty()
                                    .firstOrNull { pl ->
                                        pl.name.contains("Radio", ignoreCase = true) &&
                                            (pl.ownerName.equals("Spotify", ignoreCase = true) ||
                                                pl.name.contains(artist.name, ignoreCase = true))
                                    }
                            }
                        }
                        dThisIs.await() to dRadio.await()
                    }
                    if (thisIs != null) thisIsPlaylists.add(thisIs)
                    if (radio != null) radioPlaylists.add(radio)
                    delay(HOME_ENRICH_PACING_MS)
                }

                if ((thisIsPlaylists.isNotEmpty() || radioPlaylists.isNotEmpty()) &&
                    requestId == homeFeedRequestSeq && isActive
                ) {
                    val latestPlaylists = _uiState.value.playlists
                    val madeForYouFinal = (deriveLocalMadeForYou(latestPlaylists) + thisIsPlaylists)
                        .distinctBy { it.id }
                        .ifEmpty { latestPlaylists.take(8) }
                    val madeForYouIds = madeForYouFinal.map { it.id }.toSet()
                    val radioFinal = radioPlaylists
                        .distinctBy { it.id }
                        .filterNot { it.id in madeForYouIds }
                    _uiState.update { st ->
                        st.copy(
                            homeFeed = st.homeFeed.copy(
                                madeForYouPlaylists = madeForYouFinal.ifEmpty { st.homeFeed.madeForYouPlaylists },
                                radioAndMixPlaylists = radioFinal.ifEmpty { st.homeFeed.radioAndMixPlaylists }
                            )
                        )
                    }
                }

                // Step 2d: "More like [Top Artist]" genre-matched shelves (up to 2, sequential)
                val moreLikeSeeds = mergedTopArtists.filter { it.genres.isNotEmpty() }.take(2)
                val collectedMoreLike = mutableListOf<SpotifyBecauseYouListenShelf>()
                for (seed in moreLikeSeeds) {
                    if (requestId != homeFeedRequestSeq || !isActive) return@launch
                    val primaryGenre = seed.genres.first()
                    val pair = withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                        apiClient.searchSimilarByGenre(primaryGenre, limit = 8).getOrNull()
                    }
                    if (pair != null) {
                        val similarArtists = pair.first.filterNot { it.id == seed.id }.take(8)
                        val similarAlbums = pair.second
                            .filterNot { it.artists.equals(seed.name, ignoreCase = true) }
                            .take(8)
                        val shelf = SpotifyBecauseYouListenShelf(
                            seedArtistName = seed.name,
                            seedArtistImageUrl = seed.imageUrl,
                            artists = similarArtists,
                            albums = similarAlbums
                        )
                        if (!shelf.isEmpty) {
                            collectedMoreLike.add(shelf)
                            _uiState.update { st ->
                                st.copy(homeFeed = st.homeFeed.copy(moreLikeShelves = collectedMoreLike.toList()))
                            }
                        }
                    }
                    delay(HOME_ENRICH_PACING_MS)
                }

                if (combinedReleases.isNotEmpty() && requestId == homeFeedRequestSeq && isActive) {
                    withTimeoutOrNull(HOME_ENRICH_TIMEOUT_MS) {
                        apiClient.checkLibraryContains(combinedReleases.map { it.uri })
                    }?.onSuccess { statusMap ->
                        _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap) }
                    }
                }
                val finalFeed = _uiState.value.homeFeed
                if (!finalFeed.isEmpty && requestId == homeFeedRequestSeq && isActive) {
                    lastHomeFeedRefreshedMs = System.currentTimeMillis()
                    libraryCache.saveHomeFeed(finalFeed)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestId == homeFeedRequestSeq) {
                    _uiState.update { st ->
                        st.copy(
                            homeFeed = st.homeFeed.copy(
                                isLoading = false,
                                hasLoaded = true,
                                errorMessage = if (st.homeFeed.isEmpty) {
                                    e.localizedMessage ?: "Could not load Spotify Home."
                                } else {
                                    null
                                }
                            )
                        )
                    }
                }
            } finally {
                if (requestId == homeFeedRequestSeq) {
                    _uiState.update { st ->
                        if (st.homeFeed.isLoading) {
                            st.copy(homeFeed = st.homeFeed.copy(isLoading = false, hasLoaded = true))
                        } else {
                            st
                        }
                    }
                }
            }
        }
    }

    private fun extractRecentAlbums(
        recentTracks: List<SpotifyTrackItem>,
        savedAlbumsById: Map<String, SpotifyAlbumItem>
    ): List<SpotifyAlbumItem> {
        return recentTracks
            .mapNotNull { track ->
                val albumId = track.albumId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                savedAlbumsById[albumId] ?: SpotifyAlbumItem(
                    id = albumId,
                    uri = "spotify:album:$albumId",
                    name = track.albumName.ifBlank { track.name },
                    artists = track.albumArtist?.takeIf { it.isNotBlank() } ?: track.artists,
                    imageUrl = track.albumArtUrl,
                    releaseYear = track.releaseYear?.toString(),
                    totalTracks = 0
                )
            }
            .distinctBy { it.id }
    }

    private fun deriveLocalMadeForYou(syncedPlaylists: List<SpotifyPlaylistItem>): List<SpotifyPlaylistItem> {
        return syncedPlaylists.filter { pl ->
            pl.ownerName.equals("Spotify", ignoreCase = true) ||
                MADE_FOR_YOU_KEYWORDS.any { kw -> pl.name.contains(kw, ignoreCase = true) }
        }
    }

    private fun buildQuickPicks(
        snapshot: SpotifyUiState,
        recentPlaylists: List<SpotifyPlaylistItem>,
        recentAlbums: List<SpotifyAlbumItem>,
        topArtists: List<SpotifyArtistItem>
    ): List<SpotifyQuickPickItem> = buildList {
        val seenKeys = mutableSetOf<String>()
        if (snapshot.likedSongs.isNotEmpty() || snapshot.likedSongsTotal > 0) {
            add(
                SpotifyQuickPickItem(
                    id = "qp_liked_songs",
                    title = "Liked Songs",
                    imageUrl = snapshot.likedSongs.firstOrNull()?.albumArtUrl,
                    kind = SpotifyQuickPickKind.LIKED_SONGS
                )
            )
        }
        val maxInterleave = maxOf(recentPlaylists.size, recentAlbums.size)
        for (i in 0 until maxInterleave) {
            if (size >= 8) break
            recentPlaylists.getOrNull(i)?.let { pl ->
                if (seenKeys.add("pl:${pl.id}")) {
                    add(
                        SpotifyQuickPickItem(
                            id = "qp_pl_${pl.id}",
                            title = pl.name,
                            imageUrl = pl.imageUrl,
                            kind = SpotifyQuickPickKind.PLAYLIST,
                            playlist = pl
                        )
                    )
                }
            }
            if (size >= 8) break
            recentAlbums.getOrNull(i)?.let { alb ->
                if (seenKeys.add("alb:${alb.id}")) {
                    add(
                        SpotifyQuickPickItem(
                            id = "qp_alb_${alb.id}",
                            title = alb.name,
                            imageUrl = alb.imageUrl,
                            kind = SpotifyQuickPickKind.ALBUM,
                            album = alb
                        )
                    )
                }
            }
        }
        snapshot.playlists.forEach { pl ->
            if (size < 8 && seenKeys.add("pl:${pl.id}")) {
                add(
                    SpotifyQuickPickItem(
                        id = "qp_pl_${pl.id}",
                        title = pl.name,
                        imageUrl = pl.imageUrl,
                        kind = SpotifyQuickPickKind.PLAYLIST,
                        playlist = pl
                    )
                )
            }
        }
        snapshot.savedAlbums.forEach { alb ->
            if (size < 8 && seenKeys.add("alb:${alb.id}")) {
                add(
                    SpotifyQuickPickItem(
                        id = "qp_alb_${alb.id}",
                        title = alb.name,
                        imageUrl = alb.imageUrl,
                        kind = SpotifyQuickPickKind.ALBUM,
                        album = alb
                    )
                )
            }
        }
        topArtists.forEach { artist ->
            if (size < 8 && seenKeys.add("art:${artist.id}")) {
                add(
                    SpotifyQuickPickItem(
                        id = "qp_art_${artist.id}",
                        title = artist.name,
                        imageUrl = artist.imageUrl,
                        kind = SpotifyQuickPickKind.ARTIST,
                        artist = artist
                    )
                )
            }
        }
    }

    private fun buildJumpBackIn(
        recentPlaylists: List<SpotifyPlaylistItem>,
        recentAlbums: List<SpotifyAlbumItem>,
        savedAlbums: List<SpotifyAlbumItem>
    ): List<SpotifyJumpBackInItem> = buildList {
        val seen = mutableSetOf<String>()
        recentPlaylists.forEach { pl ->
            if (seen.add("pl:${pl.id}")) {
                add(
                    SpotifyJumpBackInItem(
                        id = "jbi_pl_${pl.id}",
                        title = pl.name,
                        subtitle = "Playlist • ${pl.ownerName.ifBlank { "Spotify" }}",
                        imageUrl = pl.imageUrl,
                        playlist = pl
                    )
                )
            }
        }
        recentAlbums.forEach { alb ->
            if (seen.add("alb:${alb.id}")) {
                add(
                    SpotifyJumpBackInItem(
                        id = "jbi_alb_${alb.id}",
                        title = alb.name,
                        subtitle = alb.artists,
                        imageUrl = alb.imageUrl,
                        album = alb
                    )
                )
            }
        }
        if (size < 6) {
            savedAlbums.take(8).forEach { alb ->
                if (seen.add("alb:${alb.id}")) {
                    add(
                        SpotifyJumpBackInItem(
                            id = "jbi_saved_${alb.id}",
                            title = alb.name,
                            subtitle = alb.artists,
                            imageUrl = alb.imageUrl,
                            album = alb
                        )
                    )
                }
            }
        }
    }.take(14)

    /**
     * Opens a full Spotify Artist page with profile details, Top Songs, Follow status,
     * and the artist's ENTIRE paginated discography (all studio albums, singles/EPs, and compilations),
     * streaming each section independently into UI state with safe cancellation and rate-limit pacing.
     */
    fun openArtistPage(artist: SpotifyArtistItem) {
        if (!_uiState.value.session.isAuthenticated) return
        detailLoadJob?.cancel()
        val requestId = ++artistDetailRequestSeq
        val localSavedArtistAlbums = _uiState.value.savedAlbums.filter { alb ->
            alb.artists.contains(artist.name, ignoreCase = true)
        }
        _uiState.update {
            it.copy(
                selectedArtist = artist,
                selectedArtistTopTracks = emptyList(),
                selectedArtistAlbums = localSavedArtistAlbums,
                isLoadingDetail = true,
                isLoadingMoreArtistAlbums = true
            )
        }
        detailLoadJob = scope.launch {
            try {
                var firstAlbumsPage: SpotifyPageResult<SpotifyAlbumItem>? = null
                var accumulatedAlbums: List<SpotifyAlbumItem> = localSavedArtistAlbums
                var usedCombinedFallback = false

                // Stream profile, top tracks, follow status, and page 1 of studio albums independently
                // so no single slow/429 endpoint ever blocks the entire artist page.
                supervisorScope {
                    launch {
                        val profile = if (artist.followers > 0 && artist.genres.isNotEmpty() && !artist.imageUrl.isNullOrBlank()) {
                            artist
                        } else {
                            withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                                apiClient.getArtist(artist.id).getOrNull()
                            } ?: artist
                        }
                        if (requestId == artistDetailRequestSeq && isActive) {
                            _uiState.update { st -> st.copy(selectedArtist = profile) }
                        }
                    }

                    launch {
                        val followMap = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.checkLibraryContains(listOf(artist.uri)).getOrNull()
                        }.orEmpty()
                        if (followMap.isNotEmpty() && requestId == artistDetailRequestSeq && isActive) {
                            _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + followMap) }
                        }
                    }

                    launch {
                        val topTracks = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.getArtistTopTracks(artist.id, artist.name).getOrNull()
                        }.orEmpty()
                        if (requestId == artistDetailRequestSeq && isActive) {
                            _uiState.update { st ->
                                st.copy(
                                    selectedArtistTopTracks = topTracks,
                                    isLoadingDetail = false
                                )
                            }
                            if (topTracks.isNotEmpty()) {
                                withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                                    apiClient.checkLibraryContains(topTracks.map { it.uri })
                                }?.onSuccess { statusMap ->
                                    if (requestId == artistDetailRequestSeq) {
                                        _uiState.update { st ->
                                            st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    launch {
                        var initialPage = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.getArtistAlbumsPage(
                                artistId = artist.id,
                                includeGroups = "album",
                                nextUrl = null,
                                limit = 50
                            ).getOrNull()
                        }
                        if (initialPage == null || initialPage.items.isEmpty()) {
                            val combinedPage = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                                apiClient.getArtistAlbumsPage(
                                    artistId = artist.id,
                                    includeGroups = "album,single,compilation",
                                    nextUrl = null,
                                    limit = 50
                                ).getOrNull()
                            }
                            if (combinedPage != null && combinedPage.items.isNotEmpty()) {
                                initialPage = combinedPage
                                usedCombinedFallback = true
                            }
                        }
                        // Fallback to catalog search if /artists/{id}/albums fails or is restricted
                        if (initialPage == null || initialPage.items.isEmpty()) {
                            val searchedAlbums = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                                apiClient.searchArtistAlbumsFallback(artist.id, artist.name).getOrNull()
                            }.orEmpty()
                            if (searchedAlbums.isNotEmpty()) {
                                initialPage = SpotifyPageResult(
                                    items = searchedAlbums,
                                    nextUrl = null,
                                    total = searchedAlbums.size
                                )
                                usedCombinedFallback = true
                            }
                        }
                        firstAlbumsPage = initialPage
                        if (initialPage != null && requestId == artistDetailRequestSeq && isActive) {
                            accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                                accumulatedAlbums,
                                initialPage.items
                            )
                            _uiState.update { st ->
                                st.copy(
                                    selectedArtistAlbums = accumulatedAlbums,
                                    isLoadingDetail = false
                                )
                            }
                        }
                    }
                }

                if (requestId != artistDetailRequestSeq || !isActive) return@launch
                _uiState.update { st -> st.copy(isLoadingDetail = false) }

                // Paginate remaining pages of the first pass (either studio albums or combined fallback)
                var nextFirstPassUrl = firstAlbumsPage?.nextUrl
                val firstPassGroups = if (usedCombinedFallback) "album,single,compilation" else "album"
                var pagesFetched = 1
                while (nextFirstPassUrl != null &&
                    pagesFetched < MAX_ARTIST_DISCOGRAPHY_PAGES &&
                    requestId == artistDetailRequestSeq &&
                    isActive
                ) {
                    if (pagesFetched >= 2) delay(ARTIST_PAGINATION_PACING_MS)
                    val pageRes = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                        apiClient.getArtistAlbumsPage(
                            artistId = artist.id,
                            includeGroups = firstPassGroups,
                            nextUrl = nextFirstPassUrl,
                            limit = 50
                        ).getOrNull()
                    } ?: break
                    if (pageRes.items.isNotEmpty()) {
                        accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                            accumulatedAlbums,
                            pageRes.items
                        )
                        if (requestId == artistDetailRequestSeq) {
                            _uiState.update { st -> st.copy(selectedArtistAlbums = accumulatedAlbums) }
                        }
                    }
                    nextFirstPassUrl = pageRes.nextUrl
                    pagesFetched++
                }

                // If Pass 1 was studio albums only, now paginate ALL Singles, EPs & Compilations
                if (!usedCombinedFallback && requestId == artistDetailRequestSeq && isActive) {
                    var nextExtraUrl: String? = null
                    var extraPagesFetched = 0
                    while (extraPagesFetched < MAX_ARTIST_DISCOGRAPHY_PAGES &&
                        requestId == artistDetailRequestSeq &&
                        isActive
                    ) {
                        if (extraPagesFetched >= 1) delay(ARTIST_PAGINATION_PACING_MS)
                        val pageRes = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.getArtistAlbumsPage(
                                artistId = artist.id,
                                includeGroups = "single,compilation",
                                nextUrl = nextExtraUrl,
                                limit = 50
                            ).getOrNull()
                        } ?: break
                        if (pageRes.items.isNotEmpty()) {
                            accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                                accumulatedAlbums,
                                pageRes.items
                            )
                            if (requestId == artistDetailRequestSeq) {
                                _uiState.update { st -> st.copy(selectedArtistAlbums = accumulatedAlbums) }
                            }
                        }
                        nextExtraUrl = pageRes.nextUrl
                        extraPagesFetched++
                        if (nextExtraUrl == null) break
                    }
                }

                if (requestId == artistDetailRequestSeq && isActive) {
                    _uiState.update { st ->
                        st.copy(
                            selectedArtistAlbums = accumulatedAlbums,
                            isLoadingDetail = false,
                            isLoadingMoreArtistAlbums = false
                        )
                    }

                    val albumUris = accumulatedAlbums.map { it.uri }.distinct()
                    if (albumUris.isNotEmpty()) {
                        withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.checkLibraryContains(albumUris)
                        }?.onSuccess { statusMap ->
                            if (requestId == artistDetailRequestSeq) {
                                _uiState.update { st ->
                                    st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (requestId == artistDetailRequestSeq) {
                    _uiState.update { st ->
                        st.copy(
                            isLoadingDetail = false,
                            isLoadingMoreArtistAlbums = false
                        )
                    }
                }
            }
        }
    }

    private fun findCachedTracksForAlbum(album: SpotifyAlbumItem): List<SpotifyTrackItem> {
        val targetAlbumName = album.name.trim()
        val targetArtist = album.artists.substringBefore(",").trim()
        return rawCatalogTracks.values
            .filter { track ->
                track.albumId == album.id ||
                    (track.albumName.equals(targetAlbumName, ignoreCase = true) &&
                        (targetArtist.isBlank() ||
                            track.artists.contains(targetArtist, ignoreCase = true) ||
                            track.albumArtist?.contains(targetArtist, ignoreCase = true) == true))
            }
            .distinctBy { it.uri }
            .sortedWith(
                compareBy<SpotifyTrackItem> { it.discNumber.takeIf { d -> d > 0 } ?: 1 }
                    .thenBy { it.trackNumber.takeIf { n -> n > 0 } ?: Int.MAX_VALUE }
            )
    }

    /**
     * Opens a full Spotify Album page with cover art, Save/Saved Album state, and full paginated tracklist.
     */
    fun openAlbumPage(album: SpotifyAlbumItem) {
        if (!_uiState.value.session.isAuthenticated) return
        detailLoadJob?.cancel()
        val requestId = ++albumDetailRequestSeq
        val seededTracks = album.inlineTracks.ifEmpty { findCachedTracksForAlbum(album) }
        _uiState.update {
            it.copy(
                selectedAlbum = album,
                selectedAlbumTracks = seededTracks,
                isLoadingDetail = true
            )
        }
        detailLoadJob = scope.launch {
            try {
                val fullAlbum = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                    apiClient.getAlbum(album.id).getOrNull()
                } ?: album
                if (requestId != albumDetailRequestSeq || !isActive) return@launch

                val collectedTracks = mutableListOf<SpotifyTrackItem>()
                if (fullAlbum.inlineTracks.isNotEmpty()) {
                    collectedTracks.addAll(fullAlbum.inlineTracks)
                    var nextUrl = fullAlbum.inlineTracksNextUrl
                    var page = 0
                    while (nextUrl != null && page < 15 && requestId == albumDetailRequestSeq && isActive) {
                        val res = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.getAlbumTracksPage(fullAlbum, nextUrl = nextUrl, limit = 50).getOrNull()
                        } ?: break
                        collectedTracks.addAll(res.items)
                        nextUrl = res.nextUrl
                        page++
                    }
                } else {
                    var nextUrl: String? = null
                    var page = 0
                    while (page < 15 && requestId == albumDetailRequestSeq && isActive) {
                        val res = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                            apiClient.getAlbumTracksPage(fullAlbum, nextUrl = nextUrl, limit = 50).getOrNull()
                        } ?: break
                        collectedTracks.addAll(res.items)
                        nextUrl = res.nextUrl
                        page++
                        if (nextUrl == null) break
                    }
                }

                if (collectedTracks.isEmpty() && requestId == albumDetailRequestSeq && isActive) {
                    val searched = withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                        apiClient.searchAlbumTracksFallback(
                            albumId = fullAlbum.id,
                            albumName = fullAlbum.name,
                            artistName = fullAlbum.artists
                        ).getOrNull()
                    }.orEmpty()
                    collectedTracks.addAll(searched)
                }

                val uniqueTracks = collectedTracks.distinctBy { it.uri }.ifEmpty { seededTracks }
                if (requestId == albumDetailRequestSeq && isActive) {
                    _uiState.update { st ->
                        st.copy(
                            selectedAlbum = fullAlbum,
                            selectedAlbumTracks = uniqueTracks,
                            isLoadingDetail = false
                        )
                    }

                    val uris = listOf(fullAlbum.uri) + uniqueTracks.map { it.uri }
                    withTimeoutOrNull(ARTIST_CALL_TIMEOUT_MS) {
                        apiClient.checkLibraryContains(uris)
                    }?.onSuccess { statusMap ->
                        if (requestId == albumDetailRequestSeq) {
                            _uiState.update { st ->
                                st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (requestId == albumDetailRequestSeq) {
                    _uiState.update { st -> st.copy(isLoadingDetail = false) }
                }
            }
        }
    }

    /**
     * Opens a Spotify Playlist page with full paginated tracklist and per-track Like badges.
     */
    fun openPlaylistPage(playlist: SpotifyPlaylistItem) {
        if (!_uiState.value.session.isAuthenticated) return
        detailLoadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPlaylist = playlist,
                selectedPlaylistTracks = emptyList(),
                isLoadingDetail = true
            )
        }
        detailLoadJob = scope.launch {
            val collected = mutableListOf<SpotifyTrackItem>()
            var nextUrl: String? = null
            var page = 0
            while (page < 15 && isActive) {
                val res = apiClient.getPlaylistItemsPage(playlist.id, nextUrl = nextUrl, limit = 100).getOrNull() ?: break
                collected.addAll(res.items)
                nextUrl = res.nextUrl
                page++
                _uiState.update { st ->
                    st.copy(
                        selectedPlaylistTracks = collected.distinctBy { it.uri },
                        isLoadingDetail = nextUrl != null && page < 15
                    )
                }
                if (nextUrl == null) break
            }
            _uiState.update { it.copy(isLoadingDetail = false) }

            val uris = collected.take(120).map { it.uri }
            if (uris.isNotEmpty()) {
                apiClient.checkLibraryContains(uris).onSuccess { statusMap ->
                    _uiState.update { st ->
                        st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                    }
                }
            }
        }
    }

    /**
     * Follows or unfollows an artist on Spotify (with optimistic update & rollback on error).
     */
    fun toggleFollowArtist(artist: SpotifyArtistItem) {
        scope.launch {
            val currentlyFollowing = _uiState.value.savedLibraryStatus[artist.uri] == true ||
                _uiState.value.followedArtists.any { it.id == artist.id }
            val nextFollowing = !currentlyFollowing

            applyFollowArtistLocally(artist, nextFollowing)

            val result = if (nextFollowing) {
                apiClient.saveToLibrary(artist.uri)
            } else {
                apiClient.removeFromLibrary(artist.uri)
            }
            result
                .onSuccess {
                    onNotify(
                        if (nextFollowing) "Following ${artist.name} on Spotify"
                        else "Unfollowed ${artist.name}"
                    )
                }
                .onFailure { err ->
                    applyFollowArtistLocally(artist, currentlyFollowing)
                    onNotify(err.message ?: "Could not update Spotify artist follow status.")
                }
        }
    }

    private fun applyFollowArtistLocally(artist: SpotifyArtistItem, isFollowing: Boolean) {
        _uiState.update { st ->
            val updatedFollowed = if (isFollowing) {
                if (st.followedArtists.any { it.id == artist.id }) st.followedArtists
                else listOf(artist) + st.followedArtists
            } else {
                st.followedArtists.filterNot { it.id == artist.id }
            }
            st.copy(
                followedArtists = updatedFollowed,
                savedLibraryStatus = st.savedLibraryStatus + (artist.uri to isFollowing)
            )
        }
    }

    /**
     * Saves or removes a Spotify album from the user's Spotify library AND updates the unified
     * Albums & Artists library immediately (respecting the saved-albums-only rule).
     */
    fun toggleSaveAlbum(album: SpotifyAlbumItem, knownTracks: List<SpotifyTrackItem> = emptyList()) {
        scope.launch {
            val currentlySaved = _uiState.value.savedLibraryStatus[album.uri] == true ||
                album.id in savedAlbumIds ||
                _uiState.value.savedAlbums.any { it.id == album.id }
            val nextSaved = !currentlySaved

            // Optimistically update status badge immediately
            _uiState.update { st ->
                val updatedAlbums = if (nextSaved) {
                    if (st.savedAlbums.any { it.id == album.id }) st.savedAlbums else listOf(album) + st.savedAlbums
                } else {
                    st.savedAlbums.filterNot { it.id == album.id }
                }
                st.copy(
                    savedAlbums = updatedAlbums,
                    savedLibraryStatus = st.savedLibraryStatus + (album.uri to nextSaved)
                )
            }

            val result = if (nextSaved) {
                apiClient.saveToLibrary(album.uri)
            } else {
                apiClient.removeFromLibrary(album.uri)
            }

            result
                .onSuccess {
                    if (nextSaved) {
                        val tracks = knownTracks.ifEmpty {
                            album.inlineTracks.ifEmpty {
                                apiClient.getAlbum(album.id).getOrNull()?.inlineTracks.orEmpty()
                            }
                        }
                        savedAlbumIds.add(album.id)
                        album.releaseYear?.toIntOrNull()?.let { albumYearsById[album.id] = it }
                        tracks.forEach { t ->
                            savedAlbumTrackUris.add(t.uri)
                            rawCatalogTracks[t.uri] = t
                        }
                    } else {
                        savedAlbumIds.remove(album.id)
                        val trackUrisToRemove = knownTracks.map { it.uri }.toSet() +
                            rawCatalogTracks.values.filter { it.albumId == album.id }.map { it.uri }
                        savedAlbumTrackUris.removeAll(trackUrisToRemove)
                    }
                    rebuildUnifiedTrackEntities()
                    libraryCache.save(_spotifyTracks.value)
                    onNotify(
                        if (nextSaved) "Added \"${album.name}\" to your Spotify Library"
                        else "Removed \"${album.name}\" from your Spotify Library"
                    )
                }
                .onFailure { err ->
                    // Revert optimistic change
                    _uiState.update { st ->
                        val revertedAlbums = if (currentlySaved) {
                            if (st.savedAlbums.any { it.id == album.id }) st.savedAlbums else listOf(album) + st.savedAlbums
                        } else {
                            st.savedAlbums.filterNot { it.id == album.id }
                        }
                        st.copy(
                            savedAlbums = revertedAlbums,
                            savedLibraryStatus = st.savedLibraryStatus + (album.uri to currentlySaved)
                        )
                    }
                    onNotify(err.message ?: "Could not update Spotify album library.")
                }
        }
    }

    /**
     * Likes or unlikes a track discovered from Spotify Search, Home, Artist Top Tracks, Album, or Playlist.
     */
    fun toggleLikeCatalogTrack(track: SpotifyTrackItem) {
        rawCatalogTracks.putIfAbsent(track.uri, track)
        toggleLibrarySaved(uri = track.uri, label = track.name)
    }

    /**
     * Plays a list of Spotify catalog tracks directly in-app via the Web Playback SDK.
     */
    fun playCatalogTracks(
        tracks: List<SpotifyTrackItem>,
        startIndex: Int = 0,
        shuffle: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val savedStatus = _uiState.value.savedLibraryStatus
        val entities = tracks.map { track ->
            val inSavedAlbum = track.uri in savedAlbumTrackUris ||
                (track.albumId != null && track.albumId in savedAlbumIds)
            track.toUnifiedTrackEntity(
                isSaved = savedStatus[track.uri] == true,
                isFromSavedAlbum = inSavedAlbum,
                year = track.releaseYear,
                genre = resolveGenreForArtists(track.albumArtist ?: track.artists)
            )
        }
        playSpotifyTracks(entities, startIndex, shuffle)
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    /**
     * Plays a queue of Spotify TrackEntities strictly inside Gonk Music's in-app Web Playback SDK.
     * NEVER launches or falls back to the external Spotify Android app.
     */
    fun playSpotifyTracks(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        val spotifyOnly = tracks.filter { it.isSpotifyTrack }
        if (spotifyOnly.isEmpty()) return

        val targetTrack = tracks.getOrNull(startIndex)?.takeIf { it.isSpotifyTrack } ?: spotifyOnly.first()
        val ordered = if (shuffle) {
            val rest = spotifyOnly.filterNot { it.fileId == targetTrack.fileId }.shuffled()
            listOf(targetTrack) + rest
        } else {
            spotifyOnly
        }
        val actualStart = if (shuffle) 0 else ordered.indexOfFirst { it.fileId == targetTrack.fileId }.coerceAtLeast(0)

        activeQueue = ordered
        activeIndex = actualStart
        lastManualActionMs = System.currentTimeMillis()
        interTrackGapJob?.cancel()
        interTrackGapJob = null

        scope.launch {
            onBeforeSpotifyPlayback()
            sdkController.activateElement()

            val current = ordered[actualStart]
            _uiState.update { st ->
                st.copy(
                    playback = st.playback.copy(
                        currentTrackUri = current.fileId,
                        currentTrackName = current.title,
                        currentArtistName = current.artist,
                        currentAlbumName = current.album,
                        currentAlbumArtUrl = current.artworkUrl,
                        durationMs = current.durationMs,
                        positionMs = 0L,
                        isPlaying = false,
                        isBuffering = true,
                        shuffleEnabled = shuffle,
                        errorMessage = null
                    )
                )
            }
            _unifiedPlaybackState.update {
                it.copy(
                    currentTrack = current,
                    queue = ordered,
                    currentIndex = actualStart,
                    isPlaying = false,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = current.durationMs,
                    shuffleEnabled = shuffle,
                    outputDeviceName = "Gonk Music (Spotify)",
                    playbackError = null
                )
            }

            val inAppDeviceId = awaitInAppDeviceId()
            if (inAppDeviceId == null) {
                val msg = buildInAppNotReadyMessage()
                failInAppPlayback(msg)
                return@launch
            }

            if (!hasTransferredToInAppDevice) {
                apiClient.transferPlayback(deviceId = inAppDeviceId, play = false)
                hasTransferredToInAppDevice = true
                delay(220L)
            }

            // Pre-queue upcoming tracks in Spotify's active queue so the Web Playback SDK
            // buffers consecutive tracks seamlessly for gapless album and queue playback.
            val urisWindow = ordered.drop(actualStart).take(80).map { it.fileId }
            val result = apiClient.play(deviceId = inAppDeviceId, trackUris = urisWindow)
            result
                .onSuccess {
                    sdkController.activateElement()
                    _uiState.update { st ->
                        st.copy(playback = st.playback.copy(isPlaying = true, isBuffering = false, errorMessage = null))
                    }
                    _unifiedPlaybackState.update {
                        it.copy(isPlaying = true, isBuffering = false, playbackError = null)
                    }
                }
                .onFailure { err ->
                    hasTransferredToInAppDevice = false
                    failInAppPlayback(err.message ?: "In-app Spotify playback failed.")
                }
        }
    }

    fun togglePlayPause() {
        lastManualActionMs = System.currentTimeMillis()
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        scope.launch {
            val pb = _uiState.value.playback
            if (!pb.isPlaying) {
                onBeforeSpotifyPlayback()
                sdkController.activateElement()
            }

            val inAppDeviceId = awaitInAppDeviceId(maxWaitMs = 2_500L)
            if (inAppDeviceId == null) {
                failInAppPlayback(buildInAppNotReadyMessage())
                return@launch
            }

            if (pb.isPlaying) {
                sdkController.pause()
                apiClient.pause(deviceId = inAppDeviceId)
                _uiState.update { st -> st.copy(playback = st.playback.copy(isPlaying = false)) }
                _unifiedPlaybackState.update { it.copy(isPlaying = false) }
            } else {
                if (pb.currentTrackUri.isNullOrBlank() && activeQueue.isNotEmpty()) {
                    playSpotifyTracks(activeQueue, activeIndex.coerceAtLeast(0), pb.shuffleEnabled)
                    return@launch
                }
                sdkController.resume()
                val res = apiClient.play(deviceId = inAppDeviceId)
                res.onSuccess {
                    _uiState.update { st -> st.copy(playback = st.playback.copy(isPlaying = true, errorMessage = null)) }
                    _unifiedPlaybackState.update { it.copy(isPlaying = true, playbackError = null) }
                }.onFailure { err ->
                    failInAppPlayback(err.message ?: "Could not resume in-app Spotify playback.")
                }
            }
        }
    }

    fun pauseIfPlaying() {
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        if (!_uiState.value.playback.isPlaying) return
        scope.launch {
            sdkController.pause()
            val inAppId = _uiState.value.playback.sdkDeviceId
            if (!inAppId.isNullOrBlank()) {
                apiClient.pause(deviceId = inAppId)
            }
            _uiState.update { st -> st.copy(playback = st.playback.copy(isPlaying = false)) }
            _unifiedPlaybackState.update { it.copy(isPlaying = false) }
        }
    }

    fun skipNext() {
        lastManualActionMs = System.currentTimeMillis()
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        if (activeQueue.isNotEmpty() && activeIndex in activeQueue.indices) {
            val nextIdx = if (activeIndex + 1 < activeQueue.size) activeIndex + 1 else 0
            playSpotifyTracks(activeQueue, nextIdx, false)
            return
        }
        scope.launch {
            val inAppId = awaitInAppDeviceId(maxWaitMs = 2_000L) ?: return@launch
            sdkController.nextTrack()
            apiClient.skipNext(deviceId = inAppId)
        }
    }

    fun skipPrevious() {
        lastManualActionMs = System.currentTimeMillis()
        interTrackGapJob?.cancel()
        interTrackGapJob = null
        val currentPos = _unifiedPlaybackState.value.positionMs
        if (currentPos > 3_500L) {
            seekTo(0L)
            return
        }
        if (activeQueue.isNotEmpty() && activeIndex in activeQueue.indices) {
            val prevIdx = if (activeIndex - 1 >= 0) activeIndex - 1 else activeQueue.lastIndex
            playSpotifyTracks(activeQueue, prevIdx, false)
            return
        }
        scope.launch {
            val inAppId = awaitInAppDeviceId(maxWaitMs = 2_000L) ?: return@launch
            sdkController.previousTrack()
            apiClient.skipPrevious(deviceId = inAppId)
        }
    }

    fun seekTo(positionMs: Long) {
        val pb = _uiState.value.playback
        val clamped = positionMs.coerceIn(0L, pb.durationMs.coerceAtLeast(0L))
        _uiState.update { st -> st.copy(playback = st.playback.copy(positionMs = clamped)) }
        _unifiedPlaybackState.update { it.copy(positionMs = clamped) }
        scope.launch {
            val inAppId = _uiState.value.playback.sdkDeviceId
            if (_uiState.value.playback.isInAppSdkReady) {
                sdkController.seek(clamped)
            }
            if (!inAppId.isNullOrBlank()) {
                apiClient.seek(positionMs = clamped, deviceId = inAppId)
            }
        }
    }

    fun toggleShuffle() {
        val next = !_uiState.value.playback.shuffleEnabled
        _uiState.update { st -> st.copy(playback = st.playback.copy(shuffleEnabled = next)) }
        _unifiedPlaybackState.update { it.copy(shuffleEnabled = next) }
        scope.launch {
            val inAppId = _uiState.value.playback.sdkDeviceId
            if (!inAppId.isNullOrBlank()) {
                apiClient.setShuffle(enabled = next, deviceId = inAppId)
            }
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.playback.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _uiState.update { st -> st.copy(playback = st.playback.copy(repeatMode = next)) }
        _unifiedPlaybackState.update { it.copy(repeatMode = next) }
        scope.launch {
            val inAppId = _uiState.value.playback.sdkDeviceId
            if (!inAppId.isNullOrBlank()) {
                val apiState = when (next) {
                    RepeatMode.OFF -> "off"
                    RepeatMode.ALL -> "context"
                    RepeatMode.ONE -> "track"
                }
                apiClient.setRepeatMode(state = apiState, deviceId = inAppId)
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        if (index in activeQueue.indices) {
            playSpotifyTracks(activeQueue, index, false)
        }
    }

    fun removeFromQueue(index: Int) {
        if (index !in activeQueue.indices || activeQueue.size <= 1) return
        val mutable = activeQueue.toMutableList()
        mutable.removeAt(index)
        activeQueue = mutable
        if (index < activeIndex) {
            activeIndex = (activeIndex - 1).coerceAtLeast(0)
        } else if (activeIndex >= activeQueue.size) {
            activeIndex = activeQueue.lastIndex
        }
        _unifiedPlaybackState.update { it.copy(queue = activeQueue, currentIndex = activeIndex) }
    }

    fun playNextInQueue(track: TrackEntity) {
        if (!track.isSpotifyTrack) return
        if (activeQueue.isEmpty()) {
            playSpotifyTracks(listOf(track), 0, false)
            return
        }
        val insertIdx = (activeIndex + 1).coerceIn(0, activeQueue.size)
        val mutable = activeQueue.toMutableList()
        mutable.add(insertIdx, track)
        activeQueue = mutable
        _unifiedPlaybackState.update { it.copy(queue = activeQueue) }
    }

    fun appendToQueue(track: TrackEntity) {
        if (!track.isSpotifyTrack) return
        if (activeQueue.isEmpty()) {
            playSpotifyTracks(listOf(track), 0, false)
            return
        }
        activeQueue = activeQueue + track
        _unifiedPlaybackState.update { it.copy(queue = activeQueue) }
    }

    private suspend fun awaitInAppDeviceId(maxWaitMs: Long = 6_000L): String? {
        val immediate = _uiState.value.playback.sdkDeviceId
        if (!immediate.isNullOrBlank()) return immediate

        var waited = 0L
        while (waited < maxWaitMs) {
            val pb = _uiState.value.playback
            if (!pb.sdkDeviceId.isNullOrBlank()) return pb.sdkDeviceId
            if (pb.sdkState == SpotifySdkConnectionState.ERROR) return null
            delay(250L)
            waited += 250L
        }
        return _uiState.value.playback.sdkDeviceId?.takeIf { it.isNotBlank() }
    }

    private fun buildInAppNotReadyMessage(): String {
        val pb = _uiState.value.playback
        return when {
            !_uiState.value.session.isPremium && _uiState.value.session.userProduct.isNotBlank() ->
                "Spotify Premium is required for in-app playback."
            !pb.errorMessage.isNullOrBlank() -> pb.errorMessage
            else -> "In-app Spotify player is still connecting. Make sure you have Spotify Premium and try again."
        }
    }

    private fun failInAppPlayback(message: String) {
        _uiState.update { st ->
            st.copy(
                playback = st.playback.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = message
                )
            )
        }
        _unifiedPlaybackState.update {
            it.copy(
                isPlaying = false,
                isBuffering = false,
                playbackError = message
            )
        }
        onNotify(message)
    }

    private fun resolveTrackEntityFromSdkEvent(event: SpotifySdkEvent.PlayerStateChanged): TrackEntity? {
        val uri = event.trackUri ?: return null
        val inQueue = activeQueue.firstOrNull { it.fileId == uri }
        if (inQueue != null) return inQueue
        val inLibrary = _spotifyTracks.value.firstOrNull { it.fileId == uri }
        if (inLibrary != null) return inLibrary
        val title = event.trackName ?: return null
        return TrackEntity(
            fileId = uri,
            fileName = title,
            title = title,
            artist = event.artistName ?: "Unknown Artist",
            albumArtist = (event.artistName ?: "Unknown Artist").substringBefore(",").trim(),
            album = event.albumName ?: "Spotify",
            genre = "Spotify",
            year = null,
            trackNumber = null,
            durationMs = event.durationMs,
            sizeBytes = 0L,
            mimeType = "audio/spotify",
            formatLabel = "SPOTIFY",
            audioSpecLabel = "Spotify",
            folderId = TrackEntity.SPOTIFY_FOLDER_LIBRARY,
            folderPath = "Spotify",
            artworkUrl = event.albumArtUrl,
            modifiedTime = "",
            tagsEnriched = true,
            isFavorite = _uiState.value.savedLibraryStatus[uri] == true,
            metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
            sourceType = TrackEntity.SOURCE_SPOTIFY,
            mediaUri = uri
        )
    }

    fun release() {
        interTrackGapJob?.cancel()
        positionTickerJob?.cancel()
        librarySyncJob?.cancel()
        catalogSearchJob?.cancel()
        homeFeedJob?.cancel()
        detailLoadJob?.cancel()
        sdkController.disconnect()
    }

    companion object {
        // Generous safety bounds so even massive libraries (20,000+ songs) paginate to full completion
        private const val MAX_PAGINATION_PAGES = 400
        private const val MAX_PLAYLIST_ITEM_PAGES = 100
        private const val MAX_ARTIST_DISCOGRAPHY_PAGES = 40
        private const val HOME_CORE_TIMEOUT_MS = 10_000L
        private const val HOME_ENRICH_TIMEOUT_MS = 8_000L
        private const val HOME_ENRICH_PACING_MS = 140L
        private const val ARTIST_CALL_TIMEOUT_MS = 10_000L
        private const val ARTIST_PAGINATION_PACING_MS = 90L
        private const val INTER_TRACK_GAP_MS = 650L
        private val MADE_FOR_YOU_KEYWORDS = listOf(
            "daily mix",
            "discover weekly",
            "release radar",
            "on repeat",
            "repeat rewind",
            "daylist",
            "time capsule",
            "your top songs",
            "mix",
            "blend",
            "made for",
            "this is"
        )

        internal data class ReconciledSavedAlbums(
            val albums: List<SpotifyAlbumItem>,
            val trackUris: Set<String>,
            val albumIds: Set<String>
        )

        /**
         * Reconciles freshly fetched saved albums with the prior hydrated snapshot:
         * - Complete fetch: replaces saved albums/tracks authoritatively.
         * - Partial fetch (page 0 succeeded, later page failed): merges fetched with prior so albums aren't lost.
         * - Failed fetch (offline/429/error on page 0): preserves prior saved albums/tracks intact.
         */
        internal fun reconcileSavedAlbumSets(
            previousAlbums: List<SpotifyAlbumItem>,
            previousTrackUris: Set<String>,
            previousAlbumIds: Set<String>,
            fetchedAlbums: List<SpotifyAlbumItem>,
            fetchedTrackUris: Set<String>,
            fetchedAlbumIds: Set<String>,
            fetchSucceeded: Boolean,
            fetchComplete: Boolean
        ): ReconciledSavedAlbums {
            return when {
                fetchComplete -> ReconciledSavedAlbums(
                    albums = fetchedAlbums.distinctBy { it.id },
                    trackUris = fetchedTrackUris.toSet(),
                    albumIds = fetchedAlbumIds.toSet()
                )
                fetchSucceeded -> ReconciledSavedAlbums(
                    albums = (fetchedAlbums + previousAlbums).distinctBy { it.id },
                    trackUris = previousTrackUris + fetchedTrackUris,
                    albumIds = previousAlbumIds + fetchedAlbumIds
                )
                else -> ReconciledSavedAlbums(
                    albums = previousAlbums,
                    trackUris = previousTrackUris,
                    albumIds = previousAlbumIds
                )
            }
        }

        fun SpotifyTrackItem.toUnifiedTrackEntity(
            isSaved: Boolean,
            isFromSavedAlbum: Boolean = false,
            year: Int? = null,
            genre: String = "Spotify"
        ): TrackEntity {
            val primaryArtist = artists.substringBefore(",").trim().ifBlank { artists }
            val resolvedAlbumArtist = albumArtist?.trim()?.takeIf { it.isNotBlank() } ?: primaryArtist
            return TrackEntity(
                fileId = uri,
                fileName = name,
                title = name,
                artist = artists,
                albumArtist = resolvedAlbumArtist,
                album = albumName.ifBlank { "Single" },
                genre = genre,
                year = year ?: releaseYear,
                trackNumber = trackNumber.takeIf { it > 0 },
                discNumber = discNumber.takeIf { it > 0 },
                durationMs = durationMs,
                sizeBytes = 0L,
                mimeType = "audio/spotify",
                formatLabel = "SPOTIFY",
                audioSpecLabel = "Spotify",
                folderId = if (isFromSavedAlbum) {
                    TrackEntity.SPOTIFY_FOLDER_SAVED_ALBUM
                } else {
                    TrackEntity.SPOTIFY_FOLDER_LIBRARY
                },
                folderPath = "Spotify",
                artworkUrl = albumArtUrl,
                modifiedTime = "",
                tagsEnriched = true,
                isFavorite = isSaved,
                metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                sourceType = TrackEntity.SOURCE_SPOTIFY,
                mediaUri = uri
            )
        }
    }
}
