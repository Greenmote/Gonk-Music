package com.example.ytmusic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Native Kotlin InnerTube client targeting YouTube Music's `WEB_REMIX` API (`/youtubei/v1/`).
 *
 * No user-supplied YouTube Data API key is needed: the client auto-discovers the public
 * `WEB_REMIX` client version (and optional public InnerTube key) from `music.youtube.com`
 * with built-in fallback defaults. Supports both unauthenticated browsing and optional
 * `SAPISIDHASH` cookie authentication.
 */
class InnerTubeClient(
    private val authManager: YtMusicAuthManager,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val configMutex = Mutex()

    @Volatile
    private var cachedApiKey: String? = null

    @Volatile
    private var cachedClientVersion: String = DEFAULT_WEB_REMIX_VERSION

    @Volatile
    private var hasFetchedConfig: Boolean = false

    @Volatile
    private var directStreamsBlockedUntilMs: Long = 0L

    private var onDirectStreamBlockedChanged: ((Long) -> Unit)? = null

    fun configureDirectStreamBlockCache(
        initialBlockedUntilMs: Long,
        onPersist: (Long) -> Unit
    ) {
        directStreamsBlockedUntilMs = initialBlockedUntilMs
        onDirectStreamBlockedChanged = onPersist
    }

    fun isDirectStreamBlocked(): Boolean =
        System.currentTimeMillis() < directStreamsBlockedUntilMs

    private suspend fun ensurePublicConfig(session: YtMusicSession) {
        if (hasFetchedConfig) return
        configMutex.withLock {
            if (hasFetchedConfig) return
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(session.effectiveBaseUrl)
                        .header("User-Agent", WEB_USER_AGENT)
                        .header("Accept-Language", "en-US,en;q=0.9")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val html = resp.body?.string().orEmpty()
                            val (key, ver) = InnerTubeParser.parseYtCfg(html)
                            if (!key.isNullOrBlank()) cachedApiKey = key
                            if (!ver.isNullOrBlank()) cachedClientVersion = ver
                        }
                    }
                }
            }
            hasFetchedConfig = true
        }
    }

    suspend fun getHome(continuation: String? = null): Result<Pair<List<YtMusicHomeShelf>, String?>> {
        val body = buildJsonObject {
            if (continuation.isNullOrBlank()) {
                put("browseId", "FEmusic_home")
            }
        }
        val queryParams = if (!continuation.isNullOrBlank()) {
            mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")
        } else {
            emptyMap()
        }
        return postInnerTube("browse", body, queryParams).mapCatching {
            InnerTubeParser.parseHomeResponse(it)
        }
    }

    suspend fun getSearchSuggestions(query: String): Result<List<String>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.success(emptyList())
        val body = buildJsonObject {
            put("input", trimmed)
        }
        return postInnerTube("music/get_search_suggestions", body).mapCatching {
            InnerTubeParser.parseSearchSuggestions(it)
        }
    }

    suspend fun search(
        query: String,
        filter: YtMusicSearchFilter = YtMusicSearchFilter.ALL
    ): Result<YtMusicSearchResults> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return Result.success(YtMusicSearchResults(query = trimmed, filter = filter))
        }
        val body = buildJsonObject {
            put("query", trimmed)
            filter.params?.let { put("params", it) }
        }
        return postInnerTube("search", body).mapCatching {
            InnerTubeParser.parseSearchResponse(it, trimmed, filter)
        }
    }

    suspend fun getArtist(browseId: String): Result<YtMusicArtistPage> {
        val body = buildJsonObject {
            put("browseId", browseId)
        }
        return postInnerTube("browse", body).mapCatching {
            InnerTubeParser.parseArtistResponse(it, browseId)
        }
    }

    suspend fun getArtistDiscography(
        browseId: String,
        params: String?,
        artistName: String,
        artistBrowseId: String
    ): Result<List<YtMusicAlbumItem>> {
        val body = buildJsonObject {
            put("browseId", browseId)
            if (!params.isNullOrBlank()) put("params", params)
        }
        return postInnerTube("browse", body).mapCatching {
            InnerTubeParser.parseArtistDiscographyResponse(it, artistName, artistBrowseId)
        }
    }

    suspend fun getAlbum(browseId: String): Result<YtMusicAlbumPage> {
        val body = buildJsonObject {
            put("browseId", browseId)
        }
        return postInnerTube("browse", body).mapCatching {
            InnerTubeParser.parseAlbumResponse(it, browseId)
        }
    }

    suspend fun getPlaylist(
        playlistId: String,
        continuation: String? = null
    ): Result<YtMusicPlaylistPage> {
        val normalizedBrowseId = when {
            playlistId.startsWith("VL") || playlistId.startsWith("MPSP") -> playlistId
            else -> "VL$playlistId"
        }
        val body = buildJsonObject {
            if (continuation.isNullOrBlank()) {
                put("browseId", normalizedBrowseId)
            }
        }
        val queryParams = if (!continuation.isNullOrBlank()) {
            mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")
        } else {
            emptyMap()
        }
        return postInnerTube("browse", body, queryParams).mapCatching {
            InnerTubeParser.parsePlaylistResponse(it, playlistId.removePrefix("VL"))
        }
    }

    suspend fun getLikedSongs(continuation: String? = null): Result<YtMusicPlaylistPage> {
        return getPlaylist(playlistId = "LM", continuation = continuation)
    }

    suspend fun getAllLikedSongs(maxPages: Int = 50): Result<List<YtMusicTrackItem>> {
        val allTracks = mutableListOf<YtMusicTrackItem>()
        val seenTokens = mutableSetOf<String>()
        val firstRes = getLikedSongs()
        val firstPage = firstRes.getOrElse { return Result.failure(it) }
        allTracks.addAll(firstPage.tracks)
        var token = firstPage.continuation
        var page = 1
        while (!token.isNullOrBlank() && page < maxPages && seenTokens.add(token)) {
            val nextPage = getLikedSongs(continuation = token).getOrNull() ?: break
            allTracks.addAll(nextPage.tracks)
            token = nextPage.continuation
            page++
        }
        return Result.success(allTracks.distinctBy { it.playlistSetVideoId ?: it.videoId })
    }

    private suspend fun postBrowsePage(
        browseId: String,
        continuation: String?
    ): Result<JsonObject> {
        val body = buildJsonObject {
            if (continuation.isNullOrBlank()) {
                put("browseId", browseId)
            } else {
                put("continuation", continuation)
            }
        }
        val queryParams = if (!continuation.isNullOrBlank()) {
            mapOf("ctoken" to continuation, "continuation" to continuation, "type" to "next")
        } else {
            emptyMap()
        }
        return postInnerTube("browse", body, queryParams)
    }

    suspend fun getLibraryPlaylists(): Result<List<YtMusicPlaylistItem>> {
        val all = mutableListOf<YtMusicPlaylistItem>()
        val seenTokens = mutableSetOf<String>()
        val firstJson = postBrowsePage("FEmusic_liked_playlists", null).getOrElse { return Result.failure(it) }
        val (firstItems, firstToken) = InnerTubeParser.parseLibraryPlaylistsPage(firstJson)
        all.addAll(firstItems)
        var token = firstToken
        var page = 1
        while (!token.isNullOrBlank() && page < 50 && seenTokens.add(token)) {
            val nextJson = postBrowsePage("FEmusic_liked_playlists", token).getOrNull() ?: break
            val (nextItems, nextToken) = InnerTubeParser.parseLibraryPlaylistsPage(nextJson)
            all.addAll(nextItems)
            token = nextToken
            page++
        }
        return Result.success(all.distinctBy { it.playlistId })
    }

    suspend fun getLibraryAlbums(): Result<List<YtMusicAlbumItem>> {
        val all = mutableListOf<YtMusicAlbumItem>()
        val seenTokens = mutableSetOf<String>()
        val firstJson = postBrowsePage("FEmusic_liked_albums", null).getOrElse { return Result.failure(it) }
        val (firstItems, firstToken) = InnerTubeParser.parseLibraryAlbumsPage(firstJson)
        all.addAll(firstItems)
        var token = firstToken
        var page = 1
        while (!token.isNullOrBlank() && page < 50 && seenTokens.add(token)) {
            val nextJson = postBrowsePage("FEmusic_liked_albums", token).getOrNull() ?: break
            val (nextItems, nextToken) = InnerTubeParser.parseLibraryAlbumsPage(nextJson)
            all.addAll(nextItems)
            token = nextToken
            page++
        }
        return Result.success(all.distinctBy { it.browseId })
    }

    suspend fun getLibraryArtists(): Result<List<YtMusicArtistItem>> {
        val all = mutableListOf<YtMusicArtistItem>()
        val seenTokens = mutableSetOf<String>()
        val firstJson = postBrowsePage("FEmusic_library_corpus_track_artists", null).getOrElse { return Result.failure(it) }
        val (firstItems, firstToken) = InnerTubeParser.parseLibraryArtistsPage(firstJson)
        all.addAll(firstItems)
        var token = firstToken
        var page = 1
        while (!token.isNullOrBlank() && page < 50 && seenTokens.add(token)) {
            val nextJson = postBrowsePage("FEmusic_library_corpus_track_artists", token).getOrNull() ?: break
            val (nextItems, nextToken) = InnerTubeParser.parseLibraryArtistsPage(nextJson)
            all.addAll(nextItems)
            token = nextToken
            page++
        }
        return Result.success(all.distinctBy { it.browseId })
    }

    suspend fun getLibraryPodcasts(): Result<List<YtMusicPlaylistItem>> {
        val all = mutableListOf<YtMusicPlaylistItem>()
        val seenTokens = mutableSetOf<String>()
        val firstJson = postBrowsePage("FEmusic_library_non_music_audio_list", null)
            .getOrElse { return Result.failure(it) }
        val (firstItems, firstToken) = InnerTubeParser.parseLibraryPlaylistsPage(firstJson)
        all.addAll(firstItems)
        var token = firstToken
        var page = 1
        while (!token.isNullOrBlank() && page < 50 && seenTokens.add(token)) {
            val nextJson = postBrowsePage("FEmusic_library_non_music_audio_list", token).getOrNull() ?: break
            val (nextItems, nextToken) = InnerTubeParser.parseLibraryPlaylistsPage(nextJson)
            all.addAll(nextItems)
            token = nextToken
            page++
        }
        return Result.success(all.distinctBy { it.playlistId })
    }

    suspend fun getPodcastsFeed(): Result<List<YtMusicHomeShelf>> {
        return getLibraryPodcasts().map { podcasts ->
            if (podcasts.isNotEmpty()) {
                listOf(
                    YtMusicHomeShelf(
                        title = "Followed Podcasts",
                        items = podcasts.map { YtMusicShelfItem.Playlist(it) }
                    )
                )
            } else {
                emptyList()
            }
        }
    }

    suspend fun setAlbumSaved(audioPlaylistId: String, save: Boolean): Result<Unit> {
        val endpoint = if (save) "like/like" else "like/removelike"
        val body = buildJsonObject {
            putJsonObject("target") {
                put("playlistId", audioPlaylistId)
            }
        }
        return postInnerTube(endpoint, body).map { Unit }
    }

    suspend fun setSongLiked(videoId: String, like: Boolean): Result<Unit> {
        val endpoint = if (like) "like/like" else "like/removelike"
        val body = buildJsonObject {
            putJsonObject("target") {
                put("videoId", videoId)
            }
        }
        return postInnerTube(endpoint, body).map { Unit }
    }

    suspend fun getUpNexts(
        videoId: String,
        playlistId: String? = null
    ): Result<List<YtMusicTrackItem>> {
        val body = buildJsonObject {
            put("videoId", videoId)
            put("enablePersistentPlaylistPanel", true)
            put("isAudioOnly", true)
            if (!playlistId.isNullOrBlank()) {
                put("playlistId", playlistId)
            } else {
                put("playlistId", "RDAMVM$videoId")
            }
        }
        return postInnerTube("next", body).mapCatching {
            InnerTubeParser.parseUpNexts(it)
        }
    }

    /**
     * Resolves a direct audio-only streaming URL via `/player`.
     *
     * Tries `IOS` and `ANDROID` first because both reliably return direct, unencrypted
     * adaptive audio URLs (AAC / Opus) without requiring cipher decryption, bot checks,
     * or web session headers. Falls back to `ANDROID_VR`, `ANDROID_MUSIC`, and `WEB_REMIX`.
     */
    suspend fun getPlaybackStream(videoId: String): Result<YtMusicStreamInfo> {
        // Fast path: if all direct clients recently hit the PO-token cap, skip the ~2s sequential probe
        // and immediately hand off to the full-length YouTube IFrame WebView player.
        if (isDirectStreamBlocked()) {
            return Result.success(
                YtMusicStreamInfo(
                    videoId = videoId,
                    url = "",
                    mimeType = "text/html",
                    bitrate = 0,
                    expiresAtMs = System.currentTimeMillis() + 5 * 60_000L,
                    isPartialFallback = true
                )
            )
        }
        val body = buildJsonObject {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val session = authManager.currentSession()
        // Fast cold probe: check ANDROID_VR (when signed in) and IOS only, cutting cold-start latency
        // from ~2.1s down to <0.7s before tripping the 10-minute WebView fast path.
        val attempts: List<Pair<InnerTubeClientProfile, Boolean>> = buildList {
            if (session.isAuthenticated) {
                add(InnerTubeClientProfile.ANDROID_VR to true)
            }
            add(InnerTubeClientProfile.IOS to false)
        }
        var firstPartialFallback: YtMusicStreamInfo? = null
        var lastError: Throwable? = null
        for ((profile, withAuth) in attempts) {
            val ua = userAgentFor(profile)
            val result = postInnerTube(
                endpoint = "player",
                payload = body,
                profile = profile,
                includeAuthHeaders = withAuth
            ).mapCatching { json ->
                InnerTubeParser.parsePlayerStream(json, videoId).getOrThrow().copy(userAgent = ua)
            }
            if (result.isSuccess) {
                val info = result.getOrThrow()
                val startOk = probeStreamRange(info.url, ua, 0L, 1023L)
                if (!startOk) {
                    android.util.Log.w("YtMusicStream", "Start probe rejected for $videoId via $profile (auth=$withAuth)")
                    lastError = YtMusicException.Unplayable("Stream URL rejected by YouTube ($profile).")
                    continue
                }
                val clen = info.contentLength ?: 0L
                val midOk = if (clen > 1_600_000L) {
                    probeStreamRange(info.url, ua, 1_500_000L, 1_501_023L)
                } else {
                    true
                }
                if (midOk) {
                    android.util.Log.i("YtMusicStream", "Resolved FULL seekable $videoId via $profile (auth=$withAuth, ${info.mimeType}, ${info.bitrate}bps)")
                    return Result.success(info)
                } else {
                    android.util.Log.w("YtMusicStream", "Mid-file seek probe 403 for $videoId via $profile (auth=$withAuth), trying next")
                    if (firstPartialFallback == null) firstPartialFallback = info
                }
            } else {
                android.util.Log.w("YtMusicStream", "Profile $profile (auth=$withAuth) failed for $videoId: ${result.exceptionOrNull()?.message}")
                lastError = result.exceptionOrNull()
            }
        }
        firstPartialFallback?.let { fallback ->
            val until = System.currentTimeMillis() + DIRECT_BLOCK_BACKOFF_MS
            directStreamsBlockedUntilMs = until
            onDirectStreamBlockedChanged?.invoke(until)
            android.util.Log.w("YtMusicStream", "All direct clients hit PO-token cap for $videoId; caching web-player fast path")
            return Result.success(fallback.copy(isPartialFallback = true))
        }
        return Result.failure(
            lastError ?: YtMusicException.Network("Could not resolve playable audio stream.")
        )
    }

    private fun userAgentFor(profile: InnerTubeClientProfile): String = when (profile) {
        InnerTubeClientProfile.IOS -> IOS_USER_AGENT
        InnerTubeClientProfile.ANDROID -> ANDROID_USER_AGENT
        InnerTubeClientProfile.ANDROID_VR -> ANDROID_VR_USER_AGENT
        InnerTubeClientProfile.ANDROID_MUSIC -> ANDROID_MUSIC_USER_AGENT
        InnerTubeClientProfile.WEB_REMIX -> WEB_USER_AGENT
    }

    private suspend fun probeStreamRange(
        url: String,
        userAgent: String,
        startByte: Long,
        endByte: Long
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", userAgent)
                .header("Range", "bytes=$startByte-$endByte")
                .header("Accept", "*/*")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                resp.code == 200 || resp.code == 206
            }
        }.getOrDefault(false)
    }

    private enum class InnerTubeClientProfile {
        WEB_REMIX,
        IOS,
        ANDROID,
        ANDROID_VR,
        ANDROID_MUSIC
    }

    private suspend fun postInnerTube(
        endpoint: String,
        payload: JsonObject,
        queryParams: Map<String, String> = emptyMap(),
        profile: InnerTubeClientProfile = InnerTubeClientProfile.WEB_REMIX,
        includeAuthHeaders: Boolean = (profile == InnerTubeClientProfile.WEB_REMIX)
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        val session = authManager.currentSession()
        if (profile == InnerTubeClientProfile.WEB_REMIX) {
            ensurePublicConfig(session)
        }

        val requestBodyObj = buildJsonObject {
            payload.forEach { (k, v) -> put(k, v) }
            putJsonObject("context") {
                putJsonObject("client") {
                    when (profile) {
                        InnerTubeClientProfile.ANDROID -> {
                            put("clientName", "ANDROID")
                            put("clientVersion", DEFAULT_ANDROID_VERSION)
                            put("androidSdkVersion", 34)
                            put("hl", "en")
                            put("gl", "US")
                        }
                        InnerTubeClientProfile.ANDROID_VR -> {
                            put("clientName", "ANDROID_VR")
                            put("clientVersion", DEFAULT_ANDROID_VR_VERSION)
                            put("deviceMake", "Oculus")
                            put("deviceModel", "Quest 3")
                            put("androidSdkVersion", 32)
                            put("hl", "en")
                            put("gl", "US")
                        }
                        InnerTubeClientProfile.IOS -> {
                            put("clientName", "IOS")
                            put("clientVersion", DEFAULT_IOS_VERSION)
                            put("deviceMake", "Apple")
                            put("deviceModel", "iPhone16,2")
                            put("osName", "iPhone")
                            put("osVersion", "18.3.2.22D82")
                            put("hl", "en")
                            put("gl", "US")
                        }
                        InnerTubeClientProfile.ANDROID_MUSIC -> {
                            put("clientName", "ANDROID_MUSIC")
                            put("clientVersion", DEFAULT_ANDROID_MUSIC_VERSION)
                            put("androidSdkVersion", 34)
                            put("hl", "en")
                            put("gl", "US")
                        }
                        InnerTubeClientProfile.WEB_REMIX -> {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", cachedClientVersion)
                            put("hl", "en")
                            put("gl", "US")
                        }
                    }
                }
            }
        }

        val baseUrl = when (profile) {
            InnerTubeClientProfile.IOS,
            InnerTubeClientProfile.ANDROID,
            InnerTubeClientProfile.ANDROID_VR -> {
                if (session.baseUrl.isBlank() || session.baseUrl == YtMusicSession.DEFAULT_BASE_URL) {
                    YOUTUBE_ORIGIN
                } else {
                    session.effectiveBaseUrl
                }
            }
            InnerTubeClientProfile.WEB_REMIX, InnerTubeClientProfile.ANDROID_MUSIC -> session.effectiveBaseUrl
        }

        val urlBuilder = StringBuilder()
            .append(baseUrl)
            .append("/youtubei/v1/")
            .append(endpoint)
        val params = LinkedHashMap<String, String>()
        if (profile == InnerTubeClientProfile.WEB_REMIX) {
            cachedApiKey?.takeIf { it.isNotBlank() }?.let { params["key"] = it }
        }
        params["prettyPrint"] = "false"
        params.putAll(queryParams)
        if (params.isNotEmpty()) {
            urlBuilder.append('?')
            urlBuilder.append(params.entries.joinToString("&") { "${it.key}=${it.value}" })
        }

        val reqBuilder = Request.Builder()
            .url(urlBuilder.toString())
            .post(requestBodyObj.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")

        when (profile) {
            InnerTubeClientProfile.ANDROID -> {
                reqBuilder
                    .header("User-Agent", ANDROID_USER_AGENT)
                    .header("X-YouTube-Client-Name", "3")
                    .header("X-YouTube-Client-Version", DEFAULT_ANDROID_VERSION)
            }
            InnerTubeClientProfile.ANDROID_VR -> {
                reqBuilder
                    .header("User-Agent", ANDROID_VR_USER_AGENT)
                    .header("X-YouTube-Client-Name", "28")
                    .header("X-YouTube-Client-Version", DEFAULT_ANDROID_VR_VERSION)
                if (includeAuthHeaders) {
                    reqBuilder.header("Origin", YOUTUBE_ORIGIN)
                    YtMusicAuthManager.buildAuthHeaders(session, origin = YOUTUBE_ORIGIN).forEach { (k, v) ->
                        reqBuilder.header(k, v)
                    }
                }
            }
            InnerTubeClientProfile.IOS -> {
                reqBuilder
                    .header("User-Agent", IOS_USER_AGENT)
                    .header("X-YouTube-Client-Name", "5")
                    .header("X-YouTube-Client-Version", DEFAULT_IOS_VERSION)
            }
            InnerTubeClientProfile.ANDROID_MUSIC -> {
                reqBuilder
                    .header("User-Agent", ANDROID_MUSIC_USER_AGENT)
                    .header("X-YouTube-Client-Name", "21")
                    .header("X-YouTube-Client-Version", DEFAULT_ANDROID_MUSIC_VERSION)
                if (includeAuthHeaders) {
                    reqBuilder.header("Origin", YtMusicSession.ORIGIN)
                    YtMusicAuthManager.buildAuthHeaders(session, origin = YtMusicSession.ORIGIN).forEach { (k, v) ->
                        reqBuilder.header(k, v)
                    }
                }
            }
            InnerTubeClientProfile.WEB_REMIX -> {
                reqBuilder
                    .header("Origin", YtMusicSession.ORIGIN)
                    .header("X-Origin", YtMusicSession.ORIGIN)
                    .header("Referer", "${YtMusicSession.ORIGIN}/")
                    .header("User-Agent", WEB_USER_AGENT)
                    .header("X-YouTube-Client-Name", "67")
                    .header("X-YouTube-Client-Version", cachedClientVersion)
                if (includeAuthHeaders) {
                    YtMusicAuthManager.buildAuthHeaders(session, origin = YtMusicSession.ORIGIN).forEach { (k, v) ->
                        reqBuilder.header(k, v)
                    }
                }
            }
        }

        try {
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.code == 401 || response.code == 403) {
                    return@withContext Result.failure(YtMusicException.AuthExpired())
                }
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(raw)
                    val msg = if (!detail.isNullOrBlank()) {
                        "YouTube Music returned HTTP ${response.code}: $detail"
                    } else {
                        "YouTube Music returned HTTP ${response.code}."
                    }
                    return@withContext Result.failure(YtMusicException.Network(msg))
                }
                val parsed = InnerTubeParser.parseJsonObject(raw)
                Result.success(parsed)
            }
        } catch (e: IOException) {
            Result.failure(
                YtMusicException.Network(
                    e.localizedMessage ?: "Network error contacting YouTube Music.",
                    e
                )
            )
        } catch (e: Exception) {
            Result.failure(
                YtMusicException.Parse(
                    e.localizedMessage ?: "Failed to parse YouTube Music response.",
                    e
                )
            )
        }
    }

    private fun extractErrorMessage(raw: String): String? = runCatching {
        val obj = InnerTubeParser.parseJsonObject(raw)
        val err = obj["error"] as? JsonObject ?: return@runCatching null
        err["message"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val DIRECT_BLOCK_BACKOFF_MS = 6L * 60L * 60_000L
        private const val YOUTUBE_ORIGIN = "https://www.youtube.com"
        private const val DEFAULT_WEB_REMIX_VERSION = "1.20250101.01.00"
        private const val DEFAULT_ANDROID_VERSION = "20.10.38"
        private const val DEFAULT_ANDROID_VR_VERSION = "1.60.19"
        private const val DEFAULT_IOS_VERSION = "20.10.4"
        private const val DEFAULT_ANDROID_MUSIC_VERSION = "8.05.51"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val ANDROID_USER_AGENT =
            "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
        private const val ANDROID_VR_USER_AGENT =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        private const val IOS_USER_AGENT =
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
        private const val ANDROID_MUSIC_USER_AGENT =
            "com.google.android.apps.youtube.music/8.05.51 (Linux; U; Android 14; en_US; Pixel 8) gzip"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
