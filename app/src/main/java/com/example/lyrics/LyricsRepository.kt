package com.example.lyrics

import android.content.Context
import com.example.data.local.AudioHeaderTagParser
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Resolves synced and unsynced lyrics for any track source:
 * 1. Embedded tags inside local audio files (ID3v2 USLT/SYLT, FLAC/OGG Vorbis LYRICS, MP4 ©lyr)
 * 2. OpenSubsonic / Subsonic server lyrics (getLyricsBySongId / getLyrics) for Subsonic tracks
 * 3. LRCLIB open lyrics lookup (https://lrclib.net) for Spotify, Plex, and local/server tracks
 *    without embedded lyrics.
 */
class LyricsRepository(
    context: Context,
    private val subsonicLyricsFetcher: (suspend (songId: String, artist: String, title: String) -> TrackLyrics?)? = null
) {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, CachedResult>(80, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResult>?): Boolean =
            size > 80
    }

    private data class CachedResult(val lyrics: TrackLyrics?)

    suspend fun getLyrics(track: TrackEntity, forceRefresh: Boolean = false): TrackLyrics? {
        if (!forceRefresh) {
            synchronized(cacheLock) {
                cache[track.fileId]?.let { return it.lyrics }
            }
        }

        val resolved = withContext(Dispatchers.IO) {
            // 1. Embedded lyrics for local files and offline downloaded Plex files
            if ((track.sourceType == TrackEntity.SOURCE_LOCAL || track.isDownloadedPlexTrack) &&
                track.mediaUri.isNotBlank()
            ) {
                val embedded = runCatching {
                    AudioHeaderTagParser.extractEmbeddedLyrics(
                        context = appContext,
                        mediaUri = track.mediaUri,
                        formatLabel = track.formatLabel
                    )
                }.getOrNull()
                if (!embedded.isNullOrBlank()) {
                    LrcParser.parse(track.fileId, embedded, LyricsSource.EMBEDDED)?.let {
                        return@withContext it
                    }
                }
            }

            // 2. Subsonic / Navidrome server lyrics (OpenSubsonic synced or classic unsynced)
            val subsonicSongId = track.subsonicSongId
            if (subsonicSongId != null && subsonicLyricsFetcher != null) {
                val serverLyrics = runCatching {
                    subsonicLyricsFetcher.invoke(subsonicSongId, track.artist, track.title)
                }.getOrNull()
                if (serverLyrics != null) {
                    return@withContext serverLyrics
                }
            }

            // 3. LRCLIB synced/plain lyrics lookup (works for Spotify, Plex, and fallback)
            fetchFromLrclib(track)
        }

        synchronized(cacheLock) {
            cache[track.fileId] = CachedResult(resolved)
        }
        return resolved
    }

    private fun fetchFromLrclib(track: TrackEntity): TrackLyrics? {
        val cleanTitle = cleanTrackTitle(track.title)
        val cleanArtist = cleanArtistName(track.artist)
        if (cleanTitle.isBlank() || cleanArtist.isBlank() || cleanArtist.equals("Unknown Artist", ignoreCase = true)) {
            return null
        }

        val durationSec = (track.durationMs / 1000L).takeIf { it in 10L..3600L }
        val cleanAlbum = track.album.takeUnless {
            it.isBlank() || it.equals("Unknown Album", ignoreCase = true)
        }

        // Exact metadata lookup first
        val exactUrl = HttpUrl.Builder()
            .scheme("https")
            .host("lrclib.net")
            .addPathSegments("api/get")
            .addQueryParameter("track_name", cleanTitle)
            .addQueryParameter("artist_name", cleanArtist)
            .apply {
                if (!cleanAlbum.isNullOrBlank()) addQueryParameter("album_name", cleanAlbum)
                if (durationSec != null) addQueryParameter("duration", durationSec.toString())
            }
            .build()

        executeLrclibGet(exactUrl, track.fileId)?.let { return it }

        // Fallback search query (handles remasters, featuring artists, soundtrack titles, and streaming suffixes)
        val searchUrl = HttpUrl.Builder()
            .scheme("https")
            .host("lrclib.net")
            .addPathSegments("api/search")
            .addQueryParameter("track_name", cleanTitle)
            .addQueryParameter("artist_name", cleanArtist)
            .build()

        executeLrclibSearch(searchUrl, track.fileId, cleanTitle, cleanArtist, durationSec)?.let { return it }

        // Broader keyword search if artist+track params returned nothing
        val broadUrl = HttpUrl.Builder()
            .scheme("https")
            .host("lrclib.net")
            .addPathSegments("api/search")
            .addQueryParameter("q", "$cleanArtist $cleanTitle")
            .build()

        return executeLrclibSearch(broadUrl, track.fileId, cleanTitle, cleanArtist, durationSec)
    }

    private fun executeLrclibGet(url: HttpUrl, fileId: String): TrackLyrics? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val obj = json.parseToJsonElement(body).jsonObject
                parseLrclibObject(fileId, obj)
            }
        }.getOrNull()
    }

    private fun executeLrclibSearch(
        url: HttpUrl,
        fileId: String,
        targetTitle: String,
        targetArtist: String,
        durationSec: Long?
    ): TrackLyrics? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val arr: JsonArray = json.parseToJsonElement(body).jsonArray
                if (arr.isEmpty()) return@use null

                val bestObj = arr
                    .mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    .filter { obj ->
                        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
                        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull
                        !synced.isNullOrBlank() || !plain.isNullOrBlank()
                    }
                    .maxByOrNull { obj ->
                        scoreCandidate(obj, targetTitle, targetArtist, durationSec)
                    }
                    ?: return@use null

                if (scoreCandidate(bestObj, targetTitle, targetArtist, durationSec) < 10) {
                    return@use null
                }
                parseLrclibObject(fileId, bestObj)
            }
        }.getOrNull()
    }

    private fun scoreCandidate(
        obj: JsonObject,
        targetTitle: String,
        targetArtist: String,
        durationSec: Long?
    ): Int {
        var score = 0
        val title = obj["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val artist = obj["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
        val normTargetTitle = targetTitle.lowercase()
        val normTargetArtist = targetArtist.lowercase()

        when {
            title == normTargetTitle -> score += 40
            title.contains(normTargetTitle) || normTargetTitle.contains(title) -> score += 22
        }
        when {
            artist == normTargetArtist -> score += 35
            artist.contains(normTargetArtist) || normTargetArtist.contains(artist) -> score += 18
        }

        val candidateDur = obj["duration"]?.jsonPrimitive?.doubleOrNull?.toLong()
        if (durationSec != null && candidateDur != null && candidateDur > 0L) {
            val diff = abs(candidateDur - durationSec)
            score += when {
                diff <= 3L -> 25
                diff <= 8L -> 15
                diff <= 16L -> 5
                else -> -20
            }
        }

        if (!obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) {
            score += 12
        }
        return score
    }

    private fun parseLrclibObject(fileId: String, obj: JsonObject): TrackLyrics? {
        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (synced != null) {
            LrcParser.parse(fileId, synced, LyricsSource.LRCLIB)?.let { return it }
        }
        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (plain != null) {
            LrcParser.parse(fileId, plain, LyricsSource.LRCLIB)?.let { return it }
        }
        return null
    }

    private fun cleanTrackTitle(raw: String): String {
        return raw
            .replace(Regex("""\s*[\[(](?:feat\.?|ft\.?|remaster(?:ed)?|deluxe|official\s+(?:music\s+)?video|official\s+audio|lyrics?|audio|hd|4k|explicit|clean|radio\s+edit|album\s+version|\d{4}\s+remaster)[^)\]]*[\])]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+-\s+(?:\d{4}\s+)?(?:remaster(?:ed)?|single\s+version|radio\s+edit|mono|stereo).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { raw.trim() }
    }

    private fun cleanArtistName(raw: String): String {
        return raw
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .split(",", "&", " feat.", " ft.", " featuring ", " x ", " X ", ";")
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { raw.trim() }
    }

    companion object {
        private const val USER_AGENT = "GonkMusic/1.0 (https://gonkmusic.app)"
    }
}
