package com.example.spotify

import android.content.Context
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class CachedSpotifyTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val genre: String,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val isFavorite: Boolean = false,
    val inSavedAlbum: Boolean = false
)

/**
 * Private app-internal cache for the user's synced Spotify library so thousands of tracks
 * appear immediately on app launch while background sync refreshes changes.
 */
class SpotifyLibraryCache(context: Context) {

    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    suspend fun load(): List<TrackEntity> = withContext(Dispatchers.IO) {
        if (!cacheFile.exists()) return@withContext emptyList()
        runCatching {
            val raw = cacheFile.readText()
            if (raw.isBlank()) return@runCatching emptyList()
            val items = json.decodeFromString<List<CachedSpotifyTrack>>(raw)
            items.map { item ->
                TrackEntity(
                    fileId = item.uri,
                    fileName = item.title,
                    title = item.title,
                    artist = item.artist,
                    albumArtist = item.albumArtist,
                    album = item.album,
                    genre = item.genre,
                    year = item.year,
                    trackNumber = item.trackNumber,
                    durationMs = item.durationMs,
                    sizeBytes = 0L,
                    mimeType = "audio/spotify",
                    formatLabel = "SPOTIFY",
                    audioSpecLabel = "Spotify",
                    folderId = if (item.inSavedAlbum) {
                        TrackEntity.SPOTIFY_FOLDER_SAVED_ALBUM
                    } else {
                        TrackEntity.SPOTIFY_FOLDER_LIBRARY
                    },
                    folderPath = "Spotify",
                    artworkUrl = item.artworkUrl,
                    modifiedTime = "",
                    tagsEnriched = true,
                    isFavorite = item.isFavorite,
                    metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                    sourceType = TrackEntity.SOURCE_SPOTIFY,
                    mediaUri = item.uri
                )
            }
        }.getOrDefault(emptyList())
    }

    suspend fun save(tracks: List<TrackEntity>) = withContext(Dispatchers.IO) {
        runCatching {
            val payload = tracks.map { t ->
                CachedSpotifyTrack(
                    uri = t.fileId,
                    title = t.title,
                    artist = t.artist,
                    albumArtist = t.albumArtist,
                    album = t.album,
                    genre = t.genre,
                    year = t.year,
                    trackNumber = t.trackNumber,
                    durationMs = t.durationMs,
                    artworkUrl = t.artworkUrl,
                    isFavorite = t.isFavorite,
                    inSavedAlbum = t.folderId == TrackEntity.SPOTIFY_FOLDER_SAVED_ALBUM
                )
            }
            val tmpFile = File(cacheFile.parentFile, "$CACHE_FILE_NAME.tmp")
            tmpFile.writeText(json.encodeToString(payload))
            if (!tmpFile.renameTo(cacheFile)) {
                cacheFile.writeText(tmpFile.readText())
                tmpFile.delete()
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching {
            if (cacheFile.exists()) cacheFile.delete()
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "spotify_library_cache_v1.json"
    }
}
