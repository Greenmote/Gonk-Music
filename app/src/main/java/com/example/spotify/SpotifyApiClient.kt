package com.example.spotify

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Production Spotify Web API client (Personal Tier compatible):
 * - Full paginated library endpoints: /v1/me/tracks, /v1/me/albums (with inline tracks),
 *   /v1/albums/{id}/tracks, /v1/me/following?type=artist, /v1/artists/{id}/albums,
 *   /v1/me/playlists, /v1/playlists/{id}/items (with /tracks fallback)
 * - Unified Library save/remove/contains: PUT/DELETE /v1/me/library, GET /v1/me/library/contains
 *   (with automatic fallback to /v1/me/tracks for track URIs if needed)
 * - Automatic HTTP 429 Retry-After backoff so full large libraries never abort mid-sync
 * - Player control endpoints: /v1/me/player, /v1/me/player/devices, /v1/me/player/play,
 *   /v1/me/player/pause, /v1/me/player/next, /v1/me/player/previous, /v1/me/player/seek,
 *   /v1/me/player/shuffle, /v1/me/player/repeat, /v1/me/player/volume
 *
 * Security: Bearer tokens are strictly confined to HTTPS requests targeting api.spotify.com.
 */
class SpotifyApiClient(
    private val authManager: SpotifyAuthManager,
    private val httpClient: OkHttpClient = SpotifyAuthManager.defaultHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    @Volatile
    private var artistAlbumsMaxLimit: Int = 50
    @Volatile
    private var savedAlbumsMaxLimit: Int = 50
    @Volatile
    private var albumTracksMaxLimit: Int = 50
    @Volatile
    private var likedSongsMaxLimit: Int = 50
    @Volatile
    private var followedArtistsMaxLimit: Int = 50
    @Volatile
    private var playlistsMaxLimit: Int = 50
    @Volatile
    private var playlistItemsMaxLimit: Int = 100

    private fun isLimitOrBadRequestError(err: Throwable?): Boolean {
        val msg = err?.message.orEmpty()
        return msg.contains("limit", ignoreCase = true) ||
            msg.contains("400", ignoreCase = true) ||
            msg.contains("bad request", ignoreCase = true) ||
            msg.contains("invalid", ignoreCase = true)
    }

    private suspend fun executePaginatedWithLimitFallback(
        nextUrl: String?,
        requestedLimit: Int,
        currentMaxLimit: Int,
        onUpdateMaxLimit: (Int) -> Unit,
        urlForLimit: (Int) -> String,
        maxRateLimitRetries: Int = MAX_RATE_LIMIT_RETRIES,
        maxRetryWaitSeconds: Long = 15L
    ): Result<JsonElement> {
        if (!nextUrl.isNullOrBlank() && isTrustedSpotifyApiUrl(nextUrl)) {
            return executeJson(
                method = "GET",
                url = nextUrl,
                maxRateLimitRetries = maxRateLimitRetries,
                maxRetryWaitSeconds = maxRetryWaitSeconds
            )
        }
        val effectiveLimit = requestedLimit.coerceIn(1, currentMaxLimit)
        var res = executeJson(
            method = "GET",
            url = urlForLimit(effectiveLimit),
            maxRateLimitRetries = maxRateLimitRetries,
            maxRetryWaitSeconds = maxRetryWaitSeconds
        )
        if (res.isSuccess || !isLimitOrBadRequestError(res.exceptionOrNull())) {
            return res
        }
        val fallbackSteps = listOf(20, 10).filter { it < effectiveLimit }
        for (stepLimit in fallbackSteps) {
            val fallbackRes = executeJson(
                method = "GET",
                url = urlForLimit(stepLimit),
                maxRateLimitRetries = maxRateLimitRetries,
                maxRetryWaitSeconds = maxRetryWaitSeconds
            )
            if (fallbackRes.isSuccess) {
                onUpdateMaxLimit(stepLimit)
                return fallbackRes
            }
            res = fallbackRes
            if (!isLimitOrBadRequestError(fallbackRes.exceptionOrNull())) {
                break
            }
        }
        return res
    }

    suspend fun getCurrentUserProfile(): Result<SpotifyUserProfile> {
        return executeJson("GET", "$API_BASE/me").map { root ->
            val obj = root.jsonObject
            SpotifyUserProfile(
                id = obj.str("id"),
                displayName = obj.str("display_name").ifBlank { obj.str("id").ifBlank { "Spotify User" } },
                product = obj.str("product"),
                imageUrl = obj.firstImageUrl()
            )
        }
    }

    suspend fun getLikedSongs(nextUrl: String? = null, limit: Int = 50): Result<SpotifyPageResult<SpotifyTrackItem>> {
        return executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = likedSongsMaxLimit,
            onUpdateMaxLimit = { likedSongsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/me/tracks?limit=$lim" }
        ).map { root ->
            val obj = root.jsonObject
            val items = obj.arr("items").mapNotNull { entry ->
                val entryObj = entry.objOrNull() ?: return@mapNotNull null
                val trackObj = entryObj["track"]?.objOrNull() ?: entryObj["item"]?.objOrNull() ?: entryObj
                trackObj.toTrackItem()
            }
            SpotifyPageResult(
                items = items,
                nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = obj.int("total", items.size)
            )
        }
    }

    suspend fun getSavedAlbums(nextUrl: String? = null, limit: Int = 50): Result<SpotifyPageResult<SpotifyAlbumItem>> {
        return executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = savedAlbumsMaxLimit,
            onUpdateMaxLimit = { savedAlbumsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/me/albums?limit=$lim" }
        ).map { root ->
            parseSavedAlbumsPage(root.jsonObject)
        }
    }

    internal fun parseSavedAlbumsPage(obj: JsonObject): SpotifyPageResult<SpotifyAlbumItem> {
        val items = obj.arr("items").mapNotNull { entry ->
            val entryObj = entry.objOrNull() ?: return@mapNotNull null
            val albumObj = entryObj["album"]?.objOrNull() ?: entryObj
            albumObj.toAlbumItem()
        }
        return SpotifyPageResult(
            items = items,
            nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
            total = obj.int("total", items.size)
        )
    }

    suspend fun getAlbumTracksPage(
        album: SpotifyAlbumItem,
        nextUrl: String? = null,
        limit: Int = 50
    ): Result<SpotifyPageResult<SpotifyTrackItem>> {
        val safeId = Uri.encode(album.id)
        return executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = albumTracksMaxLimit,
            onUpdateMaxLimit = { albumTracksMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/albums/$safeId/tracks?limit=$lim" }
        ).map { root ->
            val obj = root.jsonObject
            val items = obj.arr("items").mapNotNull { el ->
                el.objOrNull()?.toTrackItem(
                    fallbackAlbumId = album.id,
                    fallbackAlbumName = album.name,
                    fallbackAlbumArtist = album.artists.substringBefore(",").trim().ifBlank { album.artists },
                    fallbackAlbumArt = album.imageUrl,
                    fallbackReleaseYear = album.releaseYear?.toIntOrNull()
                )
            }
            SpotifyPageResult(
                items = items,
                nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = obj.int("total", items.size)
            )
        }
    }

    suspend fun getFollowedArtists(nextUrl: String? = null, limit: Int = 50): Result<SpotifyPageResult<SpotifyArtistItem>> {
        return executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = followedArtistsMaxLimit,
            onUpdateMaxLimit = { followedArtistsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/me/following?type=artist&limit=$lim" }
        ).map { root ->
            val artistsObj = root.jsonObject["artists"]?.objOrNull() ?: return@map SpotifyPageResult(emptyList(), null, 0)
            val items = artistsObj.arr("items").mapNotNull { el ->
                el.objOrNull()?.toArtistItem()
            }
            SpotifyPageResult(
                items = items,
                nextUrl = artistsObj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = artistsObj.int("total", items.size),
                nextCursor = artistsObj["cursors"]?.objOrNull()?.strOrNull("after")
            )
        }
    }

    suspend fun getPlaylists(nextUrl: String? = null, limit: Int = 50): Result<SpotifyPageResult<SpotifyPlaylistItem>> {
        return executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = playlistsMaxLimit,
            onUpdateMaxLimit = { playlistsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/me/playlists?limit=$lim" }
        ).map { root ->
            val obj = root.jsonObject
            val items = obj.arr("items").mapNotNull { el ->
                el.objOrNull()?.toPlaylistItem()
            }
            SpotifyPageResult(
                items = items,
                nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = obj.int("total", items.size)
            )
        }
    }

    /**
     * Searches the entire Spotify catalog (tracks, artists, albums, playlists).
     * Strictly uses limit <= 10 per type for Spotify Web API Personal Tier compatibility.
     */
    suspend fun searchCatalog(query: String, limit: Int = 10): Result<SpotifySearchResults> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return Result.success(SpotifySearchResults())
        val safeLimit = limit.coerceIn(1, 10)
        val encoded = Uri.encode(trimmed)
        val url = "$API_BASE/search?q=$encoded&type=track,artist,album,playlist&limit=$safeLimit"
        return executeJson(
            method = "GET",
            url = url,
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            parseSearchResults(trimmed, root.jsonObject)
        }
    }

    suspend fun getArtist(artistId: String): Result<SpotifyArtistItem> {
        val safeId = Uri.encode(artistId.trim())
        return executeJson(
            method = "GET",
            url = "$API_BASE/artists/$safeId",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).mapCatching { root ->
            root.jsonObject.toArtistItem() ?: error("Could not parse Spotify artist.")
        }
    }

    /**
     * Fetches an artist's top tracks. Tries `/v1/artists/{id}/top-tracks` first and falls back to
     * a filtered catalog search (`artist:"..."`) so Personal Tier sandbox apps always show top songs.
     */
    suspend fun getArtistTopTracks(artistId: String, artistName: String): Result<List<SpotifyTrackItem>> {
        val safeId = Uri.encode(artistId.trim())
        val direct = executeJson(
            method = "GET",
            url = "$API_BASE/artists/$safeId/top-tracks",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            root.jsonObject.arr("tracks").mapNotNull { it.objOrNull()?.toTrackItem() }
        }
        val directTracks = direct.getOrNull().orEmpty()
        if (directTracks.isNotEmpty()) {
            return Result.success(directTracks)
        }

        val cleanName = artistName.trim().replace("\"", "")
        if (cleanName.isBlank()) return direct
        val query = Uri.encode("artist:\"$cleanName\"")
        val searchFallback = executeJson(
            method = "GET",
            url = "$API_BASE/search?q=$query&type=track&limit=10",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            val items = root.jsonObject["tracks"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toTrackItem() }
                .orEmpty()
            val exactMatches = items.filter { track ->
                track.primaryArtistId == artistId ||
                    track.artists.contains(cleanName, ignoreCase = true)
            }
            (if (exactMatches.isNotEmpty()) exactMatches else items).distinctBy { it.uri }
        }
        return if (searchFallback.isSuccess) searchFallback else direct
    }

    /**
     * Fetches a single paginated slice of an artist's discography.
     * Remembers if Spotify Personal Tier / Dev Mode caps `limit` at 10 (HTTP 400) so we never
     * waste duplicate calls or blindly retry on HTTP 429 rate limits.
     */
    suspend fun getArtistAlbumsPage(
        artistId: String,
        includeGroups: String = "album,single,compilation",
        nextUrl: String? = null,
        limit: Int = 50
    ): Result<SpotifyPageResult<SpotifyAlbumItem>> {
        val safeId = Uri.encode(artistId.trim())
        val sanitizedGroups = sanitizeIncludeGroups(includeGroups)
        var res = executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = limit.coerceIn(1, 50),
            currentMaxLimit = artistAlbumsMaxLimit,
            onUpdateMaxLimit = { artistAlbumsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/artists/$safeId/albums?include_groups=$sanitizedGroups&limit=$lim" },
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        )
        if (res.isFailure && nextUrl.isNullOrBlank() && isLimitOrBadRequestError(res.exceptionOrNull())) {
            val bareFallback = executeJson(
                method = "GET",
                url = "$API_BASE/artists/$safeId/albums?limit=10",
                maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
                maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
            )
            if (bareFallback.isSuccess) {
                artistAlbumsMaxLimit = 10
                res = bareFallback
            }
        }
        return res.map { root ->
            val obj = root.jsonObject
            val items = obj.arr("items").mapNotNull { it.objOrNull()?.toAlbumItem() }
            SpotifyPageResult(
                items = items,
                nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = obj.int("total", items.size)
            )
        }
    }

    /**
     * Fallback discography search when `/v1/artists/{id}/albums` fails or is rate-limited/restricted.
     * Uses Personal Tier safe `limit <= 10` catalog search (`artist:"..."`).
     */
    suspend fun searchArtistAlbumsFallback(
        artistId: String,
        artistName: String,
        limit: Int = 10
    ): Result<List<SpotifyAlbumItem>> {
        val cleanName = artistName.trim().replace("\"", "")
        if (cleanName.isBlank()) return Result.success(emptyList())
        val safeLimit = limit.coerceIn(1, 10)
        val encoded = Uri.encode("artist:\"$cleanName\"")
        return executeJson(
            method = "GET",
            url = "$API_BASE/search?q=$encoded&type=album&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            val items = root.jsonObject["albums"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toAlbumItem() }
                .orEmpty()
            val exactMatches = items.filter { alb ->
                alb.artists.contains(cleanName, ignoreCase = true)
            }
            mergeAndDeduplicateArtistAlbums(
                emptyList(),
                if (exactMatches.isNotEmpty()) exactMatches else items
            )
        }
    }

    /**
     * Fallback track lookup when `/v1/albums/{id}` and `/v1/albums/{id}/tracks` fail or are rate-limited.
     */
    suspend fun searchAlbumTracksFallback(
        albumId: String,
        albumName: String,
        artistName: String,
        limit: Int = 10
    ): Result<List<SpotifyTrackItem>> {
        val cleanAlbum = albumName.trim().replace("\"", "")
        val cleanArtist = artistName.substringBefore(",").trim().replace("\"", "")
        if (cleanAlbum.isBlank()) return Result.success(emptyList())
        val safeLimit = limit.coerceIn(1, 10)
        val rawQuery = if (cleanArtist.isNotBlank() && !cleanArtist.equals("Unknown Artist", ignoreCase = true)) {
            "album:\"$cleanAlbum\" artist:\"$cleanArtist\""
        } else {
            "album:\"$cleanAlbum\""
        }
        val encoded = Uri.encode(rawQuery)
        return executeJson(
            method = "GET",
            url = "$API_BASE/search?q=$encoded&type=track&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            val items = root.jsonObject["tracks"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toTrackItem() }
                .orEmpty()
            val exactMatches = items.filter { track ->
                track.albumId == albumId || track.albumName.equals(cleanAlbum, ignoreCase = true)
            }
            (if (exactMatches.isNotEmpty()) exactMatches else items)
                .distinctBy { it.uri }
                .sortedWith(
                    compareBy<SpotifyTrackItem> { it.discNumber.takeIf { d -> d > 0 } ?: 1 }
                        .thenBy { it.trackNumber.takeIf { n -> n > 0 } ?: Int.MAX_VALUE }
                )
        }
    }

    /**
     * Fetches an artist's releases across up to [maxPages] pages, deduplicated and sorted cleanly.
     */
    suspend fun getArtistAlbums(
        artistId: String,
        limit: Int = 50,
        maxPages: Int = 25,
        includeGroups: String = "album,single,compilation"
    ): Result<List<SpotifyAlbumItem>> {
        val collected = mutableListOf<SpotifyAlbumItem>()
        var nextUrl: String? = null
        var page = 0
        while (page < maxPages) {
            val res = getArtistAlbumsPage(
                artistId = artistId,
                includeGroups = includeGroups,
                nextUrl = nextUrl,
                limit = limit
            )
            if (res.isFailure) {
                return if (collected.isNotEmpty()) {
                    Result.success(mergeAndDeduplicateArtistAlbums(emptyList(), collected))
                } else {
                    Result.failure(res.exceptionOrNull()!!)
                }
            }
            val pageData = res.getOrThrow()
            collected.addAll(pageData.items)
            nextUrl = pageData.nextUrl
            page++
            if (nextUrl == null) break
        }
        return Result.success(mergeAndDeduplicateArtistAlbums(emptyList(), collected))
    }

    suspend fun getAlbum(albumId: String): Result<SpotifyAlbumItem> {
        val safeId = Uri.encode(albumId.trim())
        return executeJson(
            method = "GET",
            url = "$API_BASE/albums/$safeId",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).mapCatching { root ->
            root.jsonObject.toAlbumItem() ?: error("Could not parse Spotify album.")
        }
    }

    suspend fun getPlaylistSummary(playlistId: String): Result<SpotifyPlaylistItem> {
        val safeId = Uri.encode(playlistId.trim())
        val fields = Uri.encode("id,uri,name,description,images,owner(display_name,id),tracks(total)")
        return executeJson(
            method = "GET",
            url = "$API_BASE/playlists/$safeId?fields=$fields",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).mapCatching { root ->
            root.jsonObject.toPlaylistItem() ?: error("Could not parse Spotify playlist.")
        }
    }

    suspend fun getRecentlyPlayedWithContexts(limit: Int = 30): Result<SpotifyRecentlyPlayedResponse> {
        val safeLimit = limit.coerceIn(1, 50)
        return executeJson(
            method = "GET",
            url = "$API_BASE/me/player/recently-played?limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            val items = root.jsonObject.arr("items")
            val tracks = mutableListOf<SpotifyTrackItem>()
            val contextUris = mutableListOf<String>()
            items.forEach { el ->
                val entry = el.objOrNull() ?: return@forEach
                entry["track"]?.objOrNull()?.toTrackItem()?.let { tracks.add(it) }
                val ctxUri = entry["context"]?.objOrNull()?.strOrNull("uri")
                if (!ctxUri.isNullOrBlank() && isValidSpotifyUri(ctxUri)) {
                    contextUris.add(ctxUri)
                }
            }
            SpotifyRecentlyPlayedResponse(
                tracks = tracks.distinctBy { it.uri },
                contextUris = contextUris.distinct()
            )
        }
    }

    suspend fun getRecentlyPlayed(limit: Int = 20): Result<List<SpotifyTrackItem>> {
        return getRecentlyPlayedWithContexts(limit).map { it.tracks }
    }

    suspend fun getUserTopTracks(
        limit: Int = 20,
        timeRange: String = "short_term"
    ): Result<List<SpotifyTrackItem>> {
        val safeLimit = limit.coerceIn(1, 20)
        val safeRange = Uri.encode(timeRange)
        return executeJson(
            method = "GET",
            url = "$API_BASE/me/top/tracks?time_range=$safeRange&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            root.jsonObject.arr("items").mapNotNull { it.objOrNull()?.toTrackItem() }
        }
    }

    suspend fun getUserTopArtists(
        limit: Int = 20,
        timeRange: String = "short_term"
    ): Result<List<SpotifyArtistItem>> {
        val safeLimit = limit.coerceIn(1, 20)
        val safeRange = Uri.encode(timeRange)
        return executeJson(
            method = "GET",
            url = "$API_BASE/me/top/artists?time_range=$safeRange&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            root.jsonObject.arr("items").mapNotNull { it.objOrNull()?.toArtistItem() }
        }
    }

    suspend fun getNewReleases(limit: Int = 10): Result<List<SpotifyAlbumItem>> {
        val safeLimit = limit.coerceIn(1, 20)
        return executeJson(
            method = "GET",
            url = "$API_BASE/browse/new-releases?limit=$safeLimit",
            maxRateLimitRetries = 0,
            maxRetryWaitSeconds = 1L
        ).map { root ->
            root.jsonObject["albums"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toAlbumItem() }
                .orEmpty()
        }
    }

    /**
     * Searches Spotify playlists (Personal Tier safe `limit <= 10`) for official "This Is ..." / "... Radio" mixes.
     */
    suspend fun searchPlaylists(query: String, limit: Int = 6): Result<List<SpotifyPlaylistItem>> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return Result.success(emptyList())
        val safeLimit = limit.coerceIn(1, 10)
        val encoded = Uri.encode(trimmed)
        return executeJson(
            method = "GET",
            url = "$API_BASE/search?q=$encoded&type=playlist&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            root.jsonObject["playlists"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toPlaylistItem() }
                .orEmpty()
        }
    }

    /**
     * Searches Spotify catalog for artists & albums sharing a genre (used for "More like [Artist]" Home shelves).
     */
    suspend fun searchSimilarByGenre(
        genre: String,
        limit: Int = 8
    ): Result<Pair<List<SpotifyArtistItem>, List<SpotifyAlbumItem>>> {
        val cleanGenre = genre.trim().replace("\"", "")
        if (cleanGenre.isBlank()) return Result.success(emptyList<SpotifyArtistItem>() to emptyList())
        val safeLimit = limit.coerceIn(1, 10)
        val encoded = Uri.encode("genre:\"$cleanGenre\"")
        return executeJson(
            method = "GET",
            url = "$API_BASE/search?q=$encoded&type=artist,album&limit=$safeLimit",
            maxRateLimitRetries = INTERACTIVE_RATE_LIMIT_RETRIES,
            maxRetryWaitSeconds = INTERACTIVE_MAX_RETRY_WAIT_SEC
        ).map { root ->
            val obj = root.jsonObject
            val artists = obj["artists"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toArtistItem() }
                .orEmpty()
            val albums = obj["albums"]?.objOrNull()?.arr("items")
                ?.mapNotNull { it.objOrNull()?.toAlbumItem() }
                .orEmpty()
            artists to albums
        }
    }

    /**
     * Retrieves a paginated slice of playlist tracks using Spotify's current `/items` endpoint,
     * falling back to `/tracks` if an account/playlist requires the legacy path.
     */
    suspend fun getPlaylistItemsPage(
        playlistId: String,
        nextUrl: String? = null,
        limit: Int = 100
    ): Result<SpotifyPageResult<SpotifyTrackItem>> {
        val safeId = Uri.encode(playlistId)
        val safeLimit = limit.coerceIn(1, playlistItemsMaxLimit)
        val primaryResult = executePaginatedWithLimitFallback(
            nextUrl = nextUrl,
            requestedLimit = safeLimit,
            currentMaxLimit = playlistItemsMaxLimit,
            onUpdateMaxLimit = { playlistItemsMaxLimit = it },
            urlForLimit = { lim -> "$API_BASE/playlists/$safeId/items?limit=$lim&additional_types=track" }
        )
        val resolvedRoot = if (primaryResult.isSuccess || !nextUrl.isNullOrBlank()) {
            primaryResult
        } else {
            // Fallback to /tracks endpoint if /items returned an error on the initial page
            executePaginatedWithLimitFallback(
                nextUrl = null,
                requestedLimit = safeLimit,
                currentMaxLimit = playlistItemsMaxLimit,
                onUpdateMaxLimit = { playlistItemsMaxLimit = it },
                urlForLimit = { lim -> "$API_BASE/playlists/$safeId/tracks?limit=$lim&additional_types=track" }
            )
        }

        return resolvedRoot.map { root ->
            val obj = root.jsonObject
            val items = obj.arr("items").mapNotNull { entry ->
                val entryObj = entry.objOrNull() ?: return@mapNotNull null
                if (entryObj["is_local"]?.jsonPrimitive?.booleanOrNull == true) return@mapNotNull null
                val trackObj = entryObj["item"]?.objOrNull() ?: entryObj["track"]?.objOrNull()
                trackObj?.toTrackItem()
            }
            SpotifyPageResult(
                items = items,
                nextUrl = obj.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) },
                total = obj.int("total", items.size)
            )
        }
    }

    /**
     * Checks saved/followed status using Spotify's unified endpoint (`GET /v1/me/library/contains?uris=...`),
     * with automatic type-specific fallbacks for tracks, albums, and artists.
     */
    suspend fun checkLibraryContains(uris: List<String>): Result<Map<String, Boolean>> {
        val validUris = uris.distinct().filter { isValidSpotifyUri(it) }
        if (validUris.isEmpty()) return Result.success(emptyMap())

        val resultMap = mutableMapOf<String, Boolean>()
        for (chunk in validUris.chunked(40)) {
            val encodedUris = Uri.encode(chunk.joinToString(","))
            val res = executeJson("GET", "$API_BASE/me/library/contains?uris=$encodedUris")
            if (res.isSuccess) {
                val arr = res.getOrNull() as? JsonArray
                if (arr != null) {
                    chunk.forEachIndexed { idx, uri ->
                        resultMap[uri] = arr.getOrNull(idx)?.jsonPrimitive?.booleanOrNull ?: false
                    }
                    continue
                }
            }

            var handledAnyFallback = false
            val trackPairs = chunk.mapNotNull { uri -> extractTrackIdFromUri(uri)?.let { uri to it } }
            if (trackPairs.isNotEmpty()) {
                handledAnyFallback = true
                val encodedIds = Uri.encode(trackPairs.joinToString(",") { it.second })
                executeJson("GET", "$API_BASE/me/tracks/contains?ids=$encodedIds").onSuccess { el ->
                    val arr = el as? JsonArray
                    trackPairs.forEachIndexed { idx, (uri, _) ->
                        resultMap[uri] = arr?.getOrNull(idx)?.jsonPrimitive?.booleanOrNull ?: false
                    }
                }
            }

            val albumPairs = chunk.mapNotNull { uri -> extractAlbumIdFromUri(uri)?.let { uri to it } }
            if (albumPairs.isNotEmpty()) {
                handledAnyFallback = true
                val encodedIds = Uri.encode(albumPairs.joinToString(",") { it.second })
                executeJson("GET", "$API_BASE/me/albums/contains?ids=$encodedIds").onSuccess { el ->
                    val arr = el as? JsonArray
                    albumPairs.forEachIndexed { idx, (uri, _) ->
                        resultMap[uri] = arr?.getOrNull(idx)?.jsonPrimitive?.booleanOrNull ?: false
                    }
                }
            }

            val artistPairs = chunk.mapNotNull { uri -> extractArtistIdFromUri(uri)?.let { uri to it } }
            if (artistPairs.isNotEmpty()) {
                handledAnyFallback = true
                val encodedIds = Uri.encode(artistPairs.joinToString(",") { it.second })
                executeJson("GET", "$API_BASE/me/following/contains?type=artist&ids=$encodedIds").onSuccess { el ->
                    val arr = el as? JsonArray
                    artistPairs.forEachIndexed { idx, (uri, _) ->
                        resultMap[uri] = arr?.getOrNull(idx)?.jsonPrimitive?.booleanOrNull ?: false
                    }
                }
            }

            if (!handledAnyFallback) {
                res.onFailure { return Result.failure(it) }
            }
        }
        return Result.success(resultMap)
    }

    /**
     * Saves/likes/follows an item on Spotify using the unified endpoint `PUT /v1/me/library?uris=...`,
     * with automatic fallbacks to `/v1/me/tracks`, `/v1/me/albums`, and `/v1/me/following?type=artist`.
     */
    suspend fun saveToLibrary(uri: String): Result<Unit> {
        val trimmed = uri.trim()
        if (!isValidSpotifyUri(trimmed)) {
            return Result.failure(IllegalArgumentException("Invalid Spotify URI."))
        }
        val encodedUri = Uri.encode(trimmed)
        val primary = executeUnit("PUT", "$API_BASE/me/library?uris=$encodedUri", EMPTY_JSON_BODY)
        if (primary.isSuccess) return primary

        val trackId = extractTrackIdFromUri(trimmed)
        if (trackId != null) {
            val fallback = executeUnit(
                method = "PUT",
                url = "$API_BASE/me/tracks?ids=${Uri.encode(trackId)}",
                body = buildJsonObject {
                    put("ids", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(trackId)) })
                }.toString().toRequestBody(jsonMediaType)
            )
            return if (fallback.isSuccess) fallback else primary
        }

        val albumId = extractAlbumIdFromUri(trimmed)
        if (albumId != null) {
            val fallback = executeUnit(
                method = "PUT",
                url = "$API_BASE/me/albums?ids=${Uri.encode(albumId)}",
                body = buildJsonObject {
                    put("ids", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(albumId)) })
                }.toString().toRequestBody(jsonMediaType)
            )
            return if (fallback.isSuccess) fallback else primary
        }

        val artistId = extractArtistIdFromUri(trimmed)
        if (artistId != null) {
            val fallback = executeUnit(
                method = "PUT",
                url = "$API_BASE/me/following?type=artist&ids=${Uri.encode(artistId)}",
                body = buildJsonObject {
                    put("ids", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(artistId)) })
                }.toString().toRequestBody(jsonMediaType)
            )
            return if (fallback.isSuccess) fallback else primary
        }

        return primary
    }

    /**
     * Removes/unlikes/unfollows an item on Spotify using the unified endpoint `DELETE /v1/me/library?uris=...`,
     * with automatic fallbacks to `/v1/me/tracks`, `/v1/me/albums`, and `/v1/me/following?type=artist`.
     */
    suspend fun removeFromLibrary(uri: String): Result<Unit> {
        val trimmed = uri.trim()
        if (!isValidSpotifyUri(trimmed)) {
            return Result.failure(IllegalArgumentException("Invalid Spotify URI."))
        }
        val encodedUri = Uri.encode(trimmed)
        val primary = executeUnit("DELETE", "$API_BASE/me/library?uris=$encodedUri", null)
        if (primary.isSuccess) return primary

        val trackId = extractTrackIdFromUri(trimmed)
        if (trackId != null) {
            val fallback = executeUnit("DELETE", "$API_BASE/me/tracks?ids=${Uri.encode(trackId)}", null)
            return if (fallback.isSuccess) fallback else primary
        }

        val albumId = extractAlbumIdFromUri(trimmed)
        if (albumId != null) {
            val fallback = executeUnit("DELETE", "$API_BASE/me/albums?ids=${Uri.encode(albumId)}", null)
            return if (fallback.isSuccess) fallback else primary
        }

        val artistId = extractArtistIdFromUri(trimmed)
        if (artistId != null) {
            val fallback = executeUnit("DELETE", "$API_BASE/me/following?type=artist&ids=${Uri.encode(artistId)}", null)
            return if (fallback.isSuccess) fallback else primary
        }

        return primary
    }

    suspend fun getAvailableDevices(): Result<List<SpotifyDeviceItem>> {
        return executeJson("GET", "$API_BASE/me/player/devices").map { root ->
            root.jsonObject.arr("devices").mapNotNull { el ->
                val o = el.objOrNull() ?: return@mapNotNull null
                val id = o.str("id")
                if (id.isBlank()) return@mapNotNull null
                SpotifyDeviceItem(
                    id = id,
                    name = o.str("name").ifBlank { "Spotify Device" },
                    type = o.str("type"),
                    isActive = o["is_active"]?.jsonPrimitive?.booleanOrNull ?: false,
                    volumePercent = (o.int("volume_percent", 75)).coerceIn(0, 100)
                )
            }
        }
    }

    suspend fun getPlayerState(): Result<SpotifyPlaybackState?> {
        val rawResult = executeRaw("GET", "$API_BASE/me/player", null)
        return rawResult.map { body ->
            if (body.isBlank()) return@map null
            val obj = json.parseToJsonElement(body).jsonObject
            val itemObj = obj["item"]?.objOrNull()
            val track = itemObj?.toTrackItem()
            val deviceObj = obj["device"]?.objOrNull()
            SpotifyPlaybackState(
                activeDeviceId = deviceObj?.strOrNull("id"),
                activeDeviceName = deviceObj?.strOrNull("name"),
                currentTrackUri = track?.uri,
                currentTrackName = track?.name,
                currentArtistName = track?.artists,
                currentAlbumName = track?.albumName,
                currentAlbumArtUrl = track?.albumArtUrl,
                isPlaying = obj["is_playing"]?.jsonPrimitive?.booleanOrNull ?: false,
                positionMs = obj["progress_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                durationMs = track?.durationMs ?: 0L,
                volumePercent = (deviceObj?.int("volume_percent", 85) ?: 85).coerceIn(0, 100)
            )
        }
    }

    suspend fun play(
        deviceId: String? = null,
        contextUri: String? = null,
        trackUris: List<String>? = null,
        offsetUri: String? = null,
        positionMs: Long? = null
    ): Result<Unit> {
        val safeDeviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "?device_id=${Uri.encode(it)}" }.orEmpty()
        val payload = buildJsonObject {
            if (!contextUri.isNullOrBlank() && isValidSpotifyUri(contextUri)) {
                put("context_uri", contextUri)
                if (!offsetUri.isNullOrBlank() && isValidSpotifyUri(offsetUri)) {
                    put("offset", buildJsonObject { put("uri", offsetUri) })
                }
            } else if (!trackUris.isNullOrEmpty()) {
                val filtered = trackUris.filter { isValidSpotifyUri(it) }
                if (filtered.isNotEmpty()) {
                    put("uris", buildJsonArray { filtered.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                }
            }
            if (positionMs != null && positionMs >= 0L) {
                put("position_ms", positionMs)
            }
        }
        return executeUnit(
            method = "PUT",
            url = "$API_BASE/me/player/play$safeDeviceParam",
            body = payload.toString().toRequestBody(jsonMediaType)
        )
    }

    suspend fun pause(deviceId: String? = null): Result<Unit> {
        val safeDeviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "?device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("PUT", "$API_BASE/me/player/pause$safeDeviceParam", EMPTY_JSON_BODY)
    }

    suspend fun skipNext(deviceId: String? = null): Result<Unit> {
        val safeDeviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "?device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("POST", "$API_BASE/me/player/next$safeDeviceParam", EMPTY_JSON_BODY)
    }

    suspend fun skipPrevious(deviceId: String? = null): Result<Unit> {
        val safeDeviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "?device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("POST", "$API_BASE/me/player/previous$safeDeviceParam", EMPTY_JSON_BODY)
    }

    suspend fun seek(positionMs: Long, deviceId: String? = null): Result<Unit> {
        val clamped = positionMs.coerceAtLeast(0L)
        val deviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "&device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("PUT", "$API_BASE/me/player/seek?position_ms=$clamped$deviceParam", EMPTY_JSON_BODY)
    }

    suspend fun transferPlayback(deviceId: String, play: Boolean = false): Result<Unit> {
        if (deviceId.isBlank()) {
            return Result.failure(IllegalArgumentException("Missing in-app Spotify device ID."))
        }
        val payload = buildJsonObject {
            put("device_ids", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(deviceId)) })
            put("play", play)
        }
        return executeUnit(
            method = "PUT",
            url = "$API_BASE/me/player",
            body = payload.toString().toRequestBody(jsonMediaType)
        )
    }

    suspend fun setShuffle(enabled: Boolean, deviceId: String? = null): Result<Unit> {
        val deviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "&device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("PUT", "$API_BASE/me/player/shuffle?state=$enabled$deviceParam", EMPTY_JSON_BODY)
    }

    suspend fun setRepeatMode(state: String, deviceId: String? = null): Result<Unit> {
        val safeState = when (state.lowercase()) {
            "track", "context", "off" -> state.lowercase()
            else -> "off"
        }
        val deviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "&device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("PUT", "$API_BASE/me/player/repeat?state=$safeState$deviceParam", EMPTY_JSON_BODY)
    }

    suspend fun setVolume(volumePercent: Int, deviceId: String? = null): Result<Unit> {
        val clamped = volumePercent.coerceIn(0, 100)
        val deviceParam = deviceId?.takeIf { it.isNotBlank() }?.let { "&device_id=${Uri.encode(it)}" }.orEmpty()
        return executeUnit("PUT", "$API_BASE/me/player/volume?volume_percent=$clamped$deviceParam", EMPTY_JSON_BODY)
    }

    private suspend fun executeJson(
        method: String,
        url: String,
        body: RequestBody? = null,
        maxRateLimitRetries: Int = MAX_RATE_LIMIT_RETRIES,
        maxRetryWaitSeconds: Long = 15L
    ): Result<JsonElement> {
        return executeRaw(
            method = method,
            url = url,
            body = body,
            maxRateLimitRetries = maxRateLimitRetries,
            maxRetryWaitSeconds = maxRetryWaitSeconds
        ).mapCatching { raw ->
            if (raw.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(raw)
        }
    }

    private suspend fun executeUnit(method: String, url: String, body: RequestBody?): Result<Unit> {
        return executeRaw(method, url, body).map { Unit }
    }

    private suspend fun executeRaw(
        method: String,
        url: String,
        body: RequestBody?,
        allowRetryOn401: Boolean = true,
        rateLimitAttempt: Int = 0,
        maxRateLimitRetries: Int = MAX_RATE_LIMIT_RETRIES,
        maxRetryWaitSeconds: Long = 15L
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!isTrustedSpotifyApiUrl(url)) {
            return@withContext Result.failure(SecurityException("Blocked request to untrusted host."))
        }

        val tokenResult = authManager.getValidAccessToken(forceRefresh = false)
        val token = tokenResult.getOrElse { return@withContext Result.failure(it) }

        try {
            val request = Request.Builder()
                .url(url)
                .method(method, body)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .build()

            var retryAfterSeconds: Long? = null
            var shouldRefreshToken = false
            var finalResult: Result<String>? = null

            httpClient.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                when {
                    response.code == 401 && allowRetryOn401 -> {
                        shouldRefreshToken = true
                    }
                    response.code == 429 && rateLimitAttempt < maxRateLimitRetries -> {
                        val headerVal = response.header("Retry-After")?.trim()?.toLongOrNull()
                        val computedWait = headerVal ?: (2L * (rateLimitAttempt + 1))
                        if (computedWait <= maxRetryWaitSeconds) {
                            retryAfterSeconds = computedWait.coerceAtLeast(1L)
                        } else {
                            finalResult = Result.failure(IllegalStateException(parseSpotifyErrorMessage(responseText, 429)))
                        }
                    }
                    response.isSuccessful -> {
                        finalResult = Result.success(responseText)
                    }
                    else -> {
                        val apiError = parseSpotifyErrorMessage(responseText, response.code)
                        finalResult = Result.failure(IllegalStateException(apiError))
                    }
                }
            }

            if (shouldRefreshToken) {
                val refreshed = authManager.getValidAccessToken(forceRefresh = true)
                if (refreshed.isSuccess) {
                    return@withContext executeRaw(
                        method = method,
                        url = url,
                        body = body,
                        allowRetryOn401 = false,
                        rateLimitAttempt = rateLimitAttempt,
                        maxRateLimitRetries = maxRateLimitRetries,
                        maxRetryWaitSeconds = maxRetryWaitSeconds
                    )
                }
                return@withContext Result.failure(
                    IllegalStateException("Spotify session expired. Please log in again.")
                )
            }

            if (retryAfterSeconds != null) {
                delay(retryAfterSeconds!! * 1_000L)
                return@withContext executeRaw(
                    method = method,
                    url = url,
                    body = body,
                    allowRetryOn401 = allowRetryOn401,
                    rateLimitAttempt = rateLimitAttempt + 1,
                    maxRateLimitRetries = maxRateLimitRetries,
                    maxRetryWaitSeconds = maxRetryWaitSeconds
                )
            }

            finalResult ?: Result.failure(IllegalStateException("Unexpected Spotify API response."))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Network error contacting Spotify Web API.")
            )
        }
    }

    private fun parseSpotifyErrorMessage(raw: String, code: Int): String {
        val parsed = runCatching {
            val errObj = json.parseToJsonElement(raw).jsonObject["error"]?.objOrNull()
            val msg = errObj?.strOrNull("message")
            val reason = errObj?.strOrNull("reason")
            when {
                reason.equals("PREMIUM_REQUIRED", ignoreCase = true) ->
                    "Spotify Premium is required to play Spotify tracks in-app."
                reason.equals("NO_ACTIVE_DEVICE", ignoreCase = true) ->
                    "In-app Spotify player is still connecting. Please try again in a moment."
                !msg.isNullOrBlank() -> msg
                else -> null
            }
        }.getOrNull()

        return parsed ?: when (code) {
            403 -> "Spotify returned 403 Forbidden. Playback requires Premium, and Personal tier apps must allow your account."
            404 -> "Requested Spotify resource or device was not found."
            429 -> "Spotify rate limit reached. Please try again in a few seconds."
            else -> "Spotify request failed (HTTP $code)."
        }
    }

    private fun validatedApiUrlOrDefault(nextUrl: String?, fallback: String): String {
        return if (!nextUrl.isNullOrBlank() && isTrustedSpotifyApiUrl(nextUrl)) nextUrl else fallback
    }

    private fun JsonObject.toTrackItem(
        fallbackAlbumId: String? = null,
        fallbackAlbumName: String? = null,
        fallbackAlbumArtist: String? = null,
        fallbackAlbumArt: String? = null,
        fallbackReleaseYear: Int? = null
    ): SpotifyTrackItem? {
        if (this["is_local"]?.jsonPrimitive?.booleanOrNull == true) return null
        val type = strOrNull("type")
        if (type != null && !type.equals("track", ignoreCase = true)) return null

        val id = str("id")
        val uri = str("uri").ifBlank { if (id.isNotBlank()) "spotify:track:$id" else "" }
        if (uri.isBlank() || uri.startsWith("spotify:local:") || !isValidSpotifyUri(uri)) return null

        val artistObjects = arr("artists").mapNotNull { it.objOrNull() }
        val artistNames = artistObjects.mapNotNull { it.strOrNull("name") }.joinToString(", ")
            .ifBlank { "Unknown Artist" }
        val primaryArtistId = artistObjects.firstOrNull()?.strOrNull("id")
        val albumObj = this["album"]?.objOrNull()
        val albumArtistName = albumObj?.arr("artists")
            ?.firstOrNull()?.objOrNull()?.strOrNull("name")
            ?: fallbackAlbumArtist
        val albumReleaseYear = albumObj?.strOrNull("release_date")
            ?.take(4)
            ?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            ?.toIntOrNull()
            ?: fallbackReleaseYear

        return SpotifyTrackItem(
            id = id.ifBlank { uri.substringAfterLast(':') },
            uri = uri,
            name = str("name").ifBlank { "Unknown Track" },
            artists = artistNames,
            primaryArtistId = primaryArtistId,
            albumId = albumObj?.strOrNull("id") ?: fallbackAlbumId,
            albumName = albumObj?.strOrNull("name") ?: fallbackAlbumName.orEmpty(),
            albumArtist = albumArtistName,
            albumArtUrl = albumObj?.firstImageUrl() ?: fallbackAlbumArt,
            releaseYear = albumReleaseYear,
            durationMs = this["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
            trackNumber = int("track_number", 0),
            discNumber = int("disc_number", 0)
        )
    }

    private fun JsonObject.toAlbumItem(): SpotifyAlbumItem? {
        val id = str("id")
        if (id.isBlank()) return null
        val artists = arr("artists").mapNotNull { it.objOrNull()?.strOrNull("name") }
            .joinToString(", ")
            .ifBlank { "Unknown Artist" }
        val primaryAlbumArtist = artists.substringBefore(",").trim().ifBlank { artists }
        val releaseDate = strOrNull("release_date")
        val releaseYear = releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        val releaseYearInt = releaseYear?.toIntOrNull()
        val imageUrl = firstImageUrl()
        val albumName = str("name").ifBlank { "Unknown Album" }

        // Parse inline tracks bundled inside GET /v1/me/albums so we avoid redundant per-album calls
        val tracksObj = this["tracks"]?.objOrNull() ?: this["items"]?.objOrNull()
        val inlineTracks = tracksObj?.arr("items")?.mapNotNull { el ->
            el.objOrNull()?.toTrackItem(
                fallbackAlbumId = id,
                fallbackAlbumName = albumName,
                fallbackAlbumArtist = primaryAlbumArtist,
                fallbackAlbumArt = imageUrl,
                fallbackReleaseYear = releaseYearInt
            )
        }.orEmpty()
        val inlineNextUrl = tracksObj?.strOrNull("next")?.takeIf { isTrustedSpotifyApiUrl(it) }

        return SpotifyAlbumItem(
            id = id,
            uri = str("uri").ifBlank { "spotify:album:$id" },
            name = albumName,
            artists = artists,
            imageUrl = imageUrl,
            releaseYear = releaseYear,
            totalTracks = int("total_tracks", inlineTracks.size),
            inlineTracks = inlineTracks,
            inlineTracksNextUrl = inlineNextUrl,
            albumType = strOrNull("album_type") ?: strOrNull("album_group"),
            releaseDate = releaseDate
        )
    }

    private fun JsonObject.toArtistItem(): SpotifyArtistItem? {
        val id = str("id")
        if (id.isBlank()) return null
        return SpotifyArtistItem(
            id = id,
            uri = str("uri").ifBlank { "spotify:artist:$id" },
            name = str("name").ifBlank { "Unknown Artist" },
            imageUrl = firstImageUrl(),
            followers = this["followers"]?.objOrNull()?.int("total", 0) ?: 0,
            genres = arr("genres").mapNotNull { runCatching { it.jsonPrimitive.content.takeIf { g -> g.isNotBlank() } }.getOrNull() }
        )
    }

    private fun JsonObject.toPlaylistItem(): SpotifyPlaylistItem? {
        val id = str("id")
        if (id.isBlank()) return null
        val tracksObj = this["tracks"]?.objOrNull() ?: this["items"]?.objOrNull()
        return SpotifyPlaylistItem(
            id = id,
            uri = str("uri").ifBlank { "spotify:playlist:$id" },
            name = str("name").ifBlank { "Untitled Playlist" },
            ownerName = this["owner"]?.objOrNull()?.str("display_name")
                ?.ifBlank { this["owner"]?.objOrNull()?.str("id").orEmpty() }
                .orEmpty(),
            description = str("description"),
            imageUrl = firstImageUrl(),
            totalTracks = tracksObj?.int("total", 0) ?: 0
        )
    }

    internal fun parseSearchResults(query: String, root: JsonObject): SpotifySearchResults {
        val tracks = root["tracks"]?.objOrNull()?.arr("items")
            ?.mapNotNull { it.objOrNull()?.toTrackItem() }
            .orEmpty()
        val artists = root["artists"]?.objOrNull()?.arr("items")
            ?.mapNotNull { it.objOrNull()?.toArtistItem() }
            .orEmpty()
        val albums = root["albums"]?.objOrNull()?.arr("items")
            ?.mapNotNull { it.objOrNull()?.toAlbumItem() }
            .orEmpty()
        val playlists = root["playlists"]?.objOrNull()?.arr("items")
            ?.mapNotNull { it.objOrNull()?.toPlaylistItem() }
            .orEmpty()
        return SpotifySearchResults(
            query = query,
            tracks = tracks,
            artists = artists,
            albums = albums,
            playlists = playlists
        )
    }

    private fun JsonObject.firstImageUrl(): String? {
        return arr("images")
            .mapNotNull { it.objOrNull()?.strOrNull("url") }
            .firstOrNull { it.startsWith("https://") }
    }

    private fun JsonObject.str(key: String): String =
        runCatching { this[key]?.jsonPrimitive?.content.orEmpty() }.getOrDefault("")

    private fun JsonObject.strOrNull(key: String): String? =
        runCatching {
            val p = this[key]?.jsonPrimitive ?: return null
            if (p.isString) p.content.takeIf { it.isNotBlank() } else null
        }.getOrNull()

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        runCatching { this[key]?.jsonPrimitive?.intOrNull ?: default }.getOrDefault(default)

    private fun JsonObject.arr(key: String): JsonArray =
        (this[key] as? JsonArray) ?: JsonArray(emptyList())

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject

    companion object {
        private const val API_BASE = "https://api.spotify.com/v1"
        private const val MAX_RATE_LIMIT_RETRIES = 4
        private const val INTERACTIVE_RATE_LIMIT_RETRIES = 1
        private const val INTERACTIVE_MAX_RETRY_WAIT_SEC = 4L
        private val ALLOWED_INCLUDE_GROUPS = setOf("album", "single", "compilation", "appears_on")
        private val EMPTY_JSON_BODY = ByteArray(0).toRequestBody("application/json".toMediaType())
        private val SPOTIFY_URI_REGEX = Regex("^spotify:(track|album|artist|playlist|episode|show):[A-Za-z0-9]{10,40}$")
        private val SPOTIFY_TRACK_URI_REGEX = Regex("^spotify:track:([A-Za-z0-9]{10,40})$")
        private val SPOTIFY_ALBUM_URI_REGEX = Regex("^spotify:album:([A-Za-z0-9]{10,40})$")
        private val SPOTIFY_ARTIST_URI_REGEX = Regex("^spotify:artist:([A-Za-z0-9]{10,40})$")
        private val SPOTIFY_PLAYLIST_URI_REGEX = Regex("^spotify:playlist:([A-Za-z0-9]{10,40})$")

        fun sanitizeIncludeGroups(raw: String): String {
            val tokens = raw.split(',')
                .map { it.trim().lowercase() }
                .filter { it in ALLOWED_INCLUDE_GROUPS }
                .distinct()
            return if (tokens.isNotEmpty()) tokens.joinToString(",") else "album,single,compilation"
        }

        fun isTrustedSpotifyApiUrl(url: String): Boolean {
            val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
            return parsed.scheme.equals("https", ignoreCase = true) &&
                parsed.host.equals("api.spotify.com", ignoreCase = true)
        }

        fun isValidSpotifyUri(uri: String): Boolean = SPOTIFY_URI_REGEX.matches(uri.trim())

        fun extractTrackIdFromUri(uri: String): String? =
            SPOTIFY_TRACK_URI_REGEX.matchEntire(uri.trim())?.groupValues?.getOrNull(1)

        fun extractAlbumIdFromUri(uri: String): String? =
            SPOTIFY_ALBUM_URI_REGEX.matchEntire(uri.trim())?.groupValues?.getOrNull(1)

        fun extractArtistIdFromUri(uri: String): String? =
            SPOTIFY_ARTIST_URI_REGEX.matchEntire(uri.trim())?.groupValues?.getOrNull(1)

        fun extractPlaylistIdFromUri(uri: String): String? =
            SPOTIFY_PLAYLIST_URI_REGEX.matchEntire(uri.trim())?.groupValues?.getOrNull(1)

        /**
         * Merges paginated artist discography slices, deduplicates identical regional market editions
         * while keeping the richest copy (most tracks / artwork), and sorts Albums first (newest-first),
         * followed by Singles & EPs (newest-first), then Compilations.
         */
        fun mergeAndDeduplicateArtistAlbums(
            existing: List<SpotifyAlbumItem>,
            incoming: List<SpotifyAlbumItem>
        ): List<SpotifyAlbumItem> {
            val byId = LinkedHashMap<String, SpotifyAlbumItem>()
            (existing + incoming).forEach { album ->
                val current = byId[album.id]
                if (current == null || album.totalTracks > current.totalTracks) {
                    byId[album.id] = album
                }
            }
            val byTitleAndType = LinkedHashMap<String, SpotifyAlbumItem>()
            byId.values.forEach { album ->
                val normalizedType = album.albumType.orEmpty().lowercase()
                val dedupKey = "${album.name.trim().lowercase()}::$normalizedType"
                val prev = byTitleAndType[dedupKey]
                if (prev == null ||
                    album.totalTracks > prev.totalTracks ||
                    (prev.imageUrl.isNullOrBlank() && !album.imageUrl.isNullOrBlank())
                ) {
                    byTitleAndType[dedupKey] = album
                }
            }
            return byTitleAndType.values.sortedWith(
                compareBy<SpotifyAlbumItem> {
                    when (it.albumType?.lowercase()) {
                        "album" -> 0
                        "single" -> 1
                        "compilation" -> 2
                        else -> 3
                    }
                }.thenByDescending { it.releaseDate ?: it.releaseYear.orEmpty() }
            )
        }
    }
}
