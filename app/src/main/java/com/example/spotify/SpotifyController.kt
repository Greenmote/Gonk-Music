package com.example.spotify

import android.content.Context
import android.net.Uri
import com.example.data.local.SpotifyAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.repository.RepeatMode
import com.example.playback.PlaybackUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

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
        PlaybackUiState(outputDeviceName = "Kern Music (Spotify)")
    )
    val unifiedPlaybackState: StateFlow<PlaybackUiState> = _unifiedPlaybackState.asStateFlow()

    private var positionTickerJob: Job? = null
    private var librarySyncJob: Job? = null
    private var interTrackGapJob: Job? = null
    private var catalogSearchJob: Job? = null
    private var homeFeedJob: Job? = null
    private var detailLoadJob: Job? = null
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

    fun setGaplessPlaybackEnabled(enabled: Boolean) {
        gaplessPlaybackEnabled = enabled
        if (enabled) {
            interTrackGapJob?.cancel()
            interTrackGapJob = null
        }
    }

    fun setAudioQuality(quality: SpotifyAudioQuality) {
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
        startPlaybackTicker()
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
                    _unifiedPlaybackState.value = PlaybackUiState(outputDeviceName = "Kern Music (Spotify)")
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

    private fun startPlaybackTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = scope.launch {
            while (isActive) {
                delay(500L)
                val pb = _uiState.value.playback
                if (pb.isPlaying && pb.durationMs > 0L) {
                    val nextPos = (pb.positionMs + 500L).coerceAtMost(pb.durationMs)
                    _uiState.update { st ->
                        st.copy(playback = st.playback.copy(positionMs = nextPos))
                    }
                    _unifiedPlaybackState.update { u ->
                        u.copy(positionMs = nextPos)
                    }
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
            hasTransferredToInAppDevice = false
            rawCatalogTracks.clear()
            savedAlbumTrackUris.clear()
            savedAlbumIds.clear()
            albumYearsById.clear()
            artistGenresByName.clear()
            activeQueue = emptyList()
            activeIndex = -1
            _spotifyTracks.value = emptyList()
            _unifiedPlaybackState.value = PlaybackUiState(outputDeviceName = "Kern Music (Spotify)")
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
                            activeDeviceName = "Kern Music (In-App)",
                            errorMessage = null
                        )
                    )
                }
                _unifiedPlaybackState.update { it.copy(outputDeviceName = "Kern Music (Spotify)", playbackError = null) }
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
                            trackNumber = entity.trackNumber ?: 0
                        )
                    )
                }
                _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + cachedSavedMap) }
                _spotifyTracks.value = cached
            }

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
            syncUnifiedLibrary(force = true)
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

            // 1. ALL Saved Albums + all of their tracks FIRST so Albums & Artists populate immediately
            val collectedAlbums = mutableListOf<SpotifyAlbumItem>()
            val albumSavedMap = HashMap<String, Boolean>()
            var nextAlbumsUrl: String? = null
            var albumsTotal = 0
            var albumPages = 0
            while (albumPages < MAX_PAGINATION_PAGES && isActive) {
                val page = apiClient.getSavedAlbums(nextUrl = nextAlbumsUrl, limit = 50).getOrNull() ?: break
                if (albumPages == 0) {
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
                if (nextAlbumsUrl == null) break
                if (albumPages > 4) delay(40L)
            }

            // Expand any saved albums that had >50 tracks or missing inline tracks
            val albumsNeedingMore = collectedAlbums.filter {
                it.inlineTracks.isEmpty() || !it.inlineTracksNextUrl.isNullOrBlank()
            }
            for (album in albumsNeedingMore) {
                if (!isActive) break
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
            }
            _uiState.update { it.copy(savedAlbums = collectedAlbums.distinctBy { a -> a.id }) }
            // Replace saved album tracking sets authoritatively as soon as saved albums finish
            savedAlbumTrackUris.clear()
            savedAlbumTrackUris.addAll(freshSavedAlbumTrackUris)
            savedAlbumIds.clear()
            savedAlbumIds.addAll(freshSavedAlbumIds)
            mergeAndEmitProgress(freshCatalog, freshSavedAlbumTrackUris, freshSavedAlbumIds, likedSavedMap)

            // 2. ALL Liked Songs (paginated to completion)
            val collectedLiked = mutableListOf<SpotifyTrackItem>()
            var nextLikedUrl: String? = null
            var likedTotal = 0
            var likedPages = 0
            while (likedPages < MAX_PAGINATION_PAGES && isActive) {
                val res = apiClient.getLikedSongs(nextUrl = nextLikedUrl, limit = 50)
                val page = res.getOrNull() ?: break
                if (likedPages == 0) {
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
                if (nextLikedUrl == null) break
                if (likedPages > 6) delay(40L)
            }

            _uiState.update { st ->
                st.copy(
                    likedSongs = collectedLiked.distinctBy { it.uri },
                    likedSongsNextUrl = null,
                    likedSongsTotal = likedTotal.coerceAtLeast(collectedLiked.size),
                    savedLibraryStatus = st.savedLibraryStatus + likedSavedMap
                )
            }

            // 3. ALL Followed Artists (for genre metadata)
            val collectedArtists = mutableListOf<SpotifyArtistItem>()
            var nextArtistsUrl: String? = null
            var artistPages = 0
            while (artistPages < MAX_PAGINATION_PAGES && isActive) {
                val page = apiClient.getFollowedArtists(nextUrl = nextArtistsUrl, limit = 50).getOrNull() ?: break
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
            _uiState.update { st ->
                val followedMap = collectedArtists.associate { it.uri to true }
                st.copy(
                    followedArtists = collectedArtists.distinctBy { a -> a.id },
                    savedLibraryStatus = st.savedLibraryStatus + followedMap
                )
            }

            // 4. ALL Playlists + ALL items in each playlist (paginated to completion)
            val collectedPlaylists = mutableListOf<SpotifyPlaylistItem>()
            var nextPlaylistsUrl: String? = null
            var playlistPages = 0
            while (playlistPages < MAX_PAGINATION_PAGES && isActive) {
                val page = apiClient.getPlaylists(nextUrl = nextPlaylistsUrl, limit = 50).getOrNull() ?: break
                collectedPlaylists.addAll(page.items)
                nextPlaylistsUrl = page.nextUrl
                playlistPages++
                if (nextPlaylistsUrl == null) break
            }
            val uniquePlaylists = collectedPlaylists.distinctBy { it.id }
            _uiState.update { it.copy(playlists = uniquePlaylists) }
            // Refresh personalized Home feed once followed artists, saved albums & playlists are synced
            val currentHome = _uiState.value.homeFeed
            val shouldRefreshHome = !currentHome.hasLoaded ||
                currentHome.quickPicks.size < 4 ||
                (currentHome.madeForYouPlaylists.isEmpty() && uniquePlaylists.isNotEmpty())
            loadHomeFeed(force = shouldRefreshHome)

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

            // Replace catalog cleanly with the complete synced library & persist cache
            if (freshCatalog.isNotEmpty()) {
                rawCatalogTracks.clear()
                rawCatalogTracks.putAll(freshCatalog)
                savedAlbumTrackUris.clear()
                savedAlbumTrackUris.addAll(freshSavedAlbumTrackUris)
                savedAlbumIds.clear()
                savedAlbumIds.addAll(freshSavedAlbumIds)
                // Preserve authoritative Spotify Liked Songs status
                val authoritativeSaved = HashMap<String, Boolean>()
                freshCatalog.keys.forEach { uri ->
                    authoritativeSaved[uri] = likedSavedMap[uri] == true
                }
                _uiState.update { st ->
                    st.copy(savedLibraryStatus = st.savedLibraryStatus + albumSavedMap + authoritativeSaved)
                }
                rebuildUnifiedTrackEntities()
                libraryCache.save(_spotifyTracks.value)
            }

            _uiState.update {
                it.copy(
                    isLoadingLibrary = false,
                    syncProgressLabel = null,
                    syncProcessed = 0,
                    syncTotal = 0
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
     * Loads a full, authentic Spotify Home experience:
     * - Top 2x4 Quick Picks grid (Liked Songs + recent playlists/albums)
     * - Jump Back In (recently played playlists & albums)
     * - Made For You (Spotify mixes + "This Is [Top Artist]" official playlists)
     * - Popular Radio & Mixes ("[Top Artist] Radio" official playlists)
     * - Your Favorite Artists (short + medium term top artists + followed artists)
     * - New Releases For You (fresh drops from top/followed artists + global new releases)
     * - More Like [Top Artist] (genre-matched artists & albums)
     * - On Repeat (short-term top tracks) & Recently Played tracks
     * - Recently Saved Albums
     */
    fun loadHomeFeed(force: Boolean = false) {
        if (!_uiState.value.session.isAuthenticated) return
        val existing = _uiState.value.homeFeed
        if (!force && (existing.isLoading || (existing.hasLoaded && !existing.isEmpty))) return

        homeFeedJob?.cancel()
        homeFeedJob = scope.launch {
            _uiState.update { st ->
                st.copy(homeFeed = st.homeFeed.copy(isLoading = true, errorMessage = null))
            }

            try {
                val (recentRes, topTracksShortRes, topArtistsShortRes, topArtistsMedRes, browseNewRes) = coroutineScope {
                    val dRecent = async { apiClient.getRecentlyPlayedWithContexts(limit = 30) }
                    val dTopTracks = async { apiClient.getUserTopTracks(limit = 15, timeRange = "short_term") }
                    val dTopArtistsShort = async { apiClient.getUserTopArtists(limit = 12, timeRange = "short_term") }
                    val dTopArtistsMed = async { apiClient.getUserTopArtists(limit = 12, timeRange = "medium_term") }
                    val dNewReleases = async { apiClient.getNewReleases(limit = 10) }
                    HomeFetchBundle(
                        recent = dRecent.await(),
                        topTracksShort = dTopTracks.await(),
                        topArtistsShort = dTopArtistsShort.await(),
                        topArtistsMed = dTopArtistsMed.await(),
                        browseNew = dNewReleases.await()
                    )
                }

                val recentPayload = recentRes.getOrNull() ?: SpotifyRecentlyPlayedResponse()
                val recentTracks = recentPayload.tracks
                val recentContextUris = recentPayload.contextUris

                var topTracks = topTracksShortRes.getOrNull().orEmpty()
                if (topTracks.size < 6) {
                    val medTracks = apiClient.getUserTopTracks(limit = 15, timeRange = "medium_term").getOrNull().orEmpty()
                    topTracks = (topTracks + medTracks).distinctBy { it.uri }
                }

                val topArtistsShort = topArtistsShortRes.getOrNull().orEmpty()
                val topArtistsMed = topArtistsMedRes.getOrNull().orEmpty()
                val mergedTopArtists = (topArtistsShort + topArtistsMed)
                    .distinctBy { it.id }
                    .ifEmpty { _uiState.value.followedArtists.take(15) }

                val browseNew = browseNewRes.getOrNull().orEmpty()

                val needsReconnect = listOf(recentRes, topTracksShortRes, topArtistsShortRes).any { res ->
                    val msg = res.exceptionOrNull()?.message.orEmpty()
                    msg.contains("403", ignoreCase = true) ||
                        msg.contains("scope", ignoreCase = true) ||
                        msg.contains("Forbidden", ignoreCase = true)
                }

                val snapshot = _uiState.value
                val syncedPlaylists = snapshot.playlists
                val syncedPlaylistsById = syncedPlaylists.associateBy { it.id }
                val savedAlbums = snapshot.savedAlbums
                val savedAlbumsById = savedAlbums.associateBy { it.id }

                // Resolve recently-played playlist context URIs (matching synced playlists first, then fetching up to 3 external ones)
                val recentPlaylistIds = recentContextUris.mapNotNull { SpotifyApiClient.extractPlaylistIdFromUri(it) }.distinct()
                val missingPlaylistIds = recentPlaylistIds.filter { it !in syncedPlaylistsById }.take(3)
                val fetchedRecentPlaylists = coroutineScope {
                    missingPlaylistIds.map { plId ->
                        async { apiClient.getPlaylistSummary(plId).getOrNull() }
                    }.mapNotNull { it.await() }
                }
                val resolvedPlaylistsById = syncedPlaylistsById + fetchedRecentPlaylists.associateBy { it.id }
                val recentPlaylists = recentPlaylistIds.mapNotNull { resolvedPlaylistsById[it] }

                // Extract recently played albums directly from recent tracks (preserving most-recent-first order)
                val recentAlbums = recentTracks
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

                // Build authentic Spotify 2x4 Quick Picks Grid (up to 8 shortcuts)
                val quickPicks = buildList {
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
                    // Interleave recently played playlists and albums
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
                    // Fill remaining slots with top user playlists & saved albums
                    syncedPlaylists.forEach { pl ->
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
                    savedAlbums.forEach { alb ->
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
                    mergedTopArtists.forEach { artist ->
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

                // Build authentic Jump Back In horizontal carousel (recently played playlists + albums + saved albums)
                val jumpBackIn = buildList {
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

                // Derive Made For You mixes from synced Spotify playlists
                val localMadeForYou = syncedPlaylists.filter { pl ->
                    pl.ownerName.equals("Spotify", ignoreCase = true) ||
                        MADE_FOR_YOU_KEYWORDS.any { kw -> pl.name.contains(kw, ignoreCase = true) }
                }

                // Fetch enrichment in parallel:
                // 1) Fresh releases from top/followed artists (first page of 4 releases each)
                // 2) Official Spotify "This Is [Artist]" and "[Artist] Radio" playlists for top artists
                // 3) "More like [Top Artist]" genre-matched artists & albums (up to 2 shelves)
                val releaseSeeds = (mergedTopArtists + snapshot.followedArtists).distinctBy { it.id }.take(6)
                val radioSeeds = mergedTopArtists.take(4)
                val moreLikeSeeds = mergedTopArtists.filter { it.genres.isNotEmpty() }.take(2)

                val (artistFreshReleases, thisIsPlaylists, radioPlaylists, moreLikeShelves) = coroutineScope {
                    val dReleases = releaseSeeds.map { artist ->
                        async {
                            apiClient.getArtistAlbums(
                                artistId = artist.id,
                                limit = 4,
                                maxPages = 1,
                                includeGroups = "album,single"
                            ).getOrNull().orEmpty()
                        }
                    }
                    val dThisIs = radioSeeds.take(3).map { artist ->
                        async {
                            apiClient.searchPlaylists("This Is ${artist.name}", limit = 3).getOrNull().orEmpty()
                                .firstOrNull { pl ->
                                    pl.name.contains("This Is", ignoreCase = true) &&
                                        pl.name.contains(artist.name, ignoreCase = true)
                                }
                        }
                    }
                    val dRadios = radioSeeds.map { artist ->
                        async {
                            apiClient.searchPlaylists("${artist.name} Radio", limit = 4).getOrNull().orEmpty()
                                .firstOrNull { pl ->
                                    pl.name.contains("Radio", ignoreCase = true) &&
                                        (pl.ownerName.equals("Spotify", ignoreCase = true) ||
                                            pl.name.contains(artist.name, ignoreCase = true))
                                }
                        }
                    }
                    val dMoreLike = moreLikeSeeds.map { seed ->
                        async {
                            val primaryGenre = seed.genres.first()
                            val pair = apiClient.searchSimilarByGenre(primaryGenre, limit = 8).getOrNull()
                            if (pair != null) {
                                val similarArtists = pair.first.filterNot { it.id == seed.id }.take(8)
                                val similarAlbums = pair.second
                                    .filterNot { it.artists.equals(seed.name, ignoreCase = true) }
                                    .take(8)
                                SpotifyBecauseYouListenShelf(
                                    seedArtistName = seed.name,
                                    seedArtistImageUrl = seed.imageUrl,
                                    artists = similarArtists,
                                    albums = similarAlbums
                                )
                            } else {
                                null
                            }
                        }
                    }
                    Quad(
                        dReleases.flatMap { it.await() },
                        dThisIs.mapNotNull { it.await() },
                        dRadios.mapNotNull { it.await() },
                        dMoreLike.mapNotNull { it.await() }.filterNot { it.isEmpty }
                    )
                }

                val madeForYouFinal = (localMadeForYou + thisIsPlaylists)
                    .distinctBy { it.id }
                    .ifEmpty { syncedPlaylists.take(8) }
                val madeForYouIds = madeForYouFinal.map { it.id }.toSet()
                val radioFinal = radioPlaylists
                    .distinctBy { it.id }
                    .filterNot { it.id in madeForYouIds }

                val combinedReleases = (artistFreshReleases + browseNew)
                    .distinctBy { "${it.name.trim().lowercase()}::${it.artists.trim().lowercase()}" }
                    .sortedByDescending { it.releaseDate ?: it.releaseYear.orEmpty() }
                    .take(18)

                _uiState.update { st ->
                    st.copy(
                        homeFeed = SpotifyHomeFeed(
                            quickPicks = quickPicks,
                            jumpBackIn = jumpBackIn,
                            recentlyPlayedTracks = recentTracks,
                            topTracks = topTracks,
                            topArtists = mergedTopArtists,
                            madeForYouPlaylists = madeForYouFinal,
                            radioAndMixPlaylists = radioFinal,
                            newReleases = combinedReleases,
                            moreLikeShelves = moreLikeShelves,
                            recentlySavedAlbums = savedAlbums.take(12),
                            isLoading = false,
                            hasLoaded = true,
                            needsScopeReconnect = needsReconnect,
                            errorMessage = null
                        )
                    )
                }

                val urisToCheck = buildList {
                    recentTracks.forEach { add(it.uri) }
                    topTracks.forEach { add(it.uri) }
                    mergedTopArtists.forEach { add(it.uri) }
                    combinedReleases.forEach { add(it.uri) }
                }
                if (urisToCheck.isNotEmpty()) {
                    apiClient.checkLibraryContains(urisToCheck).onSuccess { statusMap ->
                        _uiState.update { st ->
                            st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                        }
                    }
                }
            } catch (e: Exception) {
                _uiState.update { st ->
                    st.copy(
                        homeFeed = st.homeFeed.copy(
                            isLoading = false,
                            hasLoaded = true,
                            errorMessage = e.localizedMessage ?: "Could not load Spotify Home."
                        )
                    )
                }
            }
        }
    }

    /**
     * Opens a full Spotify Artist page with profile details, Top Songs, Follow status,
     * and the artist's ENTIRE paginated discography (all studio albums, singles/EPs, and compilations),
     * streaming pages progressively into UI state as they arrive.
     */
    fun openArtistPage(artist: SpotifyArtistItem) {
        if (!_uiState.value.session.isAuthenticated) return
        detailLoadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedArtist = artist,
                selectedArtistTopTracks = emptyList(),
                selectedArtistAlbums = emptyList(),
                isLoadingDetail = true,
                isLoadingMoreArtistAlbums = true
            )
        }
        detailLoadJob = scope.launch {
            val (profile, topTracks, firstAlbumsPage, followMap) = coroutineScope {
                val dProfile = async {
                    if (artist.followers > 0 && artist.genres.isNotEmpty() && !artist.imageUrl.isNullOrBlank()) {
                        artist
                    } else {
                        apiClient.getArtist(artist.id).getOrNull() ?: artist
                    }
                }
                val dTop = async { apiClient.getArtistTopTracks(artist.id, artist.name).getOrNull().orEmpty() }
                val dFirstAlbums = async {
                    apiClient.getArtistAlbumsPage(
                        artistId = artist.id,
                        includeGroups = "album",
                        nextUrl = null,
                        limit = 50
                    ).getOrNull()
                }
                val dFollow = async { apiClient.checkLibraryContains(listOf(artist.uri)).getOrNull().orEmpty() }
                Quad(dProfile.await(), dTop.await(), dFirstAlbums.await(), dFollow.await())
            }

            var accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                emptyList(),
                firstAlbumsPage?.items.orEmpty()
            )
            _uiState.update { st ->
                st.copy(
                    selectedArtist = profile,
                    selectedArtistTopTracks = topTracks,
                    selectedArtistAlbums = accumulatedAlbums,
                    isLoadingDetail = false,
                    isLoadingMoreArtistAlbums = true,
                    savedLibraryStatus = st.savedLibraryStatus + followMap
                )
            }

            // Check top tracks saved status right away
            if (topTracks.isNotEmpty()) {
                apiClient.checkLibraryContains(topTracks.map { it.uri }).onSuccess { statusMap ->
                    _uiState.update { st -> st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap) }
                }
            }

            // Paginate remaining studio albums (up to 40 pages -> 400+ albums even on limit=10)
            var nextAlbumUrl = firstAlbumsPage?.nextUrl
            var albumPagesFetched = 1
            while (nextAlbumUrl != null && albumPagesFetched < MAX_ARTIST_DISCOGRAPHY_PAGES && isActive) {
                val pageRes = apiClient.getArtistAlbumsPage(
                    artistId = artist.id,
                    includeGroups = "album",
                    nextUrl = nextAlbumUrl,
                    limit = 50
                ).getOrNull() ?: break
                accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                    accumulatedAlbums,
                    pageRes.items
                )
                _uiState.update { st -> st.copy(selectedArtistAlbums = accumulatedAlbums) }
                nextAlbumUrl = pageRes.nextUrl
                albumPagesFetched++
            }

            // Now paginate ALL Singles, EPs & Compilations (up to 40 pages)
            var nextExtraUrl: String? = null
            var extraPagesFetched = 0
            while (extraPagesFetched < MAX_ARTIST_DISCOGRAPHY_PAGES && isActive) {
                val pageRes = apiClient.getArtistAlbumsPage(
                    artistId = artist.id,
                    includeGroups = "single,compilation",
                    nextUrl = nextExtraUrl,
                    limit = 50
                ).getOrNull() ?: break
                if (pageRes.items.isNotEmpty()) {
                    accumulatedAlbums = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(
                        accumulatedAlbums,
                        pageRes.items
                    )
                    _uiState.update { st -> st.copy(selectedArtistAlbums = accumulatedAlbums) }
                }
                nextExtraUrl = pageRes.nextUrl
                extraPagesFetched++
                if (nextExtraUrl == null) break
            }

            _uiState.update { st ->
                st.copy(
                    selectedArtistAlbums = accumulatedAlbums,
                    isLoadingDetail = false,
                    isLoadingMoreArtistAlbums = false
                )
            }

            val albumUris = accumulatedAlbums.map { it.uri }.distinct()
            if (albumUris.isNotEmpty() && isActive) {
                apiClient.checkLibraryContains(albumUris).onSuccess { statusMap ->
                    _uiState.update { st ->
                        st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
                    }
                }
            }
        }
    }

    /**
     * Opens a full Spotify Album page with cover art, Save/Saved Album state, and full paginated tracklist.
     */
    fun openAlbumPage(album: SpotifyAlbumItem) {
        if (!_uiState.value.session.isAuthenticated) return
        detailLoadJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAlbum = album,
                selectedAlbumTracks = album.inlineTracks,
                isLoadingDetail = true
            )
        }
        detailLoadJob = scope.launch {
            val fullAlbum = apiClient.getAlbum(album.id).getOrNull() ?: album
            val collectedTracks = mutableListOf<SpotifyTrackItem>()
            if (fullAlbum.inlineTracks.isNotEmpty()) {
                collectedTracks.addAll(fullAlbum.inlineTracks)
                var nextUrl = fullAlbum.inlineTracksNextUrl
                var page = 0
                while (nextUrl != null && page < 15 && isActive) {
                    val res = apiClient.getAlbumTracksPage(fullAlbum, nextUrl = nextUrl, limit = 50).getOrNull() ?: break
                    collectedTracks.addAll(res.items)
                    nextUrl = res.nextUrl
                    page++
                }
            } else {
                var nextUrl: String? = null
                var page = 0
                while (page < 15 && isActive) {
                    val res = apiClient.getAlbumTracksPage(fullAlbum, nextUrl = nextUrl, limit = 50).getOrNull() ?: break
                    collectedTracks.addAll(res.items)
                    nextUrl = res.nextUrl
                    page++
                    if (nextUrl == null) break
                }
            }

            val uniqueTracks = collectedTracks.distinctBy { it.uri }
            _uiState.update { st ->
                st.copy(
                    selectedAlbum = fullAlbum,
                    selectedAlbumTracks = uniqueTracks,
                    isLoadingDetail = false
                )
            }

            val uris = listOf(fullAlbum.uri) + uniqueTracks.map { it.uri }
            apiClient.checkLibraryContains(uris).onSuccess { statusMap ->
                _uiState.update { st ->
                    st.copy(savedLibraryStatus = st.savedLibraryStatus + statusMap)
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

    private data class HomeFetchBundle(
        val recent: Result<SpotifyRecentlyPlayedResponse>,
        val topTracksShort: Result<List<SpotifyTrackItem>>,
        val topArtistsShort: Result<List<SpotifyArtistItem>>,
        val topArtistsMed: Result<List<SpotifyArtistItem>>,
        val browseNew: Result<List<SpotifyAlbumItem>>
    )

    private data class HomeFetchBundle(
        val recent: Result<SpotifyRecentlyPlayedResponse>,
        val topTracksShort: Result<List<SpotifyTrackItem>>,
        val topArtistsShort: Result<List<SpotifyArtistItem>>,
        val topArtistsMed: Result<List<SpotifyArtistItem>>,
        val browseNew: Result<List<SpotifyAlbumItem>>
    )

    /**
     * Plays a queue of Spotify TrackEntities strictly inside Kern Music's in-app Web Playback SDK.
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
                    outputDeviceName = "Kern Music (Spotify)",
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
        val currentPos = _uiState.value.playback.positionMs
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
