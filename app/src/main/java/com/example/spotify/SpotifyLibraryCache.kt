package com.example.spotify

import android.content.Context
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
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
    val discNumber: Int? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val isFavorite: Boolean = false,
    val inSavedAlbum: Boolean = false
)

/**
 * Private app-internal cache for the user's synced Spotify library and Spotify Home feed so tracks
 * and Home recommendations appear immediately on app launch without refreshing every launch.
 */
class SpotifyLibraryCache(context: Context) {

    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val homeFeedCacheFile = File(context.applicationContext.filesDir, HOME_FEED_CACHE_FILE_NAME)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun lastLibrarySyncMs(): Long = if (cacheFile.exists()) cacheFile.lastModified() else 0L

    fun lastHomeFeedSyncMs(): Long = if (homeFeedCacheFile.exists()) homeFeedCacheFile.lastModified() else 0L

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
                    discNumber = item.discNumber,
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
                    discNumber = t.discNumber,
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

    suspend fun loadHomeFeed(): SpotifyHomeFeed? = withContext(Dispatchers.IO) {
        if (!homeFeedCacheFile.exists()) return@withContext null
        runCatching {
            val raw = homeFeedCacheFile.readText()
            if (raw.isBlank()) return@runCatching null
            val root = JSONObject(raw)
            val feed = SpotifyHomeFeed(
                quickPicks = root.optJSONArray("quickPicks").toQuickPickList(),
                jumpBackIn = root.optJSONArray("jumpBackIn").toJumpBackInList(),
                recentlyPlayedTracks = root.optJSONArray("recentlyPlayedTracks").toTrackList(),
                topTracks = root.optJSONArray("topTracks").toTrackList(),
                topArtists = root.optJSONArray("topArtists").toArtistList(),
                madeForYouPlaylists = root.optJSONArray("madeForYouPlaylists").toPlaylistList(),
                radioAndMixPlaylists = root.optJSONArray("radioAndMixPlaylists").toPlaylistList(),
                newReleases = root.optJSONArray("newReleases").toAlbumList(),
                moreLikeShelves = root.optJSONArray("moreLikeShelves").toMoreLikeShelfList(),
                recentlySavedAlbums = root.optJSONArray("recentlySavedAlbums").toAlbumList(),
                isLoading = false,
                hasLoaded = true,
                needsScopeReconnect = false,
                errorMessage = null
            )
            feed.takeIf { !it.isEmpty }
        }.getOrNull()
    }

    suspend fun saveHomeFeed(feed: SpotifyHomeFeed) = withContext(Dispatchers.IO) {
        if (feed.isEmpty) return@withContext
        runCatching {
            val root = JSONObject().apply {
                put("quickPicks", JSONArray().apply { feed.quickPicks.forEach { put(it.toJson()) } })
                put("jumpBackIn", JSONArray().apply { feed.jumpBackIn.forEach { put(it.toJson()) } })
                put("recentlyPlayedTracks", JSONArray().apply { feed.recentlyPlayedTracks.forEach { put(it.toJson()) } })
                put("topTracks", JSONArray().apply { feed.topTracks.forEach { put(it.toJson()) } })
                put("topArtists", JSONArray().apply { feed.topArtists.forEach { put(it.toJson()) } })
                put("madeForYouPlaylists", JSONArray().apply { feed.madeForYouPlaylists.forEach { put(it.toJson()) } })
                put("radioAndMixPlaylists", JSONArray().apply { feed.radioAndMixPlaylists.forEach { put(it.toJson()) } })
                put("newReleases", JSONArray().apply { feed.newReleases.forEach { put(it.toJson()) } })
                put("moreLikeShelves", JSONArray().apply { feed.moreLikeShelves.forEach { put(it.toJson()) } })
                put("recentlySavedAlbums", JSONArray().apply { feed.recentlySavedAlbums.forEach { put(it.toJson()) } })
            }
            val tmpFile = File(homeFeedCacheFile.parentFile, "$HOME_FEED_CACHE_FILE_NAME.tmp")
            tmpFile.writeText(root.toString())
            if (!tmpFile.renameTo(homeFeedCacheFile)) {
                homeFeedCacheFile.writeText(tmpFile.readText())
                tmpFile.delete()
            }
        }
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        runCatching {
            if (cacheFile.exists()) cacheFile.delete()
        }
        runCatching {
            if (homeFeedCacheFile.exists()) homeFeedCacheFile.delete()
        }
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key, "").takeIf { it.isNotBlank() } else null

    private fun SpotifyTrackItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("uri", uri)
        put("name", name)
        put("artists", artists)
        if (!primaryArtistId.isNullOrBlank()) put("primaryArtistId", primaryArtistId)
        if (!albumId.isNullOrBlank()) put("albumId", albumId)
        put("albumName", albumName)
        if (!albumArtist.isNullOrBlank()) put("albumArtist", albumArtist)
        if (!albumArtUrl.isNullOrBlank()) put("albumArtUrl", albumArtUrl)
        if (releaseYear != null) put("releaseYear", releaseYear)
        put("durationMs", durationMs)
        put("trackNumber", trackNumber)
        put("discNumber", discNumber)
    }

    private fun JSONObject.toTrackItem(): SpotifyTrackItem = SpotifyTrackItem(
        id = optString("id", ""),
        uri = optString("uri", ""),
        name = optString("name", ""),
        artists = optString("artists", ""),
        primaryArtistId = optNullableString("primaryArtistId"),
        albumId = optNullableString("albumId"),
        albumName = optString("albumName", ""),
        albumArtist = optNullableString("albumArtist"),
        albumArtUrl = optNullableString("albumArtUrl"),
        releaseYear = if (has("releaseYear") && !isNull("releaseYear")) optInt("releaseYear", 0).takeIf { it > 0 } else null,
        durationMs = optLong("durationMs", 0L),
        trackNumber = optInt("trackNumber", 0),
        discNumber = optInt("discNumber", 0)
    )

    private fun JSONArray?.toTrackList(): List<SpotifyTrackItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val item = obj.toTrackItem()
                if (item.uri.isNotBlank()) add(item)
            }
        }
    }

    private fun SpotifyAlbumItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("uri", uri)
        put("name", name)
        put("artists", artists)
        if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
        if (!releaseYear.isNullOrBlank()) put("releaseYear", releaseYear)
        put("totalTracks", totalTracks)
        if (!albumType.isNullOrBlank()) put("albumType", albumType)
        if (!releaseDate.isNullOrBlank()) put("releaseDate", releaseDate)
    }

    private fun JSONObject.toAlbumItem(): SpotifyAlbumItem = SpotifyAlbumItem(
        id = optString("id", ""),
        uri = optString("uri", ""),
        name = optString("name", ""),
        artists = optString("artists", ""),
        imageUrl = optNullableString("imageUrl"),
        releaseYear = optNullableString("releaseYear"),
        totalTracks = optInt("totalTracks", 0),
        albumType = optNullableString("albumType"),
        releaseDate = optNullableString("releaseDate")
    )

    private fun JSONArray?.toAlbumList(): List<SpotifyAlbumItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val item = obj.toAlbumItem()
                if (item.id.isNotBlank()) add(item)
            }
        }
    }

    private fun SpotifyArtistItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("uri", uri)
        put("name", name)
        if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
        put("followers", followers)
        put("genres", JSONArray().apply { genres.forEach { put(it) } })
    }

    private fun JSONObject.toArtistItem(): SpotifyArtistItem {
        val genresArr = optJSONArray("genres")
        val genresList = if (genresArr != null) {
            buildList(genresArr.length()) {
                for (i in 0 until genresArr.length()) {
                    val g = genresArr.optString(i, "").trim()
                    if (g.isNotEmpty()) add(g)
                }
            }
        } else {
            emptyList()
        }
        return SpotifyArtistItem(
            id = optString("id", ""),
            uri = optString("uri", ""),
            name = optString("name", ""),
            imageUrl = optNullableString("imageUrl"),
            followers = optInt("followers", 0),
            genres = genresList
        )
    }

    private fun JSONArray?.toArtistList(): List<SpotifyArtistItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val item = obj.toArtistItem()
                if (item.id.isNotBlank()) add(item)
            }
        }
    }

    private fun SpotifyPlaylistItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("uri", uri)
        put("name", name)
        put("ownerName", ownerName)
        put("description", description)
        if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
        put("totalTracks", totalTracks)
    }

    private fun JSONObject.toPlaylistItem(): SpotifyPlaylistItem = SpotifyPlaylistItem(
        id = optString("id", ""),
        uri = optString("uri", ""),
        name = optString("name", ""),
        ownerName = optString("ownerName", ""),
        description = optString("description", ""),
        imageUrl = optNullableString("imageUrl"),
        totalTracks = optInt("totalTracks", 0)
    )

    private fun JSONArray?.toPlaylistList(): List<SpotifyPlaylistItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val item = obj.toPlaylistItem()
                if (item.id.isNotBlank()) add(item)
            }
        }
    }

    private fun SpotifyQuickPickItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
        put("kind", kind.name)
        if (playlist != null) put("playlist", playlist.toJson())
        if (album != null) put("album", album.toJson())
        if (artist != null) put("artist", artist.toJson())
    }

    private fun JSONArray?.toQuickPickList(): List<SpotifyQuickPickItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val kind = runCatching { SpotifyQuickPickKind.valueOf(obj.optString("kind", "")) }.getOrNull() ?: continue
                val id = obj.optString("id", "")
                if (id.isBlank()) continue
                add(
                    SpotifyQuickPickItem(
                        id = id,
                        title = obj.optString("title", ""),
                        imageUrl = obj.optNullableString("imageUrl"),
                        kind = kind,
                        playlist = obj.optJSONObject("playlist")?.toPlaylistItem(),
                        album = obj.optJSONObject("album")?.toAlbumItem(),
                        artist = obj.optJSONObject("artist")?.toArtistItem()
                    )
                )
            }
        }
    }

    private fun SpotifyJumpBackInItem.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("subtitle", subtitle)
        if (!imageUrl.isNullOrBlank()) put("imageUrl", imageUrl)
        if (playlist != null) put("playlist", playlist.toJson())
        if (album != null) put("album", album.toJson())
        if (artist != null) put("artist", artist.toJson())
    }

    private fun JSONArray?.toJumpBackInList(): List<SpotifyJumpBackInItem> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val id = obj.optString("id", "")
                if (id.isBlank()) continue
                add(
                    SpotifyJumpBackInItem(
                        id = id,
                        title = obj.optString("title", ""),
                        subtitle = obj.optString("subtitle", ""),
                        imageUrl = obj.optNullableString("imageUrl"),
                        playlist = obj.optJSONObject("playlist")?.toPlaylistItem(),
                        album = obj.optJSONObject("album")?.toAlbumItem(),
                        artist = obj.optJSONObject("artist")?.toArtistItem()
                    )
                )
            }
        }
    }

    private fun SpotifyBecauseYouListenShelf.toJson(): JSONObject = JSONObject().apply {
        put("seedArtistName", seedArtistName)
        if (!seedArtistImageUrl.isNullOrBlank()) put("seedArtistImageUrl", seedArtistImageUrl)
        put("artists", JSONArray().apply { artists.forEach { put(it.toJson()) } })
        put("albums", JSONArray().apply { albums.forEach { put(it.toJson()) } })
        put("playlists", JSONArray().apply { playlists.forEach { put(it.toJson()) } })
    }

    private fun JSONArray?.toMoreLikeShelfList(): List<SpotifyBecauseYouListenShelf> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                val obj = optJSONObject(i) ?: continue
                val seed = obj.optString("seedArtistName", "")
                if (seed.isBlank()) continue
                val shelf = SpotifyBecauseYouListenShelf(
                    seedArtistName = seed,
                    seedArtistImageUrl = obj.optNullableString("seedArtistImageUrl"),
                    artists = obj.optJSONArray("artists").toArtistList(),
                    albums = obj.optJSONArray("albums").toAlbumList(),
                    playlists = obj.optJSONArray("playlists").toPlaylistList()
                )
                if (!shelf.isEmpty) add(shelf)
            }
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "spotify_library_cache_v1.json"
        private const val HOME_FEED_CACHE_FILE_NAME = "spotify_home_feed_cache_v1.json"
    }
}
