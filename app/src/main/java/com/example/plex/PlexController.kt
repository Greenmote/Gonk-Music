package com.example.plex

import android.content.Context
import android.net.Uri
import com.example.data.local.HOME_AUTO_REFRESH_INTERVAL_MS
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.data.local.TrackEntity
import com.example.data.repository.AlbumSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coordinates Plex Media Server login (Plex.tv PIN OAuth + Direct Server URL/Token),
 * full paginated music library sync, stream quality URL generation, and offline downloads
 * for single tracks and full albums.
 */
class PlexController(
    context: Context,
    private val scope: CoroutineScope,
    private val onNotify: (String) -> Unit = {},
    private val onConnectedSuccess: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val authManager = PlexAuthManager(appContext)
    private val apiClient = PlexApiClient()
    private val downloadManager = PlexDownloadManager(appContext)
    private val libraryCache = PlexLibraryCache(appContext)

    private val _uiState = MutableStateFlow(
        PlexUiState(
            downloadedTrackIds = downloadManager.getDownloadedTrackIds(),
            downloadedBytes = downloadManager.getTotalDownloadedBytes()
        )
    )
    val uiState: StateFlow<PlexUiState> = _uiState.asStateFlow()

    private val _rawTracks = MutableStateFlow<List<PlexTrackMetadata>>(emptyList())
    private val _audioQuality = MutableStateFlow(PlexAudioQuality.ORIGINAL)
    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    private val _downloadVersion = MutableStateFlow(0)

    private var pinPollingJob: Job? = null
    private var syncJob: Job? = null
    private var downloadJob: Job? = null
    private var reachabilityJob: Job? = null
    private var foregroundMonitorJob: Job? = null

    @Volatile
    private var saveOfflineLocally: Boolean = false

    @Volatile
    private var customOfflineFolderUri: String? = null

    /**
     * Reactive Plex library mapped into shared [TrackEntity] models.
     * Automatically updates stream URLs when quality changes and switches to local `file://` or
     * shared `content://` MediaStore URIs as soon as a song finishes downloading for offline playback.
     */
    val plexTracks: StateFlow<List<TrackEntity>> = combine(
        _rawTracks,
        _uiState,
        _audioQuality,
        _favoriteIds,
        _downloadVersion
    ) { rawTracks, state, quality, favoriteIds, _ ->
        val session = state.session
        if (!session.isConnected && state.downloadedTrackIds.isEmpty()) {
            return@combine emptyList()
        }
        val mappedFromLibrary = rawTracks.map { meta ->
            val localUri = downloadManager.getLocalFileUri(meta.fileId)
            val isOffline = !localUri.isNullOrBlank()
            val offlineQuality = if (isOffline) {
                downloadManager.getDownloadedQuality(meta.fileId) ?: PlexAudioQuality.ORIGINAL
            } else {
                null
            }
            val offlineFormat = if (isOffline) {
                downloadManager.getDownloadedFormat(meta.fileId) ?: PlexDownloadFormat.MP3
            } else {
                null
            }
            val mediaUri = localUri ?: PlexApiClient.buildStreamUrl(meta, quality, session)
            val artworkUrl = PlexApiClient.buildArtworkUrl(meta.thumbPath ?: meta.albumThumbPath, session)
            val isFav = favoriteIds.contains(meta.fileId) || ((meta.userRating ?: 0.0) >= 8.0)

            val isTranscodedAudio = if (isOffline) {
                offlineQuality != PlexAudioQuality.ORIGINAL
            } else {
                quality != PlexAudioQuality.ORIGINAL
            }

            val audioSpec = when {
                isOffline && offlineQuality == PlexAudioQuality.ORIGINAL ->
                    "Offline • ${meta.originalSpecLabel}"
                isOffline && offlineQuality != null ->
                    "Offline • ${(offlineFormat ?: PlexDownloadFormat.MP3).shortLabel} • ${offlineQuality.bitrateLabel}"
                quality == PlexAudioQuality.ORIGINAL ->
                    "${meta.originalSpecLabel} • Plex"
                else ->
                    "MP3 • ${quality.bitrateLabel} • Plex"
            }

            val activeFileExtension = when {
                isOffline && offlineQuality != PlexAudioQuality.ORIGINAL ->
                    (offlineFormat ?: PlexDownloadFormat.MP3).fileExtension
                !isOffline && quality != PlexAudioQuality.ORIGINAL -> "mp3"
                else -> PlexDownloadManager.sanitizeExtension(meta.container)
            }
            val activeMimeType = when {
                isOffline && offlineQuality != PlexAudioQuality.ORIGINAL ->
                    (offlineFormat ?: PlexDownloadFormat.MP3).mimeType
                !isOffline && quality != PlexAudioQuality.ORIGINAL -> "audio/mpeg"
                else -> mimeTypeForContainer(meta.container.ifBlank { meta.audioCodec })
            }

            TrackEntity(
                fileId = meta.fileId,
                fileName = "${meta.title}.$activeFileExtension",
                title = meta.title,
                artist = meta.artist,
                albumArtist = meta.albumArtist,
                album = meta.album,
                genre = meta.genre,
                year = meta.year,
                trackNumber = meta.trackNumber,
                discNumber = meta.discNumber,
                durationMs = meta.durationMs,
                sizeBytes = meta.sizeBytes,
                mimeType = activeMimeType,
                formatLabel = if (isOffline) "OFFLINE" else if (quality == PlexAudioQuality.ORIGINAL) meta.formatLabel else "MP3",
                audioSpecLabel = audioSpec,
                folderId = if (isOffline) TrackEntity.PLEX_FOLDER_OFFLINE else TrackEntity.PLEX_FOLDER_STREAM,
                folderPath = if (isOffline) {
                    "Plex • Offline"
                } else {
                    "Plex • ${session.serverName.ifBlank { meta.sectionTitle }}"
                },
                artworkUrl = artworkUrl,
                modifiedTime = meta.updatedAtSec.toString(),
                tagsEnriched = true,
                isFavorite = isFav,
                metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                sourceType = TrackEntity.SOURCE_PLEX,
                mediaUri = mediaUri
            )
        }
        val mappedIds = mappedFromLibrary.mapTo(hashSetOf()) { it.fileId }
        val orphanedOffline = downloadManager.getDownloadedFileDetails()
            .filter { it.trackFileId !in mappedIds }
            .map { detail ->
                val ext = detail.fileName.substringAfterLast('.', "mp3")
                val fallbackFmt = detail.fallbackFormatLabel.ifBlank { ext.uppercase() }
                TrackEntity(
                    fileId = detail.trackFileId,
                    fileName = detail.fileName,
                    title = detail.fallbackTitle.ifBlank { detail.fileName.substringBeforeLast('.') },
                    artist = detail.fallbackArtist.ifBlank { "Unknown Artist" },
                    albumArtist = detail.fallbackArtist.ifBlank { "Unknown Artist" },
                    album = detail.fallbackAlbum.ifBlank { "Offline Media" },
                    genre = "Plex Music",
                    year = null,
                    trackNumber = null,
                    discNumber = null,
                    durationMs = detail.fallbackDurationMs,
                    sizeBytes = detail.fileSizeBytes,
                    mimeType = PlexDownloadManager.mimeTypeForExtension(ext),
                    formatLabel = "OFFLINE",
                    audioSpecLabel = "Offline • $fallbackFmt",
                    folderId = TrackEntity.PLEX_FOLDER_OFFLINE,
                    folderPath = "Plex • Offline",
                    artworkUrl = null,
                    modifiedTime = "0",
                    tagsEnriched = true,
                    isFavorite = favoriteIds.contains(detail.trackFileId),
                    metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                    sourceType = TrackEntity.SOURCE_PLEX,
                    mediaUri = detail.localUri
                )
            }
        mappedFromLibrary + orphanedOffline
    }.flowOn(Dispatchers.Default).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val initialCacheLoaded = CompletableDeferred<Unit>()
    @Volatile
    private var cachedServerBaseUrl: String? = null

    init {
        PlexStreamCacheManager.init(appContext)
        scope.launch {
            try {
                val snapshot = libraryCache.loadLibrarySnapshot()
                val cachedFavorites = libraryCache.loadFavorites()
                cachedServerBaseUrl = snapshot.serverBaseUrl
                if (snapshot.tracks.isNotEmpty()) {
                    _rawTracks.value = snapshot.tracks
                }
                if (cachedFavorites.isNotEmpty()) {
                    _favoriteIds.value = cachedFavorites
                }
                refreshDownloadStats()
            } finally {
                initialCacheLoaded.complete(Unit)
            }
        }

        scope.launch {
            initialCacheLoaded.await()
            var initialized = false
            authManager.sessionFlow.collect { session ->
                val resolvedClientId = session.clientId.ifBlank { authManager.getOrCreateClientId() }
                val updated = session.copy(clientId = resolvedClientId)
                val previousServerUrl = _uiState.value.session.serverBaseUrl
                val wasConnected = _uiState.value.session.isConnected
                val isFirstEmission = !initialized
                val serverChangedAfterInit = initialized && previousServerUrl != updated.serverBaseUrl
                val cacheMatchesServer = _rawTracks.value.isNotEmpty() &&
                    (cachedServerBaseUrl.isNullOrBlank() ||
                        cachedServerBaseUrl.equals(updated.serverBaseUrl, ignoreCase = true))

                // If we switched to a different server after launch or cache belongs to another server, clear stale in-memory tracks
                if (updated.isConnected && !cacheMatchesServer && _rawTracks.value.isNotEmpty() && !cachedServerBaseUrl.isNullOrBlank()) {
                    _rawTracks.value = emptyList()
                }

                _uiState.update {
                    it.copy(
                        session = updated,
                        isServerReachable = when {
                            !updated.isConnected -> false
                            serverChangedAfterInit -> false
                            // On cold launch with cached Plex library, keep tracks visible immediately while ping confirms reachability
                            isFirstEmission && cacheMatchesServer -> true
                            else -> it.isServerReachable
                        }
                    )
                }

                if (updated.isConnected && (isFirstEmission || !wasConnected || serverChangedAfterInit)) {
                    initialized = true
                    if (isFirstEmission && cacheMatchesServer) {
                        // Use cached Plex songs immediately on restart — only verify server reachability in background
                        checkServerReachability(syncIfEmpty = false)
                    } else if (_rawTracks.value.isNotEmpty() && cacheMatchesServer && !serverChangedAfterInit) {
                        checkServerReachability(syncIfEmpty = false)
                    } else {
                        syncLibrary(force = false)
                    }
                } else if (!updated.isConnected) {
                    initialized = true
                }
            }
        }
    }

    fun setAudioQuality(quality: PlexAudioQuality) {
        _audioQuality.value = quality
    }

    fun setSaveOfflineLocally(enabled: Boolean, migrateExisting: Boolean = false) {
        saveOfflineLocally = enabled
        val destLabel = PlexDownloadManager.describeFolderUri(customOfflineFolderUri)
        if (enabled && migrateExisting) {
            scope.launch {
                val metaById = _rawTracks.value.associateBy { it.fileId }
                val migrated = downloadManager.migrateAppPrivateToSharedStorage(
                    metaById = metaById,
                    customFolderTreeUri = customOfflineFolderUri,
                    session = _uiState.value.session.takeIf { it.isConnected }
                )
                refreshDownloadStats()
                if (migrated > 0) {
                    onNotify("Saved $migrated existing offline song${if (migrated == 1) "" else "s"} to $destLabel")
                } else {
                    onNotify("Offline Plex downloads will be saved to $destLabel")
                }
            }
        } else if (!enabled && migrateExisting) {
            onNotify("New offline Plex downloads will be stored privately inside the app")
        }
    }

    fun setCustomOfflineFolderUri(treeUri: String?, migrateExisting: Boolean = false) {
        customOfflineFolderUri = treeUri?.takeIf { it.isNotBlank() }
        if (migrateExisting) {
            saveOfflineLocally = true
            val destLabel = PlexDownloadManager.describeFolderUri(customOfflineFolderUri)
            scope.launch {
                val metaById = _rawTracks.value.associateBy { it.fileId }
                val migrated = downloadManager.migrateAppPrivateToSharedStorage(
                    metaById = metaById,
                    customFolderTreeUri = customOfflineFolderUri,
                    session = _uiState.value.session.takeIf { it.isConnected }
                )
                refreshDownloadStats()
                if (migrated > 0) {
                    onNotify("Moved $migrated app-stored song${if (migrated == 1) "" else "s"} to $destLabel")
                } else {
                    onNotify("Offline Plex downloads will be saved to $destLabel")
                }
            }
        }
    }

    fun markServerUnreachable() {
        reachabilityJob?.cancel()
        apiClient.evictConnections()
        _uiState.update { it.copy(isServerReachable = false) }
    }

    fun checkServerReachability(
        syncIfEmpty: Boolean = false,
        evictPool: Boolean = false
    ) {
        val session = _uiState.value.session
        if (!session.isConnected) {
            _uiState.update { it.copy(isServerReachable = false) }
            return
        }
        reachabilityJob?.cancel()
        reachabilityJob = scope.launch {
            if (evictPool) {
                apiClient.evictConnections()
            }
            val reachable = apiClient.pingServer(session)
            _uiState.update { it.copy(isServerReachable = reachable) }
            if (reachable && syncIfEmpty && _rawTracks.value.isEmpty() && !_uiState.value.isSyncingLibrary) {
                syncLibrary(force = false)
            }
        }
    }

    /**
     * Radio-friendly adaptive foreground reachability monitor.
     * Instant disconnect/reconnect is handled immediately by OS network callbacks, stream error hooks,
     * and app resume; this background heartbeat uses adaptive backoff (45s -> 90s when reachable,
     * 25s when unreachable) so Wi-Fi/cellular radios can sleep between checks. Stops immediately on ON_STOP.
     */
    fun setForegroundReachabilityMonitoring(active: Boolean) {
        if (!active) {
            foregroundMonitorJob?.cancel()
            foregroundMonitorJob = null
            return
        }
        if (foregroundMonitorJob?.isActive == true) {
            checkServerReachability(syncIfEmpty = true)
            return
        }
        foregroundMonitorJob = scope.launch {
            var consecutiveHealthy = 0
            while (isActive) {
                val session = _uiState.value.session
                if (session.isConnected) {
                    val reachable = apiClient.pingServer(session)
                    val previous = _uiState.value.isServerReachable
                    if (reachable) {
                        consecutiveHealthy = (consecutiveHealthy + 1).coerceAtMost(10)
                    } else {
                        consecutiveHealthy = 0
                    }
                    if (reachable != previous) {
                        _uiState.update { it.copy(isServerReachable = reachable) }
                        if (reachable && _rawTracks.value.isEmpty() && !_uiState.value.isSyncingLibrary) {
                            syncLibrary(force = false)
                        }
                    }
                    val nextDelayMs = when {
                        !reachable -> FOREGROUND_PING_UNREACHABLE_MS
                        consecutiveHealthy >= 2 -> FOREGROUND_PING_HEALTHY_BACKOFF_MS
                        else -> FOREGROUND_PING_INITIAL_MS
                    }
                    delay(nextDelayMs)
                } else {
                    delay(FOREGROUND_PING_HEALTHY_BACKOFF_MS)
                }
            }
        }
    }

    fun syncIfStale(maxAgeMs: Long = HOME_AUTO_REFRESH_INTERVAL_MS) {
        val session = _uiState.value.session
        if (!session.isConnected || _uiState.value.isSyncingLibrary) return
        val lastSync = libraryCache.lastLibrarySyncMs()
        val ageMs = System.currentTimeMillis() - lastSync
        if (_rawTracks.value.isEmpty() || lastSync <= 0L || ageMs >= maxAgeMs) {
            syncLibrary(force = false)
        }
    }

    fun setStreamCacheLimit(limit: com.example.data.local.PlexStreamCacheLimit) {
        scope.launch(Dispatchers.IO) {
            PlexStreamCacheManager.setMaxCacheBytes(appContext, limit.maxBytes)
            refreshStreamCacheStats()
        }
    }

    fun refreshStreamCacheStats() {
        val bytes = PlexStreamCacheManager.getTotalCachedBytes(appContext)
        val count = PlexStreamCacheManager.getCachedFileCount(appContext)
        _uiState.update {
            it.copy(
                streamCacheBytes = bytes,
                streamCacheFileCount = count
            )
        }
    }

    fun clearStreamCache() {
        scope.launch(Dispatchers.IO) {
            PlexStreamCacheManager.clearCache(appContext)
            refreshStreamCacheStats()
            onNotify("Cleared Plex streaming cache")
        }
    }

    fun setLoginSheetVisible(visible: Boolean) {
        if (!visible) {
            pinPollingJob?.cancel()
            _uiState.update {
                it.copy(
                    showLoginSheet = false,
                    isSigningIn = false,
                    activePinCode = null,
                    errorMessage = null
                )
            }
        } else {
            _uiState.update { it.copy(showLoginSheet = true, errorMessage = null) }
            val currentSession = _uiState.value.session
            if (currentSession.isAccountSignedIn && _uiState.value.availableServers.isEmpty()) {
                refreshAvailableServers(currentSession.authToken)
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    /**
     * Initiates official Plex.tv PIN sign-in, launches the user's browser, and polls for authorization.
     */
    fun startPlexTvSignIn(onLaunchBrowser: (Uri) -> Unit) {
        pinPollingJob?.cancel()
        pinPollingJob = scope.launch {
            _uiState.update {
                it.copy(
                    isSigningIn = true,
                    activePinCode = null,
                    errorMessage = null,
                    statusMessage = "Requesting Plex.tv sign-in…"
                )
            }
            val pinResult = authManager.requestPin()
            val pin = pinResult.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isSigningIn = false,
                        errorMessage = err.localizedMessage ?: "Could not contact plex.tv.",
                        statusMessage = null
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    activePinCode = pin.code,
                    statusMessage = "Complete sign-in in your browser to link your Plex account…"
                )
            }
            onLaunchBrowser(Uri.parse(pin.authUrl))

            // Poll Plex.tv every 2.5 seconds until authorized or expired
            while (System.currentTimeMillis() < pin.expiresAtMs) {
                delay(2_500L)
                val poll = authManager.pollPinForToken(pin)
                val err = poll.exceptionOrNull()
                if (err != null) {
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            activePinCode = null,
                            errorMessage = err.localizedMessage ?: "Plex sign-in failed.",
                            statusMessage = null
                        )
                    }
                    return@launch
                }
                val token = poll.getOrNull()
                if (!token.isNullOrBlank()) {
                    val username = authManager.fetchAccountUsername(token)
                    authManager.saveAccountToken(token, username)
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            activePinCode = null,
                            statusMessage = "Signed in${if (username.isNotBlank()) " as $username" else ""}. Discovering Plex servers…"
                        )
                    }
                    discoverAndMaybeConnectServer(token)
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    isSigningIn = false,
                    activePinCode = null,
                    errorMessage = "Plex sign-in timed out. Please try again.",
                    statusMessage = null
                )
            }
        }
    }

    fun cancelPlexTvSignIn() {
        pinPollingJob?.cancel()
        _uiState.update {
            it.copy(
                isSigningIn = false,
                activePinCode = null,
                statusMessage = null
            )
        }
    }

    fun refreshAvailableServers(authTokenOverride: String? = null) {
        val token = authTokenOverride ?: _uiState.value.session.authToken
        if (token.isBlank()) return
        scope.launch {
            discoverAndMaybeConnectServer(token, autoSelectSingle = false)
        }
    }

    private suspend fun discoverAndMaybeConnectServer(
        authToken: String,
        autoSelectSingle: Boolean = true
    ) {
        _uiState.update { it.copy(isFetchingServers = true, errorMessage = null) }
        val result = authManager.discoverServers(authToken)
        result.onSuccess { servers ->
            _uiState.update {
                it.copy(
                    isFetchingServers = false,
                    availableServers = servers,
                    statusMessage = if (servers.isEmpty()) {
                        "No Plex Media Servers found on this account. Try Direct Server URL."
                    } else {
                        "Found ${servers.size} Plex server${if (servers.size == 1) "" else "s"}."
                    }
                )
            }
            if (autoSelectSingle && servers.size == 1) {
                selectServer(servers.first())
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isFetchingServers = false,
                    errorMessage = err.localizedMessage ?: "Could not discover Plex servers."
                )
            }
        }
    }

    fun selectServer(server: PlexServerResource) {
        scope.launch {
            _uiState.update {
                it.copy(
                    isConnectingServer = true,
                    errorMessage = null,
                    statusMessage = "Connecting to ${server.name}…"
                )
            }
            val uriResult = authManager.resolveBestConnection(server)
            uriResult.onSuccess { resolvedUri ->
                authManager.saveConnectedServer(
                    serverName = server.name,
                    serverBaseUrl = resolvedUri,
                    serverAccessToken = server.accessToken,
                    serverMachineId = server.clientIdentifier
                )
                _uiState.update {
                    it.copy(
                        isServerReachable = true,
                        isConnectingServer = false,
                        showLoginSheet = false,
                        statusMessage = "Connected to ${server.name}"
                    )
                }
                onConnectedSuccess()
                onNotify("Connected to Plex server: ${server.name}")
                syncLibrary(force = true)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isConnectingServer = false,
                        errorMessage = err.localizedMessage ?: "Could not connect to ${server.name}."
                    )
                }
            }
        }
    }

    fun connectDirectServer(rawUrl: String, rawToken: String) {
        scope.launch {
            _uiState.update {
                it.copy(
                    isConnectingServer = true,
                    errorMessage = null,
                    statusMessage = "Verifying Plex server…"
                )
            }
            val result = authManager.verifyDirectServer(rawUrl, rawToken)
            result.onSuccess { verified ->
                authManager.saveConnectedServer(
                    serverName = verified.serverName,
                    serverBaseUrl = verified.baseUrl,
                    serverAccessToken = verified.token,
                    serverMachineId = verified.machineId,
                    accountToken = verified.token
                )
                _uiState.update {
                    it.copy(
                        isServerReachable = true,
                        isConnectingServer = false,
                        showLoginSheet = false,
                        statusMessage = "Connected to ${verified.serverName}"
                    )
                }
                onConnectedSuccess()
                onNotify("Connected to Plex server: ${verified.serverName}")
                syncLibrary(force = true)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isConnectingServer = false,
                        errorMessage = err.localizedMessage ?: "Could not verify Plex server.",
                        statusMessage = null
                    )
                }
            }
        }
    }

    fun syncLibrary(force: Boolean = false) {
        val session = _uiState.value.session
        if (!session.isConnected) return
        if (_uiState.value.isSyncingLibrary && !force) return

        syncJob?.cancel()
        syncJob = scope.launch {
            _uiState.update {
                it.copy(
                    isSyncingLibrary = true,
                    syncProgressLabel = "Connecting to ${session.serverName.ifBlank { "Plex" }}…",
                    syncProcessed = 0,
                    syncTotal = 0,
                    errorMessage = null
                )
            }
            try {
                // Fast reachability check first so unreachable LAN/offline servers fail fast
                // and hide streaming tracks immediately instead of hanging.
                val reachable = apiClient.pingServer(session)
                if (!reachable) {
                    val unreachableMsg = "Cannot reach ${session.serverName.ifBlank { "Plex server" }}. Showing offline downloads only."
                    _uiState.update {
                        it.copy(
                            isServerReachable = false,
                            isSyncingLibrary = false,
                            syncProgressLabel = null,
                            errorMessage = if (force) unreachableMsg else null
                        )
                    }
                    if (force) {
                        onNotify(unreachableMsg)
                    }
                    return@launch
                }

                _uiState.update { it.copy(isServerReachable = true) }

                val sections = apiClient.fetchMusicSections(session).getOrThrow()
                if (sections.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            isServerReachable = true,
                            isSyncingLibrary = false,
                            syncProgressLabel = null,
                            statusMessage = "No music libraries found on ${session.serverName}."
                        )
                    }
                    onNotify("No music libraries found on your Plex server.")
                    return@launch
                }

                val collected = linkedMapOf<String, PlexTrackMetadata>()
                var estimatedTotal = 0

                for (section in sections) {
                    var start = 0
                    var sectionTotal = Int.MAX_VALUE
                    while (start < sectionTotal) {
                        val page = apiClient.fetchSectionTracksPage(
                            session = session,
                            section = section,
                            start = start,
                            pageSize = PlexApiClient.DEFAULT_PAGE_SIZE
                        ).getOrThrow()

                        if (start == 0) {
                            sectionTotal = page.totalSize
                            estimatedTotal += page.totalSize
                        }
                        page.tracks.forEach { collected[it.ratingKey] = it }

                        val currentCount = collected.size
                        _uiState.update {
                            it.copy(
                                syncProgressLabel = "Syncing Plex (${section.title})… $currentCount songs",
                                syncProcessed = currentCount,
                                syncTotal = estimatedTotal.coerceAtLeast(currentCount)
                            )
                        }

                        // Stream progressive snapshots only on initial empty sync so existing cached tracks don't flash away
                        if (_rawTracks.value.isEmpty() && (currentCount == page.tracks.size || currentCount % 500 == 0)) {
                            _rawTracks.value = collected.values.toList()
                        }

                        if (page.size <= 0 || page.tracks.isEmpty()) break
                        start += page.size
                    }
                }

                val finalTracks = collected.values.toList()
                _rawTracks.value = finalTracks
                cachedServerBaseUrl = session.serverBaseUrl
                libraryCache.saveLibrary(finalTracks, serverBaseUrl = session.serverBaseUrl)
                refreshDownloadStats()

                // Merge server 5-star ratings into local favorites set
                val ratedFavorites = finalTracks
                    .filter { (it.userRating ?: 0.0) >= 8.0 }
                    .map { it.fileId }
                if (ratedFavorites.isNotEmpty()) {
                    val mergedFavs = _favoriteIds.value + ratedFavorites
                    _favoriteIds.value = mergedFavs
                    libraryCache.saveFavorites(mergedFavs)
                }

                _uiState.update {
                    it.copy(
                        isSyncingLibrary = false,
                        syncProgressLabel = null,
                        syncProcessed = finalTracks.size,
                        syncTotal = finalTracks.size,
                        statusMessage = "Synced ${finalTracks.size} Plex songs"
                    )
                }
                if (force) {
                    onNotify("Synced ${finalTracks.size} songs from ${session.serverName}")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isServerReachable = false,
                        isSyncingLibrary = false,
                        syncProgressLabel = null,
                        errorMessage = e.localizedMessage ?: "Failed to sync Plex library."
                    )
                }
                if (force) {
                    onNotify(e.localizedMessage ?: "Plex sync failed.")
                }
            }
        }
    }

    fun downloadTrack(
        trackFileId: String,
        quality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
        format: PlexDownloadFormat = PlexDownloadFormat.MP3
    ) {
        val meta = _rawTracks.value.firstOrNull { it.fileId == trackFileId }
        if (meta == null) {
            onNotify("Song metadata is not available for download.")
            return
        }
        val session = _uiState.value.session
        if (!session.isConnected) {
            onNotify("Connect to your Plex server first to download songs.")
            return
        }
        val targetShared = saveOfflineLocally
        val existingQuality = downloadManager.getDownloadedQuality(trackFileId)
        val existingFormat = downloadManager.getDownloadedFormat(trackFileId)
        val matchesFormat = quality == PlexAudioQuality.ORIGINAL || existingFormat == format
        val alreadyMatchesStorage = !targetShared || downloadManager.isTrackInSharedStorage(trackFileId)
        val qualitySummary = if (quality == PlexAudioQuality.ORIGINAL) {
            quality.displayName
        } else {
            "${quality.displayName} ${format.shortLabel}"
        }
        if (_uiState.value.downloadedTrackIds.contains(trackFileId) &&
            existingQuality == quality &&
            matchesFormat &&
            alreadyMatchesStorage
        ) {
            onNotify("\"${meta.title}\" is already downloaded at $qualitySummary.")
            return
        }
        scope.launch {
            _uiState.update {
                it.copy(
                    downloadingTrackIds = it.downloadingTrackIds + trackFileId,
                    downloadStatusLabel = "Downloading \"${meta.title}\" ($qualitySummary)…",
                    downloadCompletedCount = 0,
                    downloadTotalCount = 1,
                    downloadCurrentTrackProgress = 0f
                )
            }
            val targetFolderUri = if (targetShared) customOfflineFolderUri else null
            val albumTrackTotal = computeAlbumTrackTotal(meta, _rawTracks.value)
            val result = downloadManager.downloadTrack(
                track = meta,
                session = session,
                quality = quality,
                format = format,
                saveToSharedStorage = targetShared,
                customFolderTreeUri = targetFolderUri,
                totalAlbumTracks = albumTrackTotal,
                onProgress = { progress ->
                    _uiState.update { state ->
                        val pctSuffix = progress?.let { " • ${(it * 100f).toInt()}%" }.orEmpty()
                        state.copy(
                            downloadCurrentTrackProgress = progress,
                            downloadStatusLabel = "Downloading \"${meta.title}\"$pctSuffix"
                        )
                    }
                }
            )
            _uiState.update {
                val remaining = it.downloadingTrackIds - trackFileId
                it.copy(
                    downloadingTrackIds = remaining,
                    downloadStatusLabel = if (remaining.isEmpty()) null else it.downloadStatusLabel,
                    downloadCompletedCount = if (remaining.isEmpty()) 0 else it.downloadCompletedCount,
                    downloadTotalCount = if (remaining.isEmpty()) 0 else it.downloadTotalCount,
                    downloadCurrentTrackProgress = if (remaining.isEmpty()) null else it.downloadCurrentTrackProgress
                )
            }
            refreshDownloadStats()
            result.onSuccess {
                val dest = if (targetShared) " to ${PlexDownloadManager.describeFolderUri(targetFolderUri)}" else " in app storage"
                onNotify("Downloaded \"${meta.title}\" ($qualitySummary)$dest")
            }.onFailure { err ->
                onNotify(err.localizedMessage ?: "Failed to download \"${meta.title}\".")
            }
        }
    }

    fun downloadAlbum(
        albumName: String,
        albumTracks: List<TrackEntity>,
        quality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
        format: PlexDownloadFormat = PlexDownloadFormat.MP3
    ) {
        val session = _uiState.value.session
        if (!session.isConnected) {
            onNotify("Connect to your Plex server first to download albums.")
            return
        }
        val plexIds = albumTracks.filter { it.isPlexTrack }.map { it.fileId }.toSet()
        val metas = _rawTracks.value.filter { it.fileId in plexIds }
        if (metas.isEmpty()) {
            onNotify("No Plex tracks found in \"$albumName\".")
            return
        }
        val targetShared = saveOfflineLocally
        val qualitySummary = if (quality == PlexAudioQuality.ORIGINAL) {
            quality.displayName
        } else {
            "${quality.displayName} ${format.shortLabel}"
        }
        val pending = metas.filterNot {
            val matchesStorage = !targetShared || downloadManager.isTrackInSharedStorage(it.fileId)
            val matchesFormat = quality == PlexAudioQuality.ORIGINAL ||
                downloadManager.getDownloadedFormat(it.fileId) == format
            _uiState.value.downloadedTrackIds.contains(it.fileId) &&
                downloadManager.getDownloadedQuality(it.fileId) == quality &&
                matchesFormat &&
                matchesStorage
        }
        if (pending.isEmpty()) {
            onNotify("\"$albumName\" is already downloaded at $qualitySummary.")
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            val pendingIds = pending.map { it.fileId }.toSet()
            _uiState.update {
                it.copy(
                    downloadingTrackIds = it.downloadingTrackIds + pendingIds,
                    downloadStatusLabel = "Downloading $albumName (0/${pending.size})…",
                    downloadCompletedCount = 0,
                    downloadTotalCount = pending.size,
                    downloadCurrentTrackProgress = 0f
                )
            }
            var succeeded = 0
            var failed = 0
            var cancelled = false
            try {
                for ((index, meta) in pending.withIndex()) {
                    _uiState.update {
                        it.copy(
                            downloadCompletedCount = index,
                            downloadTotalCount = pending.size,
                            downloadCurrentTrackProgress = 0f,
                            downloadStatusLabel = "Downloading $albumName (${index + 1}/${pending.size}) • ${meta.title}"
                        )
                    }
                    val targetFolderUri = if (targetShared) customOfflineFolderUri else null
                    val albumTrackTotal = computeAlbumTrackTotal(meta, metas)
                    val res = downloadManager.downloadTrack(
                        track = meta,
                        session = session,
                        quality = quality,
                        format = format,
                        saveToSharedStorage = targetShared,
                        customFolderTreeUri = targetFolderUri,
                        totalAlbumTracks = albumTrackTotal,
                        onProgress = { progress ->
                            _uiState.update { state ->
                                state.copy(downloadCurrentTrackProgress = progress)
                            }
                        }
                    )
                    if (res.isSuccess) succeeded++ else failed++
                    _uiState.update {
                        it.copy(
                            downloadingTrackIds = it.downloadingTrackIds - meta.fileId,
                            downloadCompletedCount = index + 1,
                            downloadCurrentTrackProgress = 0f
                        )
                    }
                    refreshDownloadStats()
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                _uiState.update {
                    it.copy(
                        downloadingTrackIds = it.downloadingTrackIds - pendingIds,
                        downloadStatusLabel = null,
                        downloadCompletedCount = 0,
                        downloadTotalCount = 0,
                        downloadCurrentTrackProgress = null
                    )
                }
            }
            if (!cancelled) {
                val dest = if (targetShared) " to ${PlexDownloadManager.describeFolderUri(customOfflineFolderUri)}" else " in app storage"
                val msg = when {
                    failed == 0 -> "Downloaded \"$albumName\" ($succeeded songs, $qualitySummary)$dest"
                    succeeded > 0 -> "Downloaded $succeeded of ${pending.size} songs from \"$albumName\" ($qualitySummary)"
                    else -> "Could not download \"$albumName\" from Plex."
                }
                onNotify(msg)
            }
        }
    }

    fun downloadAlbums(
        albums: List<AlbumSummary>,
        quality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
        format: PlexDownloadFormat = PlexDownloadFormat.MP3
    ) {
        if (albums.isEmpty()) return
        if (albums.size == 1) {
            val single = albums.first()
            downloadAlbum(single.name, single.tracks, quality, format)
            return
        }
        val session = _uiState.value.session
        if (!session.isConnected) {
            onNotify("Connect to your Plex server first to download albums.")
            return
        }
        val rawById = _rawTracks.value.associateBy { it.fileId }
        val orderedMetas = linkedMapOf<String, PlexTrackMetadata>()
        val selectedAlbumNames = linkedSetOf<String>()
        albums.forEach { album ->
            var addedForAlbum = false
            album.tracks.asSequence()
                .filter { it.isPlexTrack }
                .forEach { track ->
                    val meta = rawById[track.fileId]
                    if (meta != null) {
                        orderedMetas.putIfAbsent(meta.fileId, meta)
                        addedForAlbum = true
                    }
                }
            if (addedForAlbum) {
                selectedAlbumNames.add(album.name)
            }
        }
        val metas = orderedMetas.values.toList()
        if (metas.isEmpty()) {
            onNotify("No Plex tracks found in the selected albums.")
            return
        }
        val targetShared = saveOfflineLocally
        val qualitySummary = if (quality == PlexAudioQuality.ORIGINAL) {
            quality.displayName
        } else {
            "${quality.displayName} ${format.shortLabel}"
        }
        val pending = metas.filterNot {
            val matchesStorage = !targetShared || downloadManager.isTrackInSharedStorage(it.fileId)
            val matchesFormat = quality == PlexAudioQuality.ORIGINAL ||
                downloadManager.getDownloadedFormat(it.fileId) == format
            _uiState.value.downloadedTrackIds.contains(it.fileId) &&
                downloadManager.getDownloadedQuality(it.fileId) == quality &&
                matchesFormat &&
                matchesStorage
        }
        val albumCount = selectedAlbumNames.size.coerceAtLeast(albums.size)
        if (pending.isEmpty()) {
            onNotify("All $albumCount selected albums are already downloaded at $qualitySummary.")
            return
        }

        val allRawTracks = _rawTracks.value
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val pendingIds = pending.map { it.fileId }.toSet()
            _uiState.update {
                it.copy(
                    downloadingTrackIds = it.downloadingTrackIds + pendingIds,
                    downloadStatusLabel = "Batch downloading $albumCount albums (0/${pending.size})…",
                    downloadCompletedCount = 0,
                    downloadTotalCount = pending.size,
                    downloadCurrentTrackProgress = 0f
                )
            }
            var succeeded = 0
            var failed = 0
            var cancelled = false
            try {
                for ((index, meta) in pending.withIndex()) {
                    _uiState.update {
                        it.copy(
                            downloadCompletedCount = index,
                            downloadTotalCount = pending.size,
                            downloadCurrentTrackProgress = 0f,
                            downloadStatusLabel = "Batch (${index + 1}/${pending.size}) • ${meta.album} — ${meta.title}"
                        )
                    }
                    val targetFolderUri = if (targetShared) customOfflineFolderUri else null
                    val albumTrackTotal = computeAlbumTrackTotal(meta, allRawTracks)
                    val res = downloadManager.downloadTrack(
                        track = meta,
                        session = session,
                        quality = quality,
                        format = format,
                        saveToSharedStorage = targetShared,
                        customFolderTreeUri = targetFolderUri,
                        totalAlbumTracks = albumTrackTotal,
                        onProgress = { progress ->
                            _uiState.update { state ->
                                state.copy(downloadCurrentTrackProgress = progress)
                            }
                        }
                    )
                    if (res.isSuccess) succeeded++ else failed++
                    _uiState.update {
                        it.copy(
                            downloadingTrackIds = it.downloadingTrackIds - meta.fileId,
                            downloadCompletedCount = index + 1,
                            downloadCurrentTrackProgress = 0f
                        )
                    }
                    refreshDownloadStats()
                }
            } catch (e: CancellationException) {
                cancelled = true
                throw e
            } finally {
                _uiState.update {
                    it.copy(
                        downloadingTrackIds = it.downloadingTrackIds - pendingIds,
                        downloadStatusLabel = null,
                        downloadCompletedCount = 0,
                        downloadTotalCount = 0,
                        downloadCurrentTrackProgress = null
                    )
                }
            }
            if (!cancelled) {
                val dest = if (targetShared) " to ${PlexDownloadManager.describeFolderUri(customOfflineFolderUri)}" else " in app storage"
                val msg = when {
                    failed == 0 -> "Downloaded $albumCount albums ($succeeded songs, $qualitySummary)$dest"
                    succeeded > 0 -> "Downloaded $succeeded of ${pending.size} songs across $albumCount albums ($qualitySummary)"
                    else -> "Could not download the selected albums from Plex."
                }
                onNotify(msg)
            }
        }
    }

    fun cancelActiveDownloads() {
        val hadActiveJob = downloadJob?.isActive == true || _uiState.value.isDownloading
        downloadJob?.cancel()
        downloadJob = null
        _uiState.update {
            it.copy(
                downloadingTrackIds = emptySet(),
                downloadStatusLabel = null,
                downloadCompletedCount = 0,
                downloadTotalCount = 0,
                downloadCurrentTrackProgress = null
            )
        }
        if (hadActiveJob) {
            onNotify("Cancelled remaining Plex downloads.")
        }
    }

    private fun computeAlbumTrackTotal(
        target: PlexTrackMetadata,
        pool: List<PlexTrackMetadata>
    ): Int? {
        if (target.album.isBlank()) return null
        val targetArtist = target.albumArtist.ifBlank { target.artist }
        val count = pool.count { candidate ->
            candidate.album.equals(target.album, ignoreCase = true) &&
                candidate.albumArtist.ifBlank { candidate.artist }.equals(targetArtist, ignoreCase = true) &&
                (target.discNumber == null || candidate.discNumber == target.discNumber)
        }
        val trackNum = target.trackNumber ?: 0
        return count.takeIf { it > 0 && it >= trackNum }
    }

    fun removeTrackDownload(trackFileId: String, title: String) {
        scope.launch {
            val removed = downloadManager.removeTrackDownload(trackFileId)
            refreshDownloadStats()
            if (removed) {
                onNotify("Removed offline download for \"$title\"")
            }
        }
    }

    fun removeOfflineAlbum(albumName: String, trackFileIds: List<String>) {
        if (trackFileIds.isEmpty()) return
        scope.launch {
            var count = 0
            trackFileIds.forEach { id ->
                if (downloadManager.removeTrackDownload(id)) {
                    count++
                }
            }
            refreshDownloadStats()
            if (count > 0) {
                onNotify("Deleted \"$albumName\" ($count offline song${if (count == 1) "" else "s"})")
            }
        }
    }

    fun removeAlbumDownloads(albumName: String, albumTracks: List<TrackEntity>) {
        removeOfflineAlbum(
            albumName = albumName,
            trackFileIds = albumTracks.filter { it.isPlexTrack }.map { it.fileId }
        )
    }

    fun toggleFavorite(track: TrackEntity) {
        if (!track.isPlexTrack) return
        val nextFav = !track.isFavorite
        val updatedSet = if (nextFav) {
            _favoriteIds.value + track.fileId
        } else {
            _favoriteIds.value - track.fileId
        }
        _favoriteIds.value = updatedSet
        scope.launch {
            libraryCache.saveFavorites(updatedSet)
            val ratingKey = track.fileId.removePrefix("plex:")
            val session = _uiState.value.session
            if (session.isConnected) {
                apiClient.rateTrack(session, ratingKey, nextFav)
            }
        }
    }

    fun clearAllOfflineDownloads() {
        scope.launch {
            val prevCount = _uiState.value.downloadedTrackIds.size
            downloadManager.clearAllDownloads()
            refreshDownloadStats()
            if (prevCount > 0) {
                onNotify("Deleted $prevCount offline Plex song${if (prevCount == 1) "" else "s"}")
            }
        }
    }

    fun signOut() {
        pinPollingJob?.cancel()
        syncJob?.cancel()
        downloadJob?.cancel()
        reachabilityJob?.cancel()
        foregroundMonitorJob?.cancel()
        foregroundMonitorJob = null
        scope.launch {
            authManager.clearSession()
            libraryCache.clear()
            downloadManager.clearAllDownloads()
            PlexStreamCacheManager.clearCache(appContext)
            _rawTracks.value = emptyList()
            _favoriteIds.value = emptySet()
            cachedServerBaseUrl = null
            _uiState.update {
                PlexUiState(
                    session = PlexSession(clientId = authManager.getOrCreateClientId()),
                    isServerReachable = false,
                    statusMessage = "Disconnected from Plex"
                )
            }
            _downloadVersion.value++
            onNotify("Disconnected from Plex Media Server")
        }
    }

    private fun refreshDownloadStats() {
        val details = downloadManager.getDownloadedFileDetails()
        val ids = details.map { it.trackFileId }.toSet()
        val bytes = details.sumOf { it.fileSizeBytes }
        val metaById = _rawTracks.value.associateBy { it.fileId }
        val session = _uiState.value.session
        val offlineItems = details.map { detail ->
            val meta = metaById[detail.trackFileId]
            val extLabel = detail.fileName.substringAfterLast('.', "").uppercase().ifBlank { "AUDIO" }
            val formatDisplay = when {
                detail.quality != PlexAudioQuality.ORIGINAL -> "${detail.downloadFormat.shortLabel} • ${detail.quality.bitrateLabel}"
                meta != null -> meta.originalSpecLabel
                detail.fallbackFormatLabel.isNotBlank() -> detail.fallbackFormatLabel
                else -> extLabel
            }
            PlexOfflineTrackItem(
                fileId = detail.trackFileId,
                title = meta?.title ?: detail.fallbackTitle.ifBlank { detail.fileName.substringBeforeLast('.') },
                artist = meta?.artist ?: detail.fallbackArtist.ifBlank { "Unknown Artist" },
                album = meta?.album ?: detail.fallbackAlbum.ifBlank { "Offline Media" },
                formatLabel = formatDisplay,
                quality = detail.quality,
                fileSizeBytes = detail.fileSizeBytes,
                durationMs = meta?.durationMs ?: detail.fallbackDurationMs,
                artworkUrl = meta?.let { PlexApiClient.buildArtworkUrl(it.thumbPath ?: it.albumThumbPath, session) },
                fileName = detail.fileName,
                isSharedStorage = detail.isSharedStorage,
                storageLabel = detail.storageLabel
            )
        }.sortedWith(
            compareBy<PlexOfflineTrackItem> { it.artist.lowercase() }
                .thenBy { it.album.lowercase() }
                .thenBy { it.title.lowercase() }
        )

        val offlineAlbums = offlineItems
            .groupBy { item ->
                val meta = metaById[item.fileId]
                val groupArtist = meta?.albumArtist?.ifBlank { meta.artist } ?: item.artist
                "${groupArtist.trim().lowercase()}||${item.album.trim().lowercase()}"
            }
            .map { (albumKey, groupTracks) ->
                val sortedTracks = groupTracks.sortedWith(
                    compareBy<PlexOfflineTrackItem> { metaById[it.fileId]?.discNumber ?: 1 }
                        .thenBy { metaById[it.fileId]?.trackNumber ?: Int.MAX_VALUE }
                        .thenBy { it.title.lowercase() }
                )
                val first = sortedTracks.first()
                val firstMeta = metaById[first.fileId]
                val artistName = firstMeta?.albumArtist?.ifBlank { first.artist } ?: first.artist
                val distinctFormats = sortedTracks
                    .map { it.formatLabel.substringBefore(" •").trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                val formatSummary = when {
                    distinctFormats.isEmpty() -> "AUDIO"
                    distinctFormats.size == 1 -> distinctFormats.first()
                    else -> distinctFormats.take(2).joinToString(" / ")
                }
                val allShared = sortedTracks.all { it.isSharedStorage }
                val allApp = sortedTracks.none { it.isSharedStorage }
                PlexOfflineAlbumGroup(
                    albumKey = albumKey,
                    albumName = first.album,
                    artistName = artistName,
                    artworkUrl = sortedTracks.firstNotNullOfOrNull { it.artworkUrl },
                    tracks = sortedTracks,
                    totalBytes = sortedTracks.sumOf { it.fileSizeBytes },
                    formatSummary = formatSummary,
                    allSharedStorage = allShared,
                    allAppStorage = allApp
                )
            }
            .sortedWith(
                compareBy<PlexOfflineAlbumGroup> { it.albumName.lowercase() }
                    .thenBy { it.artistName.lowercase() }
            )

        val cacheBytes = PlexStreamCacheManager.getTotalCachedBytes(appContext)
        val cacheCount = PlexStreamCacheManager.getCachedFileCount(appContext)
        _uiState.update {
            it.copy(
                downloadedTrackIds = ids,
                downloadedBytes = bytes,
                offlineItems = offlineItems,
                offlineAlbums = offlineAlbums,
                streamCacheBytes = cacheBytes,
                streamCacheFileCount = cacheCount
            )
        }
        _downloadVersion.value++
    }

    private fun mimeTypeForContainer(container: String): String = when (container.lowercase()) {
        "flac" -> "audio/flac"
        "mp3" -> "audio/mpeg"
        "m4a", "mp4", "aac", "alac" -> "audio/mp4"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        "wav" -> "audio/wav"
        else -> "audio/mpeg"
    }

    companion object {
        private const val FOREGROUND_PING_INITIAL_MS = 45_000L
        private const val FOREGROUND_PING_HEALTHY_BACKOFF_MS = 90_000L
        private const val FOREGROUND_PING_UNREACHABLE_MS = 25_000L
    }
}
