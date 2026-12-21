package com.example.plex

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON cache for the synced Plex music library and user favorite track IDs so Plex music
 * loads immediately on app relaunch without re-fetching every track from the Plex server.
 */
class PlexLibraryCache(context: Context) {

    data class CachedPlexLibrary(
        val tracks: List<PlexTrackMetadata>,
        val serverBaseUrl: String?,
        val syncedAtMs: Long
    )

    private val libraryFile = File(context.filesDir, LIBRARY_CACHE_FILE)
    private val favoritesFile = File(context.filesDir, FAVORITES_CACHE_FILE)

    fun lastLibrarySyncMs(): Long = if (libraryFile.exists()) libraryFile.lastModified() else 0L

    suspend fun loadLibrarySnapshot(): CachedPlexLibrary = withContext(Dispatchers.IO) {
        if (!libraryFile.exists()) {
            return@withContext CachedPlexLibrary(emptyList(), null, 0L)
        }
        runCatching {
            val raw = libraryFile.readText().trim()
            if (raw.isEmpty()) {
                return@withContext CachedPlexLibrary(emptyList(), null, 0L)
            }
            val arr: JSONArray
            val serverUrl: String?
            val syncedAtMs: Long
            if (raw.startsWith("{")) {
                val root = JSONObject(raw)
                arr = root.optJSONArray("tracks") ?: JSONArray()
                serverUrl = root.optString("serverBaseUrl", "").trim().takeIf { it.isNotBlank() }
                syncedAtMs = root.optLong("syncedAtMs", libraryFile.lastModified())
            } else {
                arr = JSONArray(raw)
                serverUrl = null
                syncedAtMs = libraryFile.lastModified()
            }
            val tracks = buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ratingKey = o.optString("ratingKey", "").trim()
                    if (ratingKey.isBlank()) continue
                    add(
                        PlexTrackMetadata(
                            ratingKey = ratingKey,
                            metadataKey = o.optString("metadataKey", "/library/metadata/$ratingKey"),
                            partKey = o.optString("partKey", ""),
                            title = o.optString("title", "Unknown Track"),
                            artist = o.optString("artist", "Unknown Artist"),
                            albumArtist = o.optString("albumArtist", "Unknown Artist"),
                            album = o.optString("album", "Single"),
                            genre = o.optString("genre", "Plex Music"),
                            year = o.optInt("year", 0).takeIf { it > 0 },
                            trackNumber = o.optInt("trackNumber", 0).takeIf { it > 0 },
                            discNumber = o.optInt("discNumber", 0).takeIf { it > 0 },
                            durationMs = o.optLong("durationMs", 0L),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            container = o.optString("container", ""),
                            audioCodec = o.optString("audioCodec", ""),
                            bitrateKbps = o.optInt("bitrateKbps", 0).takeIf { it > 0 },
                            sampleRateHz = o.optInt("sampleRateHz", 0).takeIf { it > 0 },
                            thumbPath = o.optString("thumbPath", "").takeIf { it.isNotBlank() },
                            albumThumbPath = o.optString("albumThumbPath", "").takeIf { it.isNotBlank() },
                            userRating = if (o.has("userRating") && !o.isNull("userRating")) {
                                o.optDouble("userRating", Double.NaN).takeIf { !it.isNaN() }
                            } else null,
                            updatedAtSec = o.optLong("updatedAtSec", 0L),
                            sectionTitle = o.optString("sectionTitle", "Music")
                        )
                    )
                }
            }
            CachedPlexLibrary(
                tracks = tracks,
                serverBaseUrl = serverUrl,
                syncedAtMs = syncedAtMs
            )
        }.getOrDefault(CachedPlexLibrary(emptyList(), null, 0L))
    }

    suspend fun loadLibrary(): List<PlexTrackMetadata> = loadLibrarySnapshot().tracks

    suspend fun saveLibrary(
        tracks: List<PlexTrackMetadata>,
        serverBaseUrl: String? = null
    ) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            tracks.forEach { t ->
                arr.put(
                    JSONObject().apply {
                        put("ratingKey", t.ratingKey)
                        put("metadataKey", t.metadataKey)
                        put("partKey", t.partKey)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("albumArtist", t.albumArtist)
                        put("album", t.album)
                        put("genre", t.genre)
                        if (t.year != null) put("year", t.year)
                        if (t.trackNumber != null) put("trackNumber", t.trackNumber)
                        if (t.discNumber != null) put("discNumber", t.discNumber)
                        put("durationMs", t.durationMs)
                        put("sizeBytes", t.sizeBytes)
                        put("container", t.container)
                        put("audioCodec", t.audioCodec)
                        if (t.bitrateKbps != null) put("bitrateKbps", t.bitrateKbps)
                        if (t.sampleRateHz != null) put("sampleRateHz", t.sampleRateHz)
                        if (!t.thumbPath.isNullOrBlank()) put("thumbPath", t.thumbPath)
                        if (!t.albumThumbPath.isNullOrBlank()) put("albumThumbPath", t.albumThumbPath)
                        if (t.userRating != null) put("userRating", t.userRating)
                        put("updatedAtSec", t.updatedAtSec)
                        put("sectionTitle", t.sectionTitle)
                    }
                )
            }
            val payload = JSONObject().apply {
                if (!serverBaseUrl.isNullOrBlank()) put("serverBaseUrl", serverBaseUrl.trim())
                put("syncedAtMs", System.currentTimeMillis())
                put("tracks", arr)
            }.toString()
            writeAtomicText(libraryFile, payload)
        }
    }

    suspend fun loadFavorites(): Set<String> = withContext(Dispatchers.IO) {
        if (!favoritesFile.exists()) return@withContext emptySet()
        runCatching {
            val arr = JSONArray(favoritesFile.readText())
            buildSet(arr.length()) {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i, "").trim()
                    if (id.isNotBlank()) add(id)
                }
            }
        }.getOrDefault(emptySet())
    }

    suspend fun saveFavorites(favoriteIds: Set<String>) = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray()
            favoriteIds.forEach { arr.put(it) }
            writeAtomicText(favoritesFile, arr.toString())
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching { libraryFile.delete() }
        runCatching { favoritesFile.delete() }
    }

    private fun writeAtomicText(target: File, content: String) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        temp.writeText(content)
        if (!temp.renameTo(target)) {
            target.writeText(content)
            temp.delete()
        }
    }

    companion object {
        private const val LIBRARY_CACHE_FILE = "plex_library_cache_v1.json"
        private const val FAVORITES_CACHE_FILE = "plex_favorites_v1.json"
    }
}
