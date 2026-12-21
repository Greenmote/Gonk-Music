package com.example.subsonic

import android.content.Context
import com.example.data.local.HOME_AUTO_REFRESH_INTERVAL_MS
import com.example.data.local.TrackEntity
import com.example.lyrics.TrackLyrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Coordinates Subsonic / Navidrome server authentication, full library sync with local disk cache,
 * two-way starred favourites, audio stream quality URLs, and OpenSubsonic lyrics lookup.
 */
class SubsonicController(
    context: Context,
    private val scope: CoroutineScope,
    private val onNotify: (String) -> Unit = {},
    private val onConnectedSuccess: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val authManager = SubsonicAuthManager(appContext)
    private val apiClient = SubsonicApiClient()
    private val cacheJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cacheFile = File(appContext.filesDir, "subsonic_library_cache.json")

    private val _uiState = MutableStateFlow(SubsonicUiState())
    val uiState: StateFlow<SubsonicUiState> = _uiState.asStateFlow()

    private val _rawTracks = MutableStateFlow<List<SubsonicTrackMetadata>>(emptyList())
    private val _audioQuality = MutableStateFlow(SubsonicAudioQuality.ORIGINAL)
    private val _favoriteIds = MutableStateFlow<Set<String>>(emptySet())
    private var syncJob: Job? = null

    val subsonicTracks: StateFlow<List<TrackEntity>> = combine(
        _rawTracks,
        _uiState,
        _audioQuality,
        _favoriteIds
    ) { rawTracks, state, quality, favIds ->
        val session = state.session
        if (!session.isConnected) return@combine emptyList()

        val serverBadge = session.serverType
            .takeIf { it.isNotBlank() }
            ?.replaceFirstChar { it.uppercase() }
            ?: "Subsonic"

        rawTracks.map { meta ->
            val streamUrl = SubsonicApiClient.buildStreamUrl(meta.songId, quality, session)
            val coverArtUrl = SubsonicApiClient.buildCoverArtUrl(meta.coverArtId, session)
            val isTranscoded = quality != SubsonicAudioQuality.ORIGINAL
            val isFav = favIds.contains(meta.fileId) || meta.isStarred
            val audioSpec = if (isTranscoded) {
                "MP3 • ${quality.bitrateLabel} • $serverBadge"
            } else {
                "${meta.originalSpecLabel} • $serverBadge"
            }

            TrackEntity(
                fileId = meta.fileId,
                fileName = "${meta.title}.${if (isTranscoded) "mp3" else meta.suffix.ifBlank { "mp3" }}",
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
                mimeType = if (isTranscoded) "audio/mpeg" else meta.contentType.ifBlank { "audio/mpeg" },
                formatLabel = if (isTranscoded) "MP3" else meta.formatLabel,
                audioSpecLabel = audioSpec,
                folderId = TrackEntity.SUBSONIC_FOLDER_STREAM,
                folderPath = serverBadge,
                artworkUrl = coverArtUrl,
                modifiedTime = "0",
                tagsEnriched = true,
                isFavorite = isFav,
                metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                sourceType = TrackEntity.SOURCE_SUBSONIC,
                mediaUri = streamUrl
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    private val initialCacheLoaded = CompletableDeferred<Unit>()

    init {
        scope.launch {
            try {
                val cached = loadCache()
                if (cached.isNotEmpty()) {
                    _rawTracks.value = cached
                    _favoriteIds.value = cached.filter { it.isStarred }.map { it.fileId }.toSet()
                    _uiState.update {
                        it.copy(
                            trackCount = cached.size,
                            albumCount = cached.map { t -> t.albumId.ifBlank { t.album } }.distinct().size
                        )
                    }
                }
            } finally {
                initialCacheLoaded.complete(Unit)
            }
        }

        scope.launch {
            initialCacheLoaded.await()
            var initialized = false
            authManager.sessionFlow.collect { session ->
                val wasConnected = _uiState.value.session.isConnected
                val serverChanged = _uiState.value.session.serverUrl != session.serverUrl ||
                    _uiState.value.session.username != session.username
                _uiState.update { it.copy(session = session) }
                if (session.isConnected && (!initialized || !wasConnected || serverChanged)) {
                    val isInitialLaunch = !initialized && !serverChanged
                    initialized = true
                    val lastSync = lastCacheSyncMs()
                    val ageMs = System.currentTimeMillis() - lastSync
                    val hasFreshCache = isInitialLaunch &&
                        _rawTracks.value.isNotEmpty() &&
                        lastSync > 0L &&
                        ageMs in 0L until HOME_AUTO_REFRESH_INTERVAL_MS
                    if (!hasFreshCache) {
                        syncLibrary(force = false)
                    }
                }
            }
        }
    }

    private fun lastCacheSyncMs(): Long = if (cacheFile.exists()) cacheFile.lastModified() else 0L

    fun syncIfStale(maxAgeMs: Long = HOME_AUTO_REFRESH_INTERVAL_MS) {
        val session = _uiState.value.session
        if (!session.isConnected || _uiState.value.isSyncingLibrary) return
        val lastSync = lastCacheSyncMs()
        val ageMs = System.currentTimeMillis() - lastSync
        if (_rawTracks.value.isEmpty() || lastSync <= 0L || ageMs >= maxAgeMs) {
            syncLibrary(force = false)
        }
    }

    fun setAudioQuality(quality: SubsonicAudioQuality) {
        _audioQuality.value = quality
    }

    fun setLoginSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showLoginSheet = visible,
                errorMessage = if (visible) null else it.errorMessage,
                statusMessage = if (visible) null else it.statusMessage
            )
        }
    }

    fun connect(rawServerUrl: String, username: String, password: String) {
        val normalizedUrl = SubsonicAuthManager.normalizeServerUrl(rawServerUrl)
        if (normalizedUrl == null) {
            _uiState.update {
                it.copy(errorMessage = "Enter a valid server URL (for example https://music.example.com or http://192.168.1.10:4533).")
            }
            return
        }
        val cleanUser = username.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Username and password are required.") }
            return
        }

        scope.launch {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    statusMessage = "Testing connection…"
                )
            }
            val candidate = SubsonicSession(
                serverUrl = normalizedUrl,
                username = cleanUser,
                password = password
            )
            apiClient.ping(candidate)
                .onSuccess { ping ->
                    val confirmed = candidate.copy(
                        serverType = ping.serverType,
                        serverVersion = ping.serverVersion,
                        openSubsonic = ping.openSubsonic
                    )
                    authManager.saveSession(confirmed)
                    _uiState.update {
                        it.copy(
                            session = confirmed,
                            isConnecting = false,
                            showLoginSheet = false,
                            errorMessage = null,
                            statusMessage = "Connected to ${confirmed.displayServerName}"
                        )
                    }
                    onConnectedSuccess()
                    onNotify("Connected to ${confirmed.displayServerName}")
                    syncLibrary(force = true)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            statusMessage = null,
                            errorMessage = err.message ?: "Could not connect to Subsonic server."
                        )
                    }
                }
        }
    }

    fun syncLibrary(force: Boolean = true) {
        val session = _uiState.value.session
        if (!session.isConnected) return
        if (!force && syncJob?.isActive == true) return

        syncJob?.cancel()
        syncJob = scope.launch {
            _uiState.update {
                it.copy(
                    isSyncingLibrary = true,
                    syncProgressLabel = "Connecting to ${session.displayServerName}…",
                    syncProcessed = 0,
                    syncTotal = 0,
                    errorMessage = null
                )
            }
            try {
                apiClient.fetchAllTracks(session) { label, processed, total ->
                    _uiState.update {
                        it.copy(
                            syncProgressLabel = label,
                            syncProcessed = processed,
                            syncTotal = total
                        )
                    }
                }.onSuccess { (tracks, albumCount) ->
                    _rawTracks.value = tracks
                    _favoriteIds.value = tracks.filter { it.isStarred }.map { it.fileId }.toSet()
                    saveCache(tracks)
                    _uiState.update {
                        it.copy(
                            isSyncingLibrary = false,
                            syncProgressLabel = "",
                            trackCount = tracks.size,
                            albumCount = albumCount,
                            statusMessage = "Synced ${tracks.size} tracks across $albumCount albums"
                        )
                    }
                    if (force) {
                        onNotify("Subsonic synced: ${tracks.size} tracks")
                    }
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    _uiState.update {
                        it.copy(
                            isSyncingLibrary = false,
                            syncProgressLabel = "",
                            errorMessage = err.message ?: "Failed to sync Subsonic library."
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun toggleStar(track: TrackEntity) {
        val songId = track.subsonicSongId ?: return
        val session = _uiState.value.session
        if (!session.isConnected) return

        val newStarred = !track.isFavorite
        _favoriteIds.update { current ->
            if (newStarred) current + track.fileId else current - track.fileId
        }
        _rawTracks.update { list ->
            list.map { if (it.songId == songId) it.copy(isStarred = newStarred) else it }
        }

        scope.launch {
            apiClient.setStarred(session, songId, newStarred)
                .onFailure {
                    // Revert optimistic change on server failure
                    _favoriteIds.update { current ->
                        if (newStarred) current - track.fileId else current + track.fileId
                    }
                    _rawTracks.update { list ->
                        list.map { if (it.songId == songId) it.copy(isStarred = !newStarred) else it }
                    }
                    onNotify("Couldn't update Subsonic favourite.")
                }
        }
    }

    suspend fun fetchLyrics(songId: String, artist: String, title: String): TrackLyrics? {
        val session = _uiState.value.session
        if (!session.isConnected) return null
        return apiClient.fetchLyrics(session, songId, artist, title)
    }

    fun disconnect() {
        syncJob?.cancel()
        scope.launch {
            authManager.clearSession()
            clearCache()
            _rawTracks.value = emptyList()
            _favoriteIds.value = emptySet()
            _uiState.update {
                SubsonicUiState(statusMessage = "Disconnected from Subsonic server")
            }
            onNotify("Disconnected from Subsonic / Navidrome")
        }
    }

    private suspend fun loadCache(): List<SubsonicTrackMetadata> = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext emptyList()
        runCatching {
            cacheJson.decodeFromString<List<SubsonicTrackMetadata>>(cacheFile.readText())
        }.getOrDefault(emptyList())
    }

    private suspend fun saveCache(tracks: List<SubsonicTrackMetadata>) = withContext(Dispatchers.IO) {
        runCatching {
            cacheFile.writeText(cacheJson.encodeToString(tracks))
        }
    }

    private suspend fun clearCache() = withContext(Dispatchers.IO) {
        runCatching {
            if (cacheFile.exists()) cacheFile.delete()
        }
    }
}
