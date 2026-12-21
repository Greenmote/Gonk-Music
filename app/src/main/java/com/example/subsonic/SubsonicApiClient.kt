package com.example.subsonic

import com.example.lyrics.LrcParser
import com.example.lyrics.LyricLine
import com.example.lyrics.LyricsSource
import com.example.lyrics.TrackLyrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class SubsonicPingResult(
    val serverType: String,
    val serverVersion: String,
    val openSubsonic: Boolean
)

/**
 * Official Subsonic / OpenSubsonic REST API v1.16.1 client.
 * Compatible with Navidrome, Gonic, Airsonic, Subsonic, and LMS.
 */
class SubsonicApiClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun ping(session: SubsonicSession): Result<SubsonicPingResult> = withContext(Dispatchers.IO) {
        runCatching {
            val respObj = executeSubsonicRequest(session, "ping.view")
            SubsonicPingResult(
                serverType = respObj["type"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Subsonic" },
                serverVersion = respObj["serverVersion"]?.jsonPrimitive?.contentOrNull
                    ?: respObj["version"]?.jsonPrimitive?.contentOrNull
                    ?: SubsonicAuthManager.API_VERSION,
                openSubsonic = respObj["openSubsonic"]?.jsonPrimitive?.booleanOrNull ?: false
            )
        }
    }

    suspend fun fetchAllTracks(
        session: SubsonicSession,
        onProgress: (label: String, processed: Int, total: Int) -> Unit
    ): Result<Pair<List<SubsonicTrackMetadata>, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            onProgress("Fetching favourites…", 0, 0)
            val starredIds = runCatching { fetchStarredSongIds(session) }.getOrDefault(emptySet())

            // Paginate all albums via getAlbumList2
            val albumIds = mutableListOf<String>()
            var offset = 0
            val pageSize = 500
            while (offset < 20_000) {
                onProgress("Listing Subsonic albums…", albumIds.size, albumIds.size)
                val obj = executeSubsonicRequest(
                    session = session,
                    endpoint = "getAlbumList2.view",
                    params = mapOf(
                        "type" to "alphabeticalByName",
                        "size" to pageSize.toString(),
                        "offset" to offset.toString()
                    )
                )
                val albumsArr = obj["albumList2"]?.jsonObject?.get("album")?.jsonArray ?: break
                if (albumsArr.isEmpty()) break
                for (el in albumsArr) {
                    val id = el.jsonObject["id"]?.jsonPrimitive?.contentOrNull
                    if (!id.isNullOrBlank()) albumIds.add(id)
                }
                if (albumsArr.size < pageSize) break
                offset += pageSize
            }

            if (albumIds.isEmpty()) {
                return@runCatching emptyList<SubsonicTrackMetadata>() to 0
            }

            val totalAlbums = albumIds.size
            val completed = AtomicInteger(0)
            val semaphore = Semaphore(6)

            val allTracks = coroutineScope {
                albumIds.map { albumId ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            val tracks = runCatching {
                                fetchAlbumTracks(session, albumId, starredIds)
                            }.getOrDefault(emptyList())
                            val done = completed.incrementAndGet()
                            if (done % 5 == 0 || done == totalAlbums) {
                                onProgress("Syncing albums ($done/$totalAlbums)…", done, totalAlbums)
                            }
                            tracks
                        }
                    }
                }.awaitAll().flatten()
            }

            // Deduplicate by songId while preserving order
            val deduped = LinkedHashMap<String, SubsonicTrackMetadata>(allTracks.size)
            for (t in allTracks) {
                deduped[t.songId] = t
            }
            deduped.values.toList() to totalAlbums
        }
    }

    private fun fetchStarredSongIds(session: SubsonicSession): Set<String> {
        val obj = executeSubsonicRequest(session, "getStarred2.view")
        val songs = obj["starred2"]?.jsonObject?.get("song")?.jsonArray ?: return emptySet()
        return songs.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }.toSet()
    }

    private fun fetchAlbumTracks(
        session: SubsonicSession,
        albumId: String,
        starredIds: Set<String>
    ): List<SubsonicTrackMetadata> {
        val obj = executeSubsonicRequest(
            session = session,
            endpoint = "getAlbum.view",
            params = mapOf("id" to albumId)
        )
        val albumObj = obj["album"]?.jsonObject ?: return emptyList()
        val albumTitle = albumObj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Unknown Album" }
        val albumArtist = albumObj["artist"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val albumCoverArt = albumObj["coverArt"]?.jsonPrimitive?.contentOrNull
        val albumYear = albumObj["year"]?.jsonPrimitive?.intOrNull
        val albumGenre = albumObj["genre"]?.jsonPrimitive?.contentOrNull
        val songsArr: JsonArray = albumObj["song"]?.jsonArray ?: return emptyList()

        return songsArr.mapNotNull { el ->
            val song = runCatching { el.jsonObject }.getOrNull() ?: return@mapNotNull null
            val songId = song["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val title = song["title"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "Unknown Track" }
            val artist = song["artist"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { albumArtist.ifBlank { "Unknown Artist" } }
            val resolvedAlbumArtist = song["albumArtist"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?: albumArtist.ifBlank { artist }
            val genre = song["genre"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: albumGenre?.takeIf { it.isNotBlank() }
                ?: "Unknown Genre"
            val durationSec = song["duration"]?.jsonPrimitive?.longOrNull ?: 0L
            val isStarred = starredIds.contains(songId) ||
                !song["starred"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()

            SubsonicTrackMetadata(
                songId = songId,
                albumId = albumId,
                title = title,
                artist = artist,
                albumArtist = resolvedAlbumArtist,
                album = song["album"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: albumTitle,
                genre = genre,
                year = song["year"]?.jsonPrimitive?.intOrNull ?: albumYear,
                trackNumber = song["track"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                discNumber = song["discNumber"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                durationMs = durationSec * 1000L,
                sizeBytes = song["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                suffix = song["suffix"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "mp3" },
                contentType = song["contentType"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "audio/mpeg" },
                bitRateKbps = song["bitRate"]?.jsonPrimitive?.intOrNull,
                bitDepth = song["bitDepth"]?.jsonPrimitive?.intOrNull,
                samplingRateHz = song["samplingRate"]?.jsonPrimitive?.intOrNull,
                coverArtId = song["coverArt"]?.jsonPrimitive?.contentOrNull ?: albumCoverArt,
                isStarred = isStarred
            )
        }
    }

    suspend fun setStarred(session: SubsonicSession, songId: String, starred: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                executeSubsonicRequest(
                    session = session,
                    endpoint = if (starred) "star.view" else "unstar.view",
                    params = mapOf("id" to songId)
                )
                Unit
            }
        }

    /**
     * Fetches OpenSubsonic structured synced/unsynced lyrics (`getLyricsBySongId.view`) with
     * automatic fallback to classic Subsonic `getLyrics.view`.
     */
    suspend fun fetchLyrics(
        session: SubsonicSession,
        songId: String,
        artist: String,
        title: String
    ): TrackLyrics? = withContext(Dispatchers.IO) {
        if (!session.isConnected) return@withContext null
        val fileId = "subsonic:song:$songId"

        // 1. OpenSubsonic structured lyrics (Navidrome / Gonic / modern servers)
        runCatching {
            val obj = executeSubsonicRequest(
                session = session,
                endpoint = "getLyricsBySongId.view",
                params = mapOf("id" to songId)
            )
            val structuredList = obj["lyricsList"]?.jsonObject?.get("structuredLyrics")?.jsonArray
            if (structuredList != null && structuredList.isNotEmpty()) {
                // Prefer synced lyrics if multiple exist
                val best = structuredList
                    .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .sortedByDescending { it["synced"]?.jsonPrimitive?.booleanOrNull == true }
                    .firstOrNull()
                if (best != null) {
                    val synced = best["synced"]?.jsonPrimitive?.booleanOrNull == true
                    val lineArr = best["line"]?.jsonArray
                    if (lineArr != null && lineArr.isNotEmpty()) {
                        val lines = lineArr.mapNotNull { lineEl ->
                            val lo = runCatching { lineEl.jsonObject }.getOrNull() ?: return@mapNotNull null
                            val text = LrcParser.sanitizeLyricLineText(
                                lo["value"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            )
                            val start = lo["start"]?.jsonPrimitive?.longOrNull
                            if (synced) {
                                LyricLine(timestampMs = start ?: 0L, text = text.ifBlank { "♪" })
                            } else {
                                LyricLine(timestampMs = null, text = text)
                            }
                        }
                        if (lines.any { it.text.isNotBlank() && it.text != "♪" }) {
                            return@withContext TrackLyrics(
                                trackFileId = fileId,
                                lines = if (synced) lines.sortedBy { it.timestampMs ?: 0L } else lines,
                                isSynced = synced,
                                source = LyricsSource.SUBSONIC,
                                plainText = lines.joinToString("\n") { it.text }
                            )
                        }
                    }
                }
            }
        }

        // 2. Classic Subsonic getLyrics.view fallback
        runCatching {
            val obj = executeSubsonicRequest(
                session = session,
                endpoint = "getLyrics.view",
                params = mapOf("artist" to artist, "title" to title)
            )
            val text = obj["lyrics"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
            if (!text.isNullOrBlank()) {
                return@withContext LrcParser.parse(fileId, text, LyricsSource.SUBSONIC)
            }
        }

        null
    }

    private fun executeSubsonicRequest(
        session: SubsonicSession,
        endpoint: String,
        params: Map<String, String> = emptyMap()
    ): JsonObject {
        val url = buildApiUrl(session, endpoint, params)
            ?: throw IllegalArgumentException("Invalid Subsonic server URL.")
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Server returned HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) throw IllegalStateException("Empty response from server")
            val root = json.parseToJsonElement(body).jsonObject
            val subsonicResp = root["subsonic-response"]?.jsonObject
                ?: throw IllegalStateException("Unexpected server response (not a Subsonic API server)")
            val status = subsonicResp["status"]?.jsonPrimitive?.contentOrNull
            if (!status.equals("ok", ignoreCase = true)) {
                val errMsg = subsonicResp["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: "Subsonic authentication or request failed."
                throw IllegalStateException(errMsg)
            }
            return subsonicResp
        }
    }

    private fun buildApiUrl(
        session: SubsonicSession,
        endpoint: String,
        params: Map<String, String>
    ): HttpUrl? {
        val base = "${session.serverUrl.trimEnd('/')}/rest/$endpoint".toHttpUrlOrNull() ?: return null
        val (salt, token) = SubsonicAuthManager.generateAuthToken(session.password)
        return base.newBuilder()
            .addQueryParameter("u", session.username)
            .addQueryParameter("t", token)
            .addQueryParameter("s", salt)
            .addQueryParameter("v", SubsonicAuthManager.API_VERSION)
            .addQueryParameter("c", SubsonicAuthManager.CLIENT_NAME)
            .addQueryParameter("f", "json")
            .apply {
                params.forEach { (k, v) -> addQueryParameter(k, v) }
            }
            .build()
    }

    companion object {
        fun buildStreamUrl(
            songId: String,
            quality: SubsonicAudioQuality,
            session: SubsonicSession
        ): String {
            if (!session.isConnected) return ""
            val base = "${session.serverUrl.trimEnd('/')}/rest/stream.view".toHttpUrlOrNull() ?: return ""
            val (salt, token) = SubsonicAuthManager.generateStableAuthToken(session.password, "stream:$songId")
            return base.newBuilder()
                .addQueryParameter("id", songId)
                .apply {
                    val kbps = quality.bitrateKbps
                    if (kbps != null) {
                        addQueryParameter("maxBitRate", kbps.toString())
                        addQueryParameter("format", "mp3")
                    }
                }
                .addQueryParameter("u", session.username)
                .addQueryParameter("t", token)
                .addQueryParameter("s", salt)
                .addQueryParameter("v", SubsonicAuthManager.API_VERSION)
                .addQueryParameter("c", SubsonicAuthManager.CLIENT_NAME)
                .build()
                .toString()
        }

        fun buildCoverArtUrl(
            coverArtId: String?,
            session: SubsonicSession,
            sizePx: Int = 600
        ): String? {
            if (coverArtId.isNullOrBlank() || !session.isConnected) return null
            val base = "${session.serverUrl.trimEnd('/')}/rest/getCoverArt.view".toHttpUrlOrNull() ?: return null
            val (salt, token) = SubsonicAuthManager.generateStableAuthToken(session.password, "art:$coverArtId")
            return base.newBuilder()
                .addQueryParameter("id", coverArtId)
                .addQueryParameter("size", sizePx.toString())
                .addQueryParameter("u", session.username)
                .addQueryParameter("t", token)
                .addQueryParameter("s", salt)
                .addQueryParameter("v", SubsonicAuthManager.API_VERSION)
                .addQueryParameter("c", SubsonicAuthManager.CLIENT_NAME)
                .build()
                .toString()
        }

        fun isTranscodedStreamUrl(url: String): Boolean =
            url.contains("/rest/stream.view", ignoreCase = true) &&
                url.contains("format=mp3", ignoreCase = true)
    }
}
