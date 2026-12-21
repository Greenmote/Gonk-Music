package com.example.plex

import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.plex.PlexAuthManager.Companion.applyPlexHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Plex Media Server API client for enumerating music library sections, paginating every track,
 * generating Direct Play / Universal Audio Transcoder stream URLs, and syncing ratings.
 * Never logs auth tokens or signed media URLs.
 */
class PlexApiClient(
    private val httpClient: OkHttpClient = PlexAuthManager.defaultHttpClient()
) {
    private val pingHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(2, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(2500, java.util.concurrent.TimeUnit.MILLISECONDS)
            .callTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    fun evictConnections() {
        runCatching { pingHttpClient.connectionPool.evictAll() }
        runCatching { httpClient.connectionPool.evictAll() }
    }

    /**
     * Performs a fast, lightweight authenticated reachability check against the configured Plex
     * Media Server. Returns `true` only when the server responds successfully within 3 seconds.
     */
    suspend fun pingServer(session: PlexSession): Boolean = withContext(Dispatchers.IO) {
        if (!session.isConnected) return@withContext false
        val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl) ?: return@withContext false
        val token = session.effectiveServerToken
        if (token.isBlank()) return@withContext false

        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/identity")
                .get()
                .header("Connection", "close")
                .applyPlexHeaders(session.clientId, token)
                .build()
            pingHttpClient.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        }.getOrDefault(false)
    }

    suspend fun fetchMusicSections(session: PlexSession): Result<List<PlexMusicSection>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl)
                    ?: throw IllegalStateException("Invalid Plex server URL.")
                val token = session.effectiveServerToken
                if (token.isBlank()) throw IllegalStateException("Missing Plex authentication token.")

                val req = Request.Builder()
                    .url("$baseUrl/library/sections")
                    .get()
                    .applyPlexHeaders(session.clientId, token)
                    .build()

                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (resp.code == 401 || resp.code == 403) {
                        throw IllegalStateException("Plex authentication expired. Please log in again.")
                    }
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Could not load Plex libraries (HTTP ${resp.code}).")
                    }
                    parseMusicSectionsJson(body)
                }
            }
        }

    suspend fun fetchSectionTracksPage(
        session: PlexSession,
        section: PlexMusicSection,
        start: Int,
        pageSize: Int = DEFAULT_PAGE_SIZE
    ): Result<PlexTracksPage> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl)
                ?: throw IllegalStateException("Invalid Plex server URL.")
            val token = session.effectiveServerToken
            if (token.isBlank()) throw IllegalStateException("Missing Plex authentication token.")

            val url = "$baseUrl/library/sections/${section.key}/all".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("type", "10") // 10 = Plex Track
                ?.addQueryParameter("X-Plex-Container-Start", start.coerceAtLeast(0).toString())
                ?.addQueryParameter("X-Plex-Container-Size", pageSize.coerceIn(1, 500).toString())
                ?.build()
                ?: throw IllegalStateException("Could not build Plex tracks request URL.")

            val req = Request.Builder()
                .url(url)
                .get()
                .applyPlexHeaders(session.clientId, token)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401 || resp.code == 403) {
                    throw IllegalStateException("Plex session expired. Please reconnect in Settings.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Could not fetch tracks from ${section.title} (HTTP ${resp.code}).")
                }
                parseTracksPageJson(body, section.title)
            }
        }
    }

    suspend fun rateTrack(
        session: PlexSession,
        ratingKey: String,
        isFavorite: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl) ?: return@runCatching
            val token = session.effectiveServerToken
            if (token.isBlank() || ratingKey.isBlank()) return@runCatching

            val ratingValue = if (isFavorite) "10" else "-1"
            val url = "$baseUrl/:/rate".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("key", ratingKey)
                ?.addQueryParameter("identifier", "com.plexapp.plugins.library")
                ?.addQueryParameter("rating", ratingValue)
                ?.build()
                ?: return@runCatching

            val req = Request.Builder()
                .url(url)
                .put("".toRequestBody(null))
                .applyPlexHeaders(session.clientId, token)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Plex rating update failed (HTTP ${resp.code}).")
                }
            }
        }
    }

    data class PlexTracksPage(
        val tracks: List<PlexTrackMetadata>,
        val totalSize: Int,
        val size: Int
    )

    companion object {
        const val DEFAULT_PAGE_SIZE = 250

        fun parseMusicSectionsJson(body: String): List<PlexMusicSection> {
            val root = JSONObject(body)
            val container = root.optJSONObject("MediaContainer") ?: return emptyList()
            val directories = container.optJSONArray("Directory") ?: return emptyList()
            return buildList {
                for (i in 0 until directories.length()) {
                    val dir = directories.optJSONObject(i) ?: continue
                    val type = dir.optString("type", "")
                    if (!type.equals("artist", ignoreCase = true)) continue
                    val key = dir.optString("key", "").trim()
                    val title = dir.optString("title", "Music").trim().ifBlank { "Music" }
                    if (key.isNotBlank()) {
                        add(PlexMusicSection(key = key, title = title))
                    }
                }
            }
        }

        fun parseTracksPageJson(body: String, sectionTitle: String): PlexTracksPage {
            val root = JSONObject(body)
            val container = root.optJSONObject("MediaContainer")
                ?: return PlexTracksPage(emptyList(), 0, 0)
            val totalSize = container.optInt("totalSize", container.optInt("size", 0))
            val size = container.optInt("size", 0)
            val items = container.optJSONArray("Metadata") ?: JSONArray()

            val tracks = buildList {
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val ratingKey = item.optString("ratingKey", "").trim()
                    if (ratingKey.isBlank()) continue
                    val metadataKey = item.optString("key", "/library/metadata/$ratingKey").trim()
                    val title = item.optString("title", "Unknown Track").trim().ifBlank { "Unknown Track" }
                    val albumArtist = item.optString("grandparentTitle", "").trim()
                    val trackArtist = item.optString("originalTitle", "").trim().ifBlank { albumArtist }
                        .ifBlank { "Unknown Artist" }
                    val resolvedAlbumArtist = albumArtist.ifBlank { trackArtist }
                    val album = item.optString("parentTitle", "").trim().ifBlank { "Single" }

                    val genre = extractFirstTag(item.optJSONArray("Genre"))
                        .ifBlank { "Plex Music" }
                    val year = item.optInt("parentYear", item.optInt("year", 0)).takeIf { it > 0 }
                    val trackNumber = item.optInt("index", 0).takeIf { it > 0 }
                    val discNumber = item.optInt("parentIndex", 0).takeIf { it > 0 }
                    val durationMs = item.optLong("duration", 0L).coerceAtLeast(0L)
                    val thumbPath = item.optString("thumb", "").trim().takeIf { it.isNotBlank() }
                    val albumThumbPath = item.optString("parentThumb", "").trim().takeIf { it.isNotBlank() }
                        ?: item.optString("grandparentThumb", "").trim().takeIf { it.isNotBlank() }
                    val userRating = if (item.has("userRating") && !item.isNull("userRating")) {
                        item.optDouble("userRating", Double.NaN).takeIf { !it.isNaN() }
                    } else null
                    val updatedAtSec = item.optLong("updatedAt", 0L)

                    val mediaObj = item.optJSONArray("Media")?.optJSONObject(0)
                    val partObj = mediaObj?.optJSONArray("Part")?.optJSONObject(0)
                    val partKey = partObj?.optString("key", "")?.trim().orEmpty()
                    val sizeBytes = partObj?.optLong("size", 0L)?.coerceAtLeast(0L) ?: 0L
                    val containerFmt = mediaObj?.optString("container", "")?.trim()
                        ?.ifBlank { partObj?.optString("container", "")?.trim().orEmpty() }
                        .orEmpty()
                    val audioCodec = mediaObj?.optString("audioCodec", "")?.trim().orEmpty()
                    val bitrateKbps = mediaObj?.optInt("bitrate", 0)?.takeIf { it > 0 }

                    var sampleRateHz: Int? = null
                    val streams = partObj?.optJSONArray("Stream")
                    if (streams != null) {
                        for (s in 0 until streams.length()) {
                            val stream = streams.optJSONObject(s) ?: continue
                            if (stream.optInt("streamType", 0) == 2) { // 2 = audio
                                sampleRateHz = stream.optInt("samplingRate", 0).takeIf { it > 0 }
                                break
                            }
                        }
                    }

                    add(
                        PlexTrackMetadata(
                            ratingKey = ratingKey,
                            metadataKey = metadataKey,
                            partKey = partKey,
                            title = title,
                            artist = trackArtist,
                            albumArtist = resolvedAlbumArtist,
                            album = album,
                            genre = genre,
                            year = year,
                            trackNumber = trackNumber,
                            discNumber = discNumber,
                            durationMs = durationMs,
                            sizeBytes = sizeBytes,
                            container = containerFmt,
                            audioCodec = audioCodec,
                            bitrateKbps = bitrateKbps,
                            sampleRateHz = sampleRateHz,
                            thumbPath = thumbPath,
                            albumThumbPath = albumThumbPath,
                            userRating = userRating,
                            updatedAtSec = updatedAtSec,
                            sectionTitle = sectionTitle
                        )
                    )
                }
            }
            return PlexTracksPage(tracks = tracks, totalSize = totalSize, size = size)
        }

        private fun extractFirstTag(array: JSONArray?): String {
            if (array == null || array.length() == 0) return ""
            return array.optJSONObject(0)?.optString("tag", "")?.trim().orEmpty()
        }

        /**
         * Builds the streaming or transcoded download URL for a Plex track according to the
         * selected [quality] and [format].
         * - ORIGINAL: Direct Play untouched file via Part key.
         * - Bitrate presets: Plex Universal Audio Transcoder (MP3, AAC, Opus, or OGG Vorbis)
         *   with complete Generic client profile headers and unique session identifier.
         */
        fun buildStreamUrl(
            track: PlexTrackMetadata,
            quality: PlexAudioQuality,
            session: PlexSession,
            sessionIdOverride: String? = null,
            format: PlexDownloadFormat = PlexDownloadFormat.MP3
        ): String {
            val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl) ?: return ""
            val token = session.effectiveServerToken
            if (token.isBlank()) return ""

            val bitrate = quality.bitrateKbps
            if (bitrate == null && track.partKey.isNotBlank()) {
                return buildDirectPartUrl(baseUrl, track.partKey, token)
            }

            val targetBitrate = bitrate ?: 320
            val clientId = session.clientId.ifBlank { "kern-music-android" }
            val transcodeSessionId = sessionIdOverride?.takeIf { it.isNotBlank() }
                ?: "kern-${track.ratingKey}-${format.plexAudioCodec}-${targetBitrate}"

            val transcodeUrl = "$baseUrl${format.plexStartPath}".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("hasMDE", "1")
                ?.addQueryParameter("path", track.metadataKey.ifBlank { "/library/metadata/${track.ratingKey}" })
                ?.addQueryParameter("mediaIndex", "0")
                ?.addQueryParameter("partIndex", "0")
                ?.addQueryParameter("protocol", "http")
                ?.addQueryParameter("fastSeek", "1")
                ?.addQueryParameter("directPlay", "0")
                ?.addQueryParameter("directStream", "0")
                ?.addQueryParameter("musicBitrate", targetBitrate.toString())
                ?.addQueryParameter("maxAudioBitrate", targetBitrate.toString())
                ?.addQueryParameter("audioBitrate", targetBitrate.toString())
                ?.addQueryParameter("audioCodec", format.plexAudioCodec)
                ?.addQueryParameter("copyts", "1")
                ?.addQueryParameter("autoAdjustQuality", "0")
                ?.addQueryParameter("location", "lan")
                ?.addQueryParameter("session", transcodeSessionId)
                ?.addQueryParameter("X-Plex-Session-Identifier", transcodeSessionId)
                ?.addQueryParameter("X-Plex-Client-Identifier", clientId)
                ?.addQueryParameter("X-Plex-Product", PlexAuthManager.PLEX_PRODUCT_NAME)
                ?.addQueryParameter("X-Plex-Version", PlexAuthManager.PLEX_VERSION)
                ?.addQueryParameter("X-Plex-Platform", "Generic")
                ?.addQueryParameter("X-Plex-Client-Profile-Name", "Generic")
                ?.addQueryParameter("X-Plex-Client-Profile-Extra", format.plexProfileExtra())
                ?.addQueryParameter("X-Plex-Device", "Android")
                ?.addQueryParameter("X-Plex-Token", token)
                ?.build()
            return transcodeUrl?.toString().orEmpty()
        }

        /**
         * Returns true if the URL targets any Plex Universal Audio Transcoder start endpoint
         * (`.mp3`, `.aac`, `.ogg`, etc.).
         */
        fun isPlexUniversalTranscodeUrl(url: String): Boolean {
            return url.contains(PLEX_TRANSCODE_START_PREFIX)
        }

        /**
         * Replaces the Plex transcode `session` query parameters with [freshSessionId] and returns
         * a pair of `(decisionUrl, startUrl)` sharing that exact session ID so Plex's Media
         * Decision Engine initializes cleanly before streaming or downloading starts.
         */
        fun buildTranscodeSessionUrls(
            startUrl: String,
            freshSessionId: String
        ): Pair<String, String>? {
            val parsed = startUrl.toHttpUrlOrNull() ?: return null
            val refreshedStart = parsed.newBuilder()
                .setQueryParameter("session", freshSessionId)
                .setQueryParameter("X-Plex-Session-Identifier", freshSessionId)
                .build()
                .toString()
            val decisionUrl = refreshedStart.replace(
                PLEX_TRANSCODE_START_REGEX,
                PLEX_TRANSCODE_DECISION_PATH
            )
            return decisionUrl to refreshedStart
        }

        /**
         * Builds the download URL for saving a Plex track offline at the selected [quality] and [format].
         * - ORIGINAL: untouched source file via Part key.
         * - Bitrate cap: transcoded MP3, AAC, Opus, or OGG Vorbis via Plex Universal Audio Transcoder.
         */
        fun buildDownloadUrl(
            track: PlexTrackMetadata,
            session: PlexSession,
            quality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
            format: PlexDownloadFormat = PlexDownloadFormat.MP3,
            sessionIdOverride: String? = null
        ): String {
            val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl) ?: return ""
            val token = session.effectiveServerToken
            if (token.isBlank()) return ""
            if (quality == PlexAudioQuality.ORIGINAL && track.partKey.isNotBlank()) {
                return buildDirectPartUrl(baseUrl, track.partKey, token)
            }
            return buildStreamUrl(
                track = track,
                quality = if (quality == PlexAudioQuality.ORIGINAL) PlexAudioQuality.HIGH_320 else quality,
                session = session,
                sessionIdOverride = sessionIdOverride,
                format = format
            )
        }

        fun buildArtworkUrl(thumbPath: String?, session: PlexSession): String? {
            if (thumbPath.isNullOrBlank()) return null
            val baseUrl = PlexAuthManager.validateServerUrl(session.serverBaseUrl) ?: return null
            val token = session.effectiveServerToken
            if (token.isBlank()) return null
            val normalizedPath = if (thumbPath.startsWith("/")) thumbPath else "/$thumbPath"
            return "$baseUrl/photo/:/transcode".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("width", "600")
                ?.addQueryParameter("height", "600")
                ?.addQueryParameter("minSize", "1")
                ?.addQueryParameter("upscale", "1")
                ?.addQueryParameter("url", normalizedPath)
                ?.addQueryParameter("X-Plex-Token", token)
                ?.build()
                ?.toString()
        }

        private fun buildDirectPartUrl(baseUrl: String, partKey: String, token: String): String {
            val normalizedPart = if (partKey.startsWith("/")) partKey else "/$partKey"
            val combined = "$baseUrl$normalizedPart"
            return combined.toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("X-Plex-Token", token)
                ?.build()
                ?.toString()
                .orEmpty()
        }

        const val PLEX_TRANSCODE_START_PREFIX = "/music/:/transcode/universal/start."
        const val PLEX_TRANSCODE_START_PATH = "/music/:/transcode/universal/start.mp3"
        const val PLEX_TRANSCODE_DECISION_PATH = "/music/:/transcode/universal/decision"
        private val PLEX_TRANSCODE_START_REGEX = Regex("/music/:/transcode/universal/start\\.[a-z0-9]+")
        const val PLEX_MP3_TRANSCODE_PROFILE_EXTRA =
            "add-transcode-target(type=musicProfile&context=streaming&protocol=http&container=mp3&audioCodec=mp3)"
    }
}
