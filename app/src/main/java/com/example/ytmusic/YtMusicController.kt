package com.example.ytmusic

import android.content.Context
import com.example.data.local.TrackEntity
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
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates YouTube Music InnerTube browsing, search, artist/album/playlist details,
 * authenticated library loading, cached stream URL resolution (with automatic expiration
 * refresh), full-length WebView IFrame fallback when YouTube enforces the 1:04 PO-token cap,
 * and up-next/radio queue fetching via the existing Media3 PlaybackController.
 */
class YtMusicController(
    context: Context,
    private val scope: CoroutineScope,
    private val onNotify: (String) -> Unit,
    private val onPlayResolvedTracks: (List<TrackEntity>, Int, Boolean) -> Unit,
    private val onStartWebPlayback: () -> Unit = {}
) {
    val authManager = YtMusicAuthManager(context.applicationContext)
    val client = InnerTubeClient(authManager)
    val webPlayerController = YtMusicWebPlayerController()
    val downloadManager = YtMusicDownloadManager(context.applicationContext)
    private val libraryCache = YtMusicLibraryCache(context.applicationContext)
    private val innerTubeXResolver = InnerTubeXStreamResolver(authManager)
    private val mediaNotificationManager = YtMusicMediaNotificationManager(
        context = context.applicationContext,
        scope = scope,
        onPlay = {
            val videoId = _webPlaybackState.value.currentTrack?.ytMusicVideoId
            if (!videoId.isNullOrBlank()) {
                webPlayerController.resumeOrReload(videoId, _webPlaybackState.value.positionMs)
            } else {
                webPlayerController.play()
            }
        },
        onPause = { webPlayerController.pause() },
        onNext = { skipNext() },
        onPrevious = {
            if (captureWebPositionMs() > 3_000L) seekWebTo(0L) else if (!skipPrevious()) seekWebTo(0L)
        },
        onSeekTo = { posMs -> seekWebTo(posMs) },
        onStop = {
            webPlayerController.stop()
            webPlayerController.setBackgroundAudioEnabled(false)
            dismissWebNotification()
        }
    )

    private val _uiState = MutableStateFlow(YtMusicUiState())
    val uiState: StateFlow<YtMusicUiState> = _uiState.asStateFlow()

    private val _webPlaybackState = MutableStateFlow(
        PlaybackUiState(outputDeviceName = "YouTube Music")
    )
    val webPlaybackState: StateFlow<PlaybackUiState> = _webPlaybackState.asStateFlow()

    private val _ytMusicTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
    val ytMusicTracks: StateFlow<List<TrackEntity>> = _ytMusicTracks.asStateFlow()

    private val _queueState = MutableStateFlow<Pair<List<TrackEntity>, Int>>(emptyList<TrackEntity>() to -1)
    val queueState: StateFlow<Pair<List<TrackEntity>, Int>> = _queueState.asStateFlow()

    private val discoveredTracksById = ConcurrentHashMap<String, TrackEntity>()
    private val streamCache = ConcurrentHashMap<String, YtMusicStreamInfo>()
    private val albumAudioIdCache = ConcurrentHashMap<String, String>()
    private var activeQueue: List<TrackEntity> = emptyList()
    private var activeQueueIndex: Int = -1
    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var libraryJob: Job? = null
    private var playJob: Job? = null
    private var precacheJob: Job? = null
    private var downloadJob: Job? = null
    private var positionTickerJob: Job? = null
    private var hasRetriedTransientError = false
    private var isForegroundActive = true
    private var lastSeekTargetMs: Long = -1L
    private var lastSeekAtElapsedMs: Long = 0L

    init {
        val blockPrefs = context.applicationContext.getSharedPreferences("ytmusic_stream_cache", Context.MODE_PRIVATE)
        val cachedBlockedUntil = blockPrefs.getLong("direct_blocked_until_ms", 0L)
        client.configureDirectStreamBlockCache(cachedBlockedUntil) { untilMs ->
            blockPrefs.edit().putLong("direct_blocked_until_ms", untilMs).apply()
        }
        val initialDownloads = downloadManager.getDownloadedTrackEntities()
        if (initialDownloads.isNotEmpty()) {
            initialDownloads.forEach { entity ->
                discoveredTracksById[entity.fileId] = entity
            }
            _ytMusicTracks.value = discoveredTracksById.values.toList()
            _uiState.update { it.copy(downloadedTrackIds = initialDownloads.map { t -> t.fileId }.toSet()) }
        }
        // Hydrate cached YouTube Music library, albums, artists, and tracks immediately on launch
        scope.launch {
            val cached = libraryCache.load()
            if (!cached.isEmpty) {
                cached.tracks.forEach { entity ->
                    if (!discoveredTracksById.containsKey(entity.fileId)) {
                        discoveredTracksById[entity.fileId] = entity
                    }
                }
                _ytMusicTracks.value = discoveredTracksById.values.toList()
                _uiState.update { st ->
                    if (st.library.hasLoaded) st
                    else st.copy(
                        library = st.library.copy(
                            likedSongs = st.library.likedSongs.ifEmpty { cached.likedSongs },
                            playlists = st.library.playlists.ifEmpty { cached.playlists },
                            albums = st.library.albums.ifEmpty { sortAlbumsByArtist(cached.albums) },
                            artists = st.library.artists.ifEmpty { cached.artists }
                        )
                    )
                }
            }
        }
        scope.launch {
            authManager.sessionFlow.collect { session ->
                val wasAuthed = _uiState.value.session.isAuthenticated
                _uiState.update { it.copy(session = session) }
                if (session.isAuthenticated && !wasAuthed) {
                    loadLibrary(force = true)
                    loadHome(force = true)
                }
            }
        }
    }

    fun setSetupScreenVisible(visible: Boolean) {
        _uiState.update { it.copy(showSetupScreen = visible) }
    }

    fun saveCookies(rawCookie: String) {
        scope.launch {
            authManager.saveCookies(rawCookie)
                .onSuccess { session ->
                    _uiState.update {
                        it.copy(
                            session = session.copy(lastAuthError = null),
                            showSetupScreen = false
                        )
                    }
                    onNotify("YouTube Music cookies saved.")
                    loadHome(force = true)
                    loadLibrary(force = true)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(session = it.session.copy(lastAuthError = err.message))
                    }
                }
        }
    }

    fun clearCookies() {
        scope.launch {
            authManager.clearCookies()
            streamCache.clear()
            discoveredTracksById.clear()
            _ytMusicTracks.value = emptyList()
            _uiState.update {
                it.copy(
                    session = it.session.copy(rawCookie = "", accountName = "", lastAuthError = null),
                    library = YtMusicLibraryState()
                )
            }
            onNotify("YouTube Music cookies cleared.")
        }
    }

    fun saveBaseUrl(baseUrl: String) {
        scope.launch {
            authManager.saveBaseUrl(baseUrl)
            onNotify("YouTube Music endpoint updated.")
        }
    }

    fun loadHome(force: Boolean = false) {
        val current = _uiState.value.homeFeed
        if (!force && (current.hasLoaded || current.isLoading)) return
        homeJob?.cancel()
        homeJob = scope.launch {
            _uiState.update {
                it.copy(homeFeed = it.homeFeed.copy(isLoading = true, errorMessage = null))
            }
            client.getHome()
                .onSuccess { (shelves, continuation) ->
                    _uiState.update {
                        it.copy(
                            homeFeed = YtMusicHomeFeed(
                                shelves = shelves,
                                continuation = continuation,
                                isLoading = false,
                                hasLoaded = true
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            homeFeed = it.homeFeed.copy(
                                isLoading = false,
                                errorMessage = err.message ?: "Failed to load YouTube Music home."
                            )
                        )
                    }
                }
        }
    }

    fun loadMoreHome() {
        val current = _uiState.value.homeFeed
        val token = current.continuation ?: return
        if (current.isLoadingMore) return
        scope.launch {
            _uiState.update {
                it.copy(homeFeed = it.homeFeed.copy(isLoadingMore = true))
            }
            client.getHome(continuation = token)
                .onSuccess { (moreShelves, nextToken) ->
                    _uiState.update { st ->
                        st.copy(
                            homeFeed = st.homeFeed.copy(
                                shelves = st.homeFeed.shelves + moreShelves,
                                continuation = nextToken,
                                isLoadingMore = false
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(homeFeed = it.homeFeed.copy(isLoadingMore = false))
                    }
                    onNotify(err.message ?: "Could not load more shelves.")
                }
        }
    }

    fun updateSearchQuery(query: String) {
        val trimmed = query.trim()
        val instantLocal = if (trimmed.isNotEmpty()) {
            rankAndMergeSuggestions(trimmed, emptyList())
        } else {
            emptyList()
        }
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchSuggestions = instantLocal,
                searchResults = if (trimmed.isEmpty()) YtMusicSearchResults(filter = it.searchFilter) else it.searchResults
            )
        }
        searchJob?.cancel()
        if (trimmed.isEmpty()) return
        searchJob = scope.launch {
            delay(120L)
            client.getSearchSuggestions(trimmed).onSuccess { remote ->
                val ranked = rankAndMergeSuggestions(trimmed, remote)
                _uiState.update { st ->
                    if (st.searchQuery.trim().equals(trimmed, ignoreCase = true)) {
                        st.copy(searchSuggestions = ranked)
                    } else st
                }
            }
            if (trimmed.length >= 2) {
                executeSearch(trimmed, _uiState.value.searchFilter)
            }
        }
    }

    private fun rankAndMergeSuggestions(query: String, remote: List<String>): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val lib = _uiState.value.library
        val libraryCandidates = LinkedHashSet<String>()
        lib.artists.forEach { if (it.name.isNotBlank()) libraryCandidates.add(it.name) }
        lib.albums.forEach { if (it.title.isNotBlank()) libraryCandidates.add(it.title) }
        lib.likedSongs.forEach { if (it.title.isNotBlank()) libraryCandidates.add(it.title) }
        lib.playlists.forEach { if (it.title.isNotBlank()) libraryCandidates.add(it.title) }

        val merged = LinkedHashMap<String, Pair<String, Int>>()
        fun score(text: String, fromLibrary: Boolean): Int {
            val lower = text.lowercase()
            val base = when {
                lower == q -> 0
                lower.startsWith(q) -> 2
                lower.split(' ', '-', '/', '(', ')').any { it.startsWith(q) } -> 4
                lower.contains(q) -> 6
                else -> 8
            }
            return if (fromLibrary) base else base + 1
        }

        libraryCandidates.forEach { candidate ->
            val lower = candidate.lowercase()
            if (lower.contains(q)) {
                merged.putIfAbsent(lower, candidate to score(candidate, fromLibrary = true))
            }
        }
        remote.forEach { candidate ->
            val lower = candidate.lowercase()
            val existing = merged[lower]
            val candidateScore = score(candidate, fromLibrary = false)
            if (existing == null || candidateScore < existing.second) {
                merged[lower] = candidate to (existing?.second?.let { minOf(it, candidateScore) } ?: candidateScore)
            }
        }

        return merged.values
            .sortedWith(compareBy({ it.second }, { it.first.length }))
            .map { it.first }
            .take(MAX_SEARCH_SUGGESTIONS)
    }

    fun selectSearchFilter(filter: YtMusicSearchFilter) {
        _uiState.update { it.copy(searchFilter = filter) }
        val q = _uiState.value.searchQuery.trim()
        if (q.isNotEmpty()) {
            searchJob?.cancel()
            searchJob = scope.launch { executeSearch(q, filter) }
        }
    }

    fun submitSearch(query: String) {
        val trimmed = query.trim()
        _uiState.update { it.copy(searchQuery = query, searchSuggestions = emptyList()) }
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        searchJob = scope.launch {
            executeSearch(trimmed, _uiState.value.searchFilter)
        }
    }

    private suspend fun executeSearch(query: String, filter: YtMusicSearchFilter) {
        _uiState.update {
            it.copy(
                searchResults = it.searchResults.copy(
                    query = query,
                    filter = filter,
                    isLoading = true,
                    errorMessage = null
                )
            )
        }
        client.search(query, filter)
            .onSuccess { results ->
                _uiState.update { it.copy(searchResults = results) }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        searchResults = YtMusicSearchResults(
                            query = query,
                            filter = filter,
                            isLoading = false,
                            errorMessage = err.message ?: "Search failed."
                        )
                    )
                }
            }
    }

    fun openArtist(browseId: String) {
        detailJob?.cancel()
        detailJob = scope.launch {
            _uiState.update {
                it.copy(
                    selectedArtist = null,
                    isLoadingDetail = true,
                    detailError = null
                )
            }
            client.getArtist(browseId)
                .onSuccess { page ->
                    _uiState.update { it.copy(selectedArtist = page, isLoadingDetail = false) }
                    // Lazily hydrate ALL albums and singles if the artist has a full discography page
                    if (!page.albumsBrowseId.isNullOrBlank()) {
                        launch {
                            client.getArtistDiscography(
                                browseId = page.albumsBrowseId,
                                params = page.albumsParams,
                                artistName = page.name,
                                artistBrowseId = page.browseId
                            ).onSuccess { allAlbums ->
                                if (allAlbums.isNotEmpty()) {
                                    _uiState.update { st ->
                                        val cur = st.selectedArtist
                                        if (cur?.browseId == page.browseId) {
                                            st.copy(
                                                selectedArtist = cur.copy(
                                                    albums = (cur.albums + allAlbums).distinctBy { it.browseId }
                                                )
                                            )
                                        } else st
                                    }
                                }
                            }
                        }
                    }
                    if (!page.singlesBrowseId.isNullOrBlank()) {
                        launch {
                            client.getArtistDiscography(
                                browseId = page.singlesBrowseId,
                                params = page.singlesParams,
                                artistName = page.name,
                                artistBrowseId = page.browseId
                            ).onSuccess { allSingles ->
                                if (allSingles.isNotEmpty()) {
                                    _uiState.update { st ->
                                        val cur = st.selectedArtist
                                        if (cur?.browseId == page.browseId) {
                                            st.copy(
                                                selectedArtist = cur.copy(
                                                    singles = (cur.singles + allSingles).distinctBy { it.browseId }
                                                )
                                            )
                                        } else st
                                    }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            detailError = err.message ?: "Could not load artist."
                        )
                    }
                }
        }
    }

    fun openAlbum(browseId: String) {
        detailJob?.cancel()
        detailJob = scope.launch {
            _uiState.update {
                it.copy(
                    selectedAlbum = null,
                    isLoadingDetail = true,
                    detailError = null
                )
            }
            client.getAlbum(browseId)
                .onSuccess { page ->
                    val isSaved = _uiState.value.library.albums.any { it.browseId == page.browseId }
                    if (isSaved) {
                        publishSavedAlbumTracks(page)
                    }
                    _uiState.update { it.copy(selectedAlbum = page, isLoadingDetail = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            detailError = err.message ?: "Could not load album."
                        )
                    }
                }
        }
    }

    fun openPlaylist(playlistId: String) {
        detailJob?.cancel()
        detailJob = scope.launch {
            _uiState.update {
                it.copy(
                    selectedPlaylist = null,
                    isLoadingDetail = true,
                    detailError = null
                )
            }
            client.getPlaylist(playlistId)
                .onSuccess { page ->
                    _uiState.update { it.copy(selectedPlaylist = page, isLoadingDetail = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingDetail = false,
                            detailError = err.message ?: "Could not load playlist."
                        )
                    }
                }
        }
    }

    fun loadMorePlaylist() {
        val current = _uiState.value.selectedPlaylist ?: return
        val token = current.continuation ?: return
        if (_uiState.value.isLoadingMorePlaylist) return
        scope.launch {
            _uiState.update { it.copy(isLoadingMorePlaylist = true) }
            client.getPlaylist(current.playlistId, continuation = token)
                .onSuccess { nextPage ->
                    _uiState.update { st ->
                        val merged = st.selectedPlaylist?.let { existing ->
                            existing.copy(
                                tracks = (existing.tracks + nextPage.tracks).distinctBy {
                                    it.playlistSetVideoId ?: it.videoId
                                },
                                continuation = nextPage.continuation
                            )
                        }
                        st.copy(selectedPlaylist = merged, isLoadingMorePlaylist = false)
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoadingMorePlaylist = false) }
                    onNotify(err.message ?: "Could not load more tracks.")
                }
        }
    }

    fun selectLibraryTab(tab: YtMusicLibrarySubTab) {
        _uiState.update { it.copy(library = it.library.copy(selectedTab = tab)) }
        if (tab == YtMusicLibrarySubTab.PODCASTS) {
            loadPodcasts(force = false)
            return
        }
        if (!_uiState.value.library.hasLoaded && _uiState.value.session.isAuthenticated) {
            loadLibrary(force = false)
        }
    }

    fun loadPodcasts(force: Boolean = false) {
        if (!_uiState.value.session.isAuthenticated) {
            _uiState.update {
                it.copy(
                    library = it.library.copy(
                        podcastShelves = emptyList(),
                        isLoadingPodcasts = false
                    )
                )
            }
            return
        }
        val lib = _uiState.value.library
        if (lib.isLoadingPodcasts) return
        if (!force && lib.podcastShelves.isNotEmpty()) return
        scope.launch {
            _uiState.update { it.copy(library = it.library.copy(isLoadingPodcasts = true)) }
            client.getPodcastsFeed()
                .onSuccess { shelves ->
                    _uiState.update {
                        it.copy(
                            library = it.library.copy(
                                podcastShelves = shelves,
                                isLoadingPodcasts = false
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(library = it.library.copy(isLoadingPodcasts = false))
                    }
                    onNotify(err.message ?: "Could not load followed podcasts.")
                }
        }
    }

    fun loadLibrary(force: Boolean = false) {
        if (!_uiState.value.session.isAuthenticated) {
            _uiState.update {
                it.copy(
                    library = it.library.copy(
                        isLoading = false,
                        errorMessage = "Add your YouTube Music cookies in Settings to load your personal library."
                    )
                )
            }
            return
        }
        if (!force && (_uiState.value.library.isLoading || _uiState.value.library.hasLoaded)) return
        libraryJob?.cancel()
        libraryJob = scope.launch {
            _uiState.update {
                it.copy(library = it.library.copy(isLoading = true, errorMessage = null))
            }
            coroutineScope {
                val likedDeferred = async { client.getAllLikedSongs() }
                val playlistsDeferred = async { client.getLibraryPlaylists() }
                val albumsDeferred = async { client.getLibraryAlbums() }
                val artistsDeferred = async { client.getLibraryArtists() }

                val likedRes = likedDeferred.await()
                val playlistsRes = playlistsDeferred.await()
                val albumsRes = albumsDeferred.await()
                val artistsRes = artistsDeferred.await()

                val firstError = likedRes.exceptionOrNull()
                    ?: playlistsRes.exceptionOrNull()
                    ?: albumsRes.exceptionOrNull()
                    ?: artistsRes.exceptionOrNull()

                val likedTracks = likedRes.getOrNull()
                val fetchedPlaylists = playlistsRes.getOrNull()
                val fetchedAlbums = albumsRes.getOrNull()
                val fetchedArtists = artistsRes.getOrNull()

                val previousLib = _uiState.value.library
                val resolvedLiked = likedTracks?.takeIf { it.isNotEmpty() } ?: previousLib.likedSongs
                val resolvedPlaylists = fetchedPlaylists?.takeIf { it.isNotEmpty() } ?: previousLib.playlists
                val resolvedAlbums = sortAlbumsByArtist(
                    fetchedAlbums?.takeIf { it.isNotEmpty() } ?: previousLib.albums
                )
                val resolvedArtists = fetchedArtists?.takeIf { it.isNotEmpty() } ?: previousLib.artists

                likedTracks?.forEach { track ->
                    val entity = track.toTrackEntity(isFavorite = true)
                    if (downloadManager.getLocalFileUri(entity.fileId) == null) {
                        discoveredTracksById[entity.fileId] = entity
                    }
                }
                _ytMusicTracks.value = discoveredTracksById.values.toList()

                val anySucceeded = likedRes.isSuccess || playlistsRes.isSuccess || albumsRes.isSuccess || artistsRes.isSuccess
                val updatedLib = previousLib.copy(
                    likedSongs = resolvedLiked,
                    likedSongsContinuation = null,
                    playlists = resolvedPlaylists,
                    albums = resolvedAlbums,
                    artists = resolvedArtists,
                    isLoading = false,
                    hasLoaded = anySucceeded,
                    errorMessage = if (!anySucceeded && resolvedAlbums.isEmpty() && resolvedArtists.isEmpty()) {
                        firstError?.message ?: "Failed to load YouTube Music library."
                    } else {
                        null
                    }
                )
                _uiState.update { it.copy(library = updatedLib) }
                if (anySucceeded) {
                    libraryCache.saveLibrary(updatedLib)
                    libraryCache.saveTracks(discoveredTracksById.values.toList())
                }

                // Hydrate tracks for ALL saved YTM albums so every saved album appears in unified Albums & Artists sections
                if (resolvedAlbums.isNotEmpty()) {
                    launch {
                        resolvedAlbums.chunked(5).forEach { batch ->
                            coroutineScope {
                                batch.map { album ->
                                    async {
                                        client.getAlbum(album.browseId).onSuccess { page ->
                                            publishSavedAlbumTracks(page)
                                        }
                                    }
                                }.forEach { it.await() }
                            }
                        }
                        libraryCache.saveTracks(discoveredTracksById.values.toList())
                    }
                }
            }
        }
    }

    fun toggleSaveAlbum(album: YtMusicAlbumPage) {
        if (!_uiState.value.session.isAuthenticated) {
            onNotify("Sign in to YouTube Music in Settings to save albums to your library.")
            return
        }
        val playlistId = album.audioPlaylistId?.takeIf { it.isNotBlank() }
        if (playlistId == null) {
            onNotify("Cannot update library status for \"${album.title}\" (missing album playlist ID).")
            return
        }
        val wasSaved = _uiState.value.library.albums.any { it.browseId == album.browseId }
        val targetSaved = !wasSaved

        // Optimistic update so UI & unified Albums list reflect change immediately
        if (targetSaved) {
            val summary = YtMusicAlbumItem(
                browseId = album.browseId,
                title = album.title,
                artists = album.artist.takeIf { it.isNotBlank() }?.let { listOf(YtMusicArtistRef(it)) }.orEmpty(),
                year = album.releaseYear,
                thumbnails = album.thumbnails
            )
            _uiState.update { st ->
                val updated = sortAlbumsByArtist(
                    listOf(summary) + st.library.albums.filterNot { it.browseId == album.browseId }
                )
                st.copy(library = st.library.copy(albums = updated))
            }
            publishSavedAlbumTracks(album)
        } else {
            _uiState.update { st ->
                val updated = st.library.albums.filterNot { it.browseId == album.browseId }
                st.copy(library = st.library.copy(albums = updated))
            }
            removeSavedAlbumTracks(album)
        }

        scope.launch {
            client.setAlbumSaved(playlistId, targetSaved)
                .onSuccess {
                    onNotify(
                        if (targetSaved) "Added \"${album.title}\" to YouTube Music library."
                        else "Removed \"${album.title}\" from YouTube Music library."
                    )
                }
                .onFailure { err ->
                    // Revert optimistic change
                    if (targetSaved) {
                        _uiState.update { st ->
                            st.copy(library = st.library.copy(albums = st.library.albums.filterNot { it.browseId == album.browseId }))
                        }
                        removeSavedAlbumTracks(album)
                    } else {
                        loadLibrary(force = true)
                    }
                    onNotify(err.message ?: "Could not update YouTube Music library.")
                }
        }
    }

    fun toggleLikeTrack(track: TrackEntity) {
        if (!_uiState.value.session.isAuthenticated) {
            onNotify("Sign in to YouTube Music in Settings to like songs.")
            return
        }
        val videoId = track.ytMusicVideoId?.takeIf { it.isNotBlank() } ?: return
        val wasLiked = track.isFavorite || _uiState.value.library.likedSongs.any { it.videoId == videoId }
        val targetLiked = !wasLiked

        // Optimistic update across likedSongs, unified library tracks, active queue, and web state
        val updatedEntity = track.copy(isFavorite = targetLiked)
        val existingInCache = discoveredTracksById[track.fileId]
        if (existingInCache != null) {
            discoveredTracksById[track.fileId] = existingInCache.copy(isFavorite = targetLiked)
        } else if (targetLiked) {
            discoveredTracksById[track.fileId] = updatedEntity
        }
        _ytMusicTracks.value = discoveredTracksById.values.toList()

        _uiState.update { st ->
            val nextLiked = if (targetLiked) {
                val existingItem = st.library.likedSongs.firstOrNull { it.videoId == videoId }
                    ?: YtMusicTrackItem(
                        videoId = videoId,
                        title = track.title,
                        artists = listOf(YtMusicArtistRef(track.artist)),
                        album = YtMusicAlbumRef(name = track.album),
                        thumbnails = track.artworkUrl?.let { listOf(YtMusicThumbnail(url = it)) }.orEmpty()
                    )
                listOf(existingItem) + st.library.likedSongs.filterNot { it.videoId == videoId }
            } else {
                st.library.likedSongs.filterNot { it.videoId == videoId }
            }
            st.copy(library = st.library.copy(likedSongs = nextLiked))
        }

        if (activeQueue.any { it.fileId == track.fileId }) {
            activeQueue = activeQueue.map { if (it.fileId == track.fileId) updatedEntity else it }
            _queueState.value = activeQueue to activeQueueIndex
        }
        if (_webPlaybackState.value.currentTrack?.fileId == track.fileId) {
            _webPlaybackState.update { it.copy(currentTrack = updatedEntity, queue = activeQueue) }
        }

        scope.launch {
            client.setSongLiked(videoId, targetLiked)
                .onSuccess {
                    onNotify(
                        if (targetLiked) "Liked \"${track.title}\" on YouTube Music."
                        else "Removed \"${track.title}\" from YouTube Music Liked Songs."
                    )
                }
                .onFailure { err ->
                    // Rollback optimistic change on failure
                    val revertedEntity = track.copy(isFavorite = wasLiked)
                    discoveredTracksById[track.fileId]?.let { existing ->
                        discoveredTracksById[track.fileId] = existing.copy(isFavorite = wasLiked)
                    }
                    _ytMusicTracks.value = discoveredTracksById.values.toList()
                    if (activeQueue.any { it.fileId == track.fileId }) {
                        activeQueue = activeQueue.map { if (it.fileId == track.fileId) revertedEntity else it }
                        _queueState.value = activeQueue to activeQueueIndex
                    }
                    if (_webPlaybackState.value.currentTrack?.fileId == track.fileId) {
                        _webPlaybackState.update { it.copy(currentTrack = revertedEntity, queue = activeQueue) }
                    }
                    loadLibrary(force = true)
                    onNotify(err.message ?: "Could not update liked status on YouTube Music.")
                }
        }
    }

    private fun startWebPlaybackForTrack(entity: TrackEntity, videoId: String) {
        onStartWebPlayback()
        _webPlaybackState.update {
            it.copy(
                currentTrack = entity,
                queue = activeQueue,
                currentIndex = activeQueueIndex.coerceAtLeast(0),
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = entity.durationMs,
                playbackError = null,
                outputDeviceName = "YouTube Music"
            )
        }
        webPlayerController.setBackgroundAudioEnabled(true)
        webPlayerController.setWebViewActive(true)
        webPlayerController.loadAndPlay(videoId)
        mediaNotificationManager.update(
            track = entity,
            isPlaying = false,
            isBuffering = true,
            positionMs = 0L,
            durationMs = entity.durationMs
        )
        precacheNextInQueue()
    }

    fun dismissWebNotification() {
        mediaNotificationManager.dismiss()
    }

    fun setForegroundActive(active: Boolean) {
        isForegroundActive = active
        val state = _webPlaybackState.value
        val keepAlive = state.isPlaying || state.isBuffering || _uiState.value.isResolvingStream
        webPlayerController.setBackgroundAudioEnabled(keepAlive)
        webPlayerController.setWebViewActive(active || keepAlive)
        webPlayerController.setPollingEnabled(active)
        updatePositionTicker(active && state.isPlaying)
    }

    fun onNetworkChanged(isOnline: Boolean) {
        if (!isOnline) return
        innerTubeXResolver.resetBackoff()
        val lib = _uiState.value.library
        if (_uiState.value.session.isAuthenticated &&
            (!lib.hasLoaded || lib.albums.isEmpty() || lib.artists.isEmpty())
        ) {
            loadLibrary(force = false)
        }
        val state = _webPlaybackState.value
        val videoId = state.currentTrack?.ytMusicVideoId
        if (!videoId.isNullOrBlank() && (state.isPlaying || state.isBuffering || !state.playbackError.isNullOrBlank())) {
            hasRetriedTransientError = false
            webPlayerController.setBackgroundAudioEnabled(true)
            webPlayerController.setWebViewActive(true)
            webPlayerController.loadAndPlay(videoId, state.positionMs)
        }
    }

    private fun updatePositionTicker(running: Boolean) {
        if (running) {
            if (positionTickerJob?.isActive == true) return
            positionTickerJob = scope.launch {
                while (true) {
                    delay(250L)
                    val st = _webPlaybackState.value
                    if (!st.isPlaying || !isForegroundActive) break
                    if (st.durationMs > 0L) {
                        val nextPos = (st.positionMs + 250L).coerceAtMost(st.durationMs)
                        if (nextPos != st.positionMs) {
                            _webPlaybackState.update { it.copy(positionMs = nextPos) }
                        }
                    }
                }
                positionTickerJob = null
            }
        } else {
            positionTickerJob?.cancel()
            positionTickerJob = null
        }
    }

    fun onWebPlayerEvent(event: YtMusicWebPlayerEvent) {
        when (event) {
            is YtMusicWebPlayerEvent.Ready -> Unit
            is YtMusicWebPlayerEvent.StateChanged -> {
                if (event.isPlaying) hasRetriedTransientError = false
                val nowElapsed = android.os.SystemClock.elapsedRealtime()
                val withinSeekWindow = lastSeekTargetMs >= 0L && (nowElapsed - lastSeekAtElapsedMs) < 2_500L
                val effectivePositionMs = if (
                    withinSeekWindow &&
                    (event.isBuffering || kotlin.math.abs(event.positionMs - lastSeekTargetMs) > 3_000L)
                ) {
                    lastSeekTargetMs
                } else {
                    if (withinSeekWindow && event.isPlaying && kotlin.math.abs(event.positionMs - lastSeekTargetMs) <= 3_000L) {
                        lastSeekTargetMs = -1L
                    }
                    event.positionMs
                }
                val keepAlive = event.isPlaying || event.isBuffering || (event.isEnded && activeQueueIndex + 1 <= activeQueue.lastIndex)
                webPlayerController.setBackgroundAudioEnabled(keepAlive)
                var currentTrackForNotif: TrackEntity? = null
                var durationForNotif = event.durationMs
                _webPlaybackState.update { st ->
                    val nextDuration = if (event.durationMs > 0L) event.durationMs else (st.currentTrack?.durationMs ?: st.durationMs)
                    currentTrackForNotif = st.currentTrack
                    durationForNotif = nextDuration
                    st.copy(
                        isPlaying = event.isPlaying,
                        isBuffering = event.isBuffering,
                        positionMs = effectivePositionMs,
                        durationMs = nextDuration,
                        playbackError = null
                    )
                }
                updatePositionTicker(isForegroundActive && event.isPlaying)
                mediaNotificationManager.update(
                    track = currentTrackForNotif,
                    isPlaying = event.isPlaying,
                    isBuffering = event.isBuffering,
                    positionMs = effectivePositionMs,
                    durationMs = durationForNotif
                )
                if (event.isEnded) {
                    lastSeekTargetMs = -1L
                    skipNext()
                }
            }
            is YtMusicWebPlayerEvent.Error -> {
                val state = _webPlaybackState.value
                val videoId = state.currentTrack?.ytMusicVideoId
                if (event.code == 5 && !videoId.isNullOrBlank() && !hasRetriedTransientError) {
                    hasRetriedTransientError = true
                    webPlayerController.loadAndPlay(videoId, state.positionMs)
                    return
                }
                updatePositionTicker(false)
                webPlayerController.setBackgroundAudioEnabled(false)
                mediaNotificationManager.dismiss()
                _webPlaybackState.update {
                    it.copy(isPlaying = false, isBuffering = false, playbackError = event.message)
                }
                onNotify(event.message)
            }
        }
    }

    fun toggleWebPlayPause() {
        val state = _webPlaybackState.value
        if (state.isPlaying) {
            updatePositionTicker(false)
            webPlayerController.pause()
        } else {
            val videoId = state.currentTrack?.ytMusicVideoId
            if (!videoId.isNullOrBlank()) {
                webPlayerController.resumeOrReload(videoId, state.positionMs)
            } else {
                webPlayerController.play()
            }
        }
    }

    fun pauseWebIfPlaying() {
        updatePositionTicker(false)
        if (_webPlaybackState.value.isPlaying || _webPlaybackState.value.isBuffering) {
            webPlayerController.pause()
        }
        mediaNotificationManager.dismiss()
    }

    fun seekWebTo(positionMs: Long) {
        val dur = _webPlaybackState.value.durationMs
        val maxTarget = if (dur > 2_000L) (dur - 1_500L).coerceAtLeast(0L) else Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, maxTarget)
        lastSeekTargetMs = clamped
        lastSeekAtElapsedMs = android.os.SystemClock.elapsedRealtime()
        _webPlaybackState.update { it.copy(positionMs = clamped) }
        webPlayerController.seekTo(clamped)
    }

    fun captureWebPositionMs(): Long = _webPlaybackState.value.positionMs

    private fun publishSavedAlbumTracks(page: YtMusicAlbumPage) {
        if (page.tracks.isEmpty()) return
        val albumArt = page.bestThumbnailUrl
        val albumArtist = page.artist.takeIf { it.isNotBlank() && !it.matches(Regex("^\\d{4}$")) }
        val yearInt = page.releaseYear?.filter { it.isDigit() }?.take(4)?.toIntOrNull()
        page.tracks.forEachIndexed { idx, track ->
            val fileId = track.toTrackEntity().fileId
            val existing = discoveredTracksById[fileId]
            val trackArtist = track.artists.firstOrNull()?.name
                ?.takeIf { it.isNotBlank() && !it.matches(Regex("^\\d{4}$")) }
                ?: albumArtist
                ?: track.artistDisplay
            val entity = track.toTrackEntity(isFavorite = existing?.isFavorite == true).copy(
                album = page.title.ifBlank { track.album?.name.orEmpty().ifBlank { "Album" } },
                artist = albumArtist ?: trackArtist,
                albumArtist = albumArtist ?: trackArtist,
                year = yearInt,
                trackNumber = idx + 1,
                folderId = TrackEntity.YTMUSIC_FOLDER_SAVED_ALBUM,
                artworkUrl = albumArt ?: track.bestThumbnailUrl
            )
            discoveredTracksById[fileId] = entity
        }
        _ytMusicTracks.value = discoveredTracksById.values.toList()
    }

    private fun removeSavedAlbumTracks(page: YtMusicAlbumPage) {
        val likedIds = _uiState.value.library.likedSongs.map { it.toTrackEntity().fileId }.toSet()
        page.tracks.forEach { track ->
            val fileId = track.toTrackEntity().fileId
            if (fileId in likedIds) {
                discoveredTracksById[fileId]?.let { existing ->
                    discoveredTracksById[fileId] = existing.copy(folderId = TrackEntity.YTMUSIC_FOLDER_LIBRARY)
                }
            } else {
                discoveredTracksById.remove(fileId)
            }
        }
        _ytMusicTracks.value = discoveredTracksById.values.toList()
    }

    suspend fun getValidStream(videoId: String, forceRefresh: Boolean = false): Result<YtMusicStreamInfo> {
        val cached = streamCache[videoId]
        if (!forceRefresh && cached != null && !cached.isExpiredOrExpiringSoon()) {
            return Result.success(cached)
        }
        // Skip InnerTubeX on the critical tap path when no GVS PO-token provider is configured
        // so cold-launch playback starts immediately (~0.5-0.8s) instead of waiting ~6s for a rejection.
        if (ENABLE_INNERTUBEX_WITHOUT_PO_TOKEN_PROVIDER) {
            val itxResult = innerTubeXResolver.resolveStream(videoId)
            if (itxResult.isSuccess) {
                val info = itxResult.getOrThrow()
                streamCache[videoId] = info
                return Result.success(info)
            }
        }
        return client.getPlaybackStream(videoId).onSuccess { info ->
            streamCache[videoId] = info
        }
    }

    private fun updateQueue(tracks: List<TrackEntity>, index: Int) {
        activeQueue = tracks
        activeQueueIndex = index
        _queueState.value = tracks to index
        precacheNextInQueue()
    }

    private fun precacheNextInQueue() {
        val nextTrack = activeQueue.getOrNull(activeQueueIndex + 1) ?: run {
            webPlayerController.clearPrecache()
            return
        }
        val nextVideoId = nextTrack.ytMusicVideoId ?: return
        if (downloadManager.getLocalFileUri(nextTrack.fileId) != null) {
            return
        }
        if (streamCache[nextVideoId]?.isExpiredOrExpiringSoon() == false) {
            return
        }
        precacheJob?.cancel()
        precacheJob = scope.launch {
            runCatching { getValidStream(nextVideoId, forceRefresh = false) }
        }
    }

    private fun publishPendingTrack(entity: TrackEntity) {
        onStartWebPlayback()
        _webPlaybackState.update {
            it.copy(
                currentTrack = entity,
                queue = activeQueue,
                currentIndex = activeQueueIndex.coerceAtLeast(0),
                isPlaying = false,
                isBuffering = true,
                positionMs = 0L,
                durationMs = entity.durationMs,
                playbackError = null,
                outputDeviceName = "YouTube Music"
            )
        }
    }

    fun downloadTrack(track: TrackEntity) {
        val videoId = track.ytMusicVideoId ?: return
        if (_uiState.value.downloadingTrackIds.contains(track.fileId)) return
        _uiState.update { it.copy(downloadingTrackIds = it.downloadingTrackIds + track.fileId) }
        scope.launch {
            val res = runCatching {
                val stream = getValidStream(videoId, forceRefresh = true).getOrThrow()
                downloadManager.downloadTrack(track, stream).getOrThrow()
            }
            _uiState.update { st ->
                st.copy(
                    downloadingTrackIds = st.downloadingTrackIds - track.fileId,
                    downloadedTrackIds = downloadManager.getDownloadedTrackIds()
                )
            }
            res.onSuccess { localUri ->
                val updated = track.copy(mediaUri = localUri, audioSpecLabel = "Offline")
                discoveredTracksById[track.fileId] = updated
                _ytMusicTracks.value = discoveredTracksById.values.toList()
                onNotify("Downloaded \"${track.title}\" for offline playback.")
            }.onFailure { err ->
                onNotify(err.message ?: "Could not download \"${track.title}\".")
            }
        }
    }

    fun downloadAlbumByBrowseId(browseId: String, albumTitle: String) {
        scope.launch {
            client.getAlbum(browseId)
                .onSuccess { page ->
                    val entities = page.tracks.map { it.toTrackEntity() }
                    downloadAlbum(page.title.ifBlank { albumTitle }, entities)
                }
                .onFailure { err ->
                    onNotify(err.message ?: "Could not load \"$albumTitle\" for offline download.")
                }
        }
    }

    fun downloadAlbum(albumName: String, tracks: List<TrackEntity>) {
        val ytmTracks = tracks.filter { it.isYtMusicTrack }
        if (ytmTracks.isEmpty()) return
        val pending = ytmTracks.filter { it.fileId !in _uiState.value.downloadedTrackIds }
        if (pending.isEmpty()) {
            onNotify("\"$albumName\" is already downloaded offline.")
            return
        }
        downloadJob?.cancel()
        downloadJob = scope.launch {
            var succeeded = 0
            var failed = 0
            for (track in pending) {
                val videoId = track.ytMusicVideoId ?: continue
                _uiState.update { it.copy(downloadingTrackIds = it.downloadingTrackIds + track.fileId) }
                val res = runCatching {
                    val stream = getValidStream(videoId, forceRefresh = true).getOrThrow()
                    downloadManager.downloadTrack(track, stream).getOrThrow()
                }
                _uiState.update { st ->
                    st.copy(
                        downloadingTrackIds = st.downloadingTrackIds - track.fileId,
                        downloadedTrackIds = downloadManager.getDownloadedTrackIds()
                    )
                }
                res.onSuccess { localUri ->
                    discoveredTracksById[track.fileId] = track.copy(mediaUri = localUri, audioSpecLabel = "Offline")
                    _ytMusicTracks.value = discoveredTracksById.values.toList()
                    succeeded++
                }.onFailure {
                    failed++
                }
            }
            val msg = when {
                succeeded > 0 && failed == 0 -> "Downloaded \"$albumName\" ($succeeded song${if (succeeded == 1) "" else "s"}) for offline playback."
                succeeded > 0 && failed > 0 -> "Downloaded $succeeded song${if (succeeded == 1) "" else "s"} from \"$albumName\"; $failed blocked by YouTube."
                else -> "YouTube blocked offline downloads for \"$albumName\"."
            }
            onNotify(msg)
        }
    }

    fun removeTrackDownload(track: TrackEntity) {
        if (downloadManager.removeDownload(track.fileId)) {
            _uiState.update { it.copy(downloadedTrackIds = downloadManager.getDownloadedTrackIds()) }
            discoveredTracksById[track.fileId]?.let { existing ->
                discoveredTracksById[track.fileId] = existing.copy(mediaUri = "", audioSpecLabel = "")
                _ytMusicTracks.value = discoveredTracksById.values.toList()
            }
            onNotify("Removed offline download for \"${track.title}\".")
        }
    }

    fun removeAlbumDownloads(albumName: String, tracks: List<TrackEntity>) {
        var removedCount = 0
        tracks.filter { it.isYtMusicTrack }.forEach { track ->
            if (downloadManager.removeDownload(track.fileId)) {
                removedCount++
                discoveredTracksById[track.fileId]?.let { existing ->
                    discoveredTracksById[track.fileId] = existing.copy(mediaUri = "", audioSpecLabel = "")
                }
            }
        }
        if (removedCount > 0) {
            _uiState.update { it.copy(downloadedTrackIds = downloadManager.getDownloadedTrackIds()) }
            _ytMusicTracks.value = discoveredTracksById.values.toList()
            onNotify("Removed $removedCount offline download${if (removedCount == 1) "" else "s"} from \"$albumName\".")
        }
    }

    /**
     * If a track is a music video (OMV/UGC), searches YouTube Music Songs for the official
     * studio album audio version (ATV) so we play clean album audio instead of video audio.
     */
    private suspend fun resolvePreferredAudioVideoId(track: YtMusicTrackItem): String {
        if (!track.isVideo || track.musicVideoType == "MUSIC_VIDEO_TYPE_ATV") {
            return track.videoId
        }
        albumAudioIdCache[track.videoId]?.let { return it }
        // Skip extra search round-trip when fast-pathing to the WebView player so song start is instant
        if (client.isDirectStreamBlocked()) {
            return track.videoId
        }
        val query = "${track.title} ${track.artistDisplay}".trim()
        val match = client.search(query, YtMusicSearchFilter.SONGS)
            .getOrNull()
            ?.items
            ?.mapNotNull { (it as? YtMusicShelfItem.Track)?.track }
            ?.firstOrNull { candidate ->
                !candidate.isVideo &&
                    candidate.title.equals(track.title, ignoreCase = true)
            }
            ?: client.search(query, YtMusicSearchFilter.SONGS)
                .getOrNull()
                ?.items
                ?.mapNotNull { (it as? YtMusicShelfItem.Track)?.track }
                ?.firstOrNull { candidate -> !candidate.isVideo }
        val resolvedId = match?.videoId ?: track.videoId
        albumAudioIdCache[track.videoId] = resolvedId
        return resolvedId
    }

    fun playTrack(track: YtMusicTrackItem, playlistId: String? = null) {
        if (!track.isPlayable) {
            onNotify("\"${track.title}\" is not available for playback.")
            return
        }
        playJob?.cancel()
        precacheJob?.cancel()
        val baseEntity = track.toTrackEntity()
        updateQueue(listOf(baseEntity), 0)
        publishPendingTrack(baseEntity)
        playJob = scope.launch {
            val offlineUri = downloadManager.getLocalFileUri(baseEntity.fileId)
            if (offlineUri != null) {
                val localEntity = baseEntity.copy(mediaUri = offlineUri, audioSpecLabel = "Offline")
                updateQueue(listOf(localEntity), 0)
                webPlayerController.stop()
                onPlayResolvedTracks(listOf(localEntity), 0, false)
                return@launch
            }
            _uiState.update { it.copy(isResolvingStream = true, playbackError = null) }
            val preferredVideoId = resolvePreferredAudioVideoId(track)
            getValidStream(preferredVideoId)
                .onSuccess { stream ->
                    _uiState.update { it.copy(isResolvingStream = false, playbackError = null) }
                    val entity = track.copy(videoId = preferredVideoId, isVideo = false).toTrackEntity(streamUrl = stream.url)
                    updateQueue(listOf(entity), 0)
                    if (stream.isPartialFallback) {
                        startWebPlaybackForTrack(entity, preferredVideoId)
                    } else {
                        webPlayerController.stop()
                        onPlayResolvedTracks(listOf(entity), 0, false)
                    }

                    // Fetch auto-play / radio queue asynchronously so Up Next & Next/Previous work
                    launch {
                        client.getUpNexts(preferredVideoId, playlistId).onSuccess { upNext ->
                            _uiState.update { it.copy(upNextQueue = upNext) }
                            val currentId = entity.fileId
                            val extra = upNext
                                .map { it.toTrackEntity() }
                                .filter { it.fileId != currentId }
                            if (activeQueue.getOrNull(activeQueueIndex)?.fileId == currentId && extra.isNotEmpty()) {
                                updateQueue(listOf(entity) + extra, 0)
                            }
                        }
                    }
                }
                .onFailure { err ->
                    val message = err.message ?: "Could not resolve audio stream for \"${track.title}\"."
                    _uiState.update { it.copy(isResolvingStream = false, playbackError = message) }
                    onNotify(message)
                }
        }
    }

    fun playTracks(tracks: List<YtMusicTrackItem>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) {
            val chosen = tracks.getOrNull(startIndex)
            val rest = tracks.filterIndexed { i, _ -> i != startIndex }.shuffled()
            if (chosen != null) listOf(chosen) + rest else tracks.shuffled()
        } else {
            tracks
        }
        val targetIndex = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        val firstTrack = ordered[targetIndex]

        playJob?.cancel()
        precacheJob?.cancel()
        val initialQueue = ordered.map { it.toTrackEntity() }
        val firstEntityPending = initialQueue[targetIndex]
        updateQueue(initialQueue, targetIndex)
        publishPendingTrack(firstEntityPending)
        playJob = scope.launch {
            val offlineUri = downloadManager.getLocalFileUri(firstEntityPending.fileId)
            if (offlineUri != null) {
                // Feed all consecutive offline-downloaded tracks to ExoPlayer for true 0ms gapless transitions
                val resolvedQueue = initialQueue.map { item ->
                    val uri = downloadManager.getLocalFileUri(item.fileId)
                    if (uri != null) item.copy(mediaUri = uri, audioSpecLabel = "Offline") else item
                }
                val contiguousOffline = resolvedQueue
                    .drop(targetIndex)
                    .takeWhile { it.mediaUri.startsWith("file://") }
                    .ifEmpty { listOf(resolvedQueue[targetIndex]) }
                updateQueue(resolvedQueue, targetIndex)
                webPlayerController.stop()
                onPlayResolvedTracks(contiguousOffline, 0, false)
                return@launch
            }
            _uiState.update { it.copy(isResolvingStream = true, playbackError = null) }
            val preferredVideoId = resolvePreferredAudioVideoId(firstTrack)
            getValidStream(preferredVideoId)
                .onSuccess { stream ->
                    _uiState.update {
                        it.copy(
                            isResolvingStream = false,
                            playbackError = null,
                            upNextQueue = ordered
                        )
                    }
                    val firstEntity = firstTrack.copy(videoId = preferredVideoId, isVideo = false).toTrackEntity(streamUrl = stream.url)
                    val fullQueue = ordered.mapIndexed { idx, item ->
                        if (idx == targetIndex) firstEntity else item.toTrackEntity()
                    }
                    updateQueue(fullQueue, targetIndex)
                    if (stream.isPartialFallback) {
                        startWebPlaybackForTrack(firstEntity, preferredVideoId)
                    } else {
                        webPlayerController.stop()
                        onPlayResolvedTracks(listOf(firstEntity), 0, false)
                    }
                }
                .onFailure { err ->
                    val message = err.message ?: "Could not play \"${firstTrack.title}\"."
                    _uiState.update { it.copy(isResolvingStream = false, playbackError = message) }
                    onNotify(message)
                }
        }
    }

    fun playTrackEntities(tracks: List<TrackEntity>, startIndex: Int = 0, shuffle: Boolean = false) {
        val ytmTracks = tracks.filter { it.isYtMusicTrack }
        if (ytmTracks.isEmpty()) return
        val requested = tracks.getOrNull(startIndex)
        val ordered = if (shuffle) {
            val chosen = requested?.takeIf { it.isYtMusicTrack } ?: ytmTracks.first()
            listOf(chosen) + ytmTracks.filterNot { it.fileId == chosen.fileId }.shuffled()
        } else {
            ytmTracks
        }
        val targetIndex = if (shuffle) {
            0
        } else {
            ordered.indexOfFirst { it.fileId == requested?.fileId }.coerceAtLeast(0)
        }
        updateQueue(ordered, targetIndex)
        playActiveQueueIndex(targetIndex)
    }

    fun skipNext(): Boolean {
        if (activeQueue.isEmpty()) return false
        val nextIndex = activeQueueIndex + 1
        if (nextIndex > activeQueue.lastIndex) return false
        updateQueue(activeQueue, nextIndex)
        playActiveQueueIndex(nextIndex)
        return true
    }

    fun skipPrevious(): Boolean {
        if (activeQueue.isEmpty()) return false
        val prevIndex = activeQueueIndex - 1
        if (prevIndex < 0) return false
        updateQueue(activeQueue, prevIndex)
        playActiveQueueIndex(prevIndex)
        return true
    }

    fun jumpToQueueIndex(index: Int): Boolean {
        if (index !in activeQueue.indices) return false
        updateQueue(activeQueue, index)
        playActiveQueueIndex(index)
        return true
    }

    fun removeFromQueue(index: Int): Boolean {
        if (index !in activeQueue.indices || activeQueue.size <= 1) return false
        val mutable = activeQueue.toMutableList()
        mutable.removeAt(index)
        val nextIdx = when {
            index < activeQueueIndex -> (activeQueueIndex - 1).coerceAtLeast(0)
            index == activeQueueIndex -> activeQueueIndex.coerceAtMost(mutable.lastIndex)
            else -> activeQueueIndex
        }
        updateQueue(mutable, nextIdx)
        if (index == activeQueueIndex) {
            playActiveQueueIndex(nextIdx)
        }
        return true
    }

    private fun playActiveQueueIndex(index: Int) {
        val selected = activeQueue.getOrNull(index) ?: return
        val videoId = selected.ytMusicVideoId ?: return
        playJob?.cancel()
        precacheJob?.cancel()
        publishPendingTrack(selected)
        val offlineUri = downloadManager.getLocalFileUri(selected.fileId)
        if (offlineUri != null) {
            val localEntity = selected.copy(mediaUri = offlineUri, audioSpecLabel = "Offline")
            webPlayerController.stop()
            onPlayResolvedTracks(listOf(localEntity), 0, false)
            return
        }
        playJob = scope.launch {
            _uiState.update { it.copy(isResolvingStream = true, playbackError = null) }
            getValidStream(videoId, forceRefresh = false)
                .onSuccess { stream ->
                    _uiState.update { it.copy(isResolvingStream = false, playbackError = null) }
                    val entity = selected.copy(mediaUri = stream.url)
                    if (stream.isPartialFallback) {
                        startWebPlaybackForTrack(entity, videoId)
                    } else {
                        webPlayerController.stop()
                        onPlayResolvedTracks(listOf(entity), 0, false)
                    }
                }
                .onFailure { err ->
                    val message = err.message ?: "Could not play \"${selected.title}\"."
                    _uiState.update { it.copy(isResolvingStream = false, playbackError = message) }
                    onNotify(message)
                }
        }
    }

    fun release() {
        homeJob?.cancel()
        searchJob?.cancel()
        detailJob?.cancel()
        libraryJob?.cancel()
        playJob?.cancel()
        precacheJob?.cancel()
        downloadJob?.cancel()
        positionTickerJob?.cancel()
        innerTubeXResolver.close()
        webPlayerController.stop()
        mediaNotificationManager.release()
    }

    companion object {
        // Flip to true once a real GVS PO-token TokenProvider (e.g. bgutil HTTP server) is wired in.
        private const val ENABLE_INNERTUBEX_WITHOUT_PO_TOKEN_PROVIDER = false
        private const val MAX_SEARCH_SUGGESTIONS = 16

        private val ALBUMS_BY_ARTIST_COMPARATOR = compareBy<YtMusicAlbumItem>(
            { it.artistDisplay.lowercase() },
            { it.title.lowercase() }
        )

        private fun sortAlbumsByArtist(albums: List<YtMusicAlbumItem>): List<YtMusicAlbumItem> =
            albums.sortedWith(ALBUMS_BY_ARTIST_COMPARATOR)
    }
}
