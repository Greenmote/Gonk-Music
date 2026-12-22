package com.example.ytmusic

import android.content.Context
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists YouTube Music library metadata (Liked Songs, Playlists, Saved Albums, Followed Artists,
 * and hydrated saved-album TrackEntity rows) so albums and artists appear instantaneously and
 * reliably on every app launch without depending on flaky startup network timing.
 */
class YtMusicLibraryCache(context: Context) {

    private val cacheFile = File(context.applicationContext.filesDir, CACHE_FILE_NAME)
    private val tracksCacheFile = File(context.applicationContext.filesDir, TRACKS_CACHE_FILE_NAME)

    data class CachedLibrarySnapshot(
        val likedSongs: List<YtMusicTrackItem>,
        val playlists: List<YtMusicPlaylistItem>,
        val albums: List<YtMusicAlbumItem>,
        val artists: List<YtMusicArtistItem>,
        val tracks: List<TrackEntity>
    ) {
        val isEmpty: Boolean
            get() = likedSongs.isEmpty() && playlists.isEmpty() && albums.isEmpty() && artists.isEmpty() && tracks.isEmpty()
    }

    suspend fun load(): CachedLibrarySnapshot = withContext(Dispatchers.IO) {
        val libJson = runCatching {
            if (cacheFile.exists()) JSONObject(cacheFile.readText()) else null
        }.getOrNull()

        val likedSongs = libJson?.optJSONArray("likedSongs")?.let(::decodeTracks).orEmpty()
        val playlists = libJson?.optJSONArray("playlists")?.let(::decodePlaylists).orEmpty()
        val albums = libJson?.optJSONArray("albums")?.let(::decodeAlbums).orEmpty()
        val artists = libJson?.optJSONArray("artists")?.let(::decodeArtists).orEmpty()
        val tracks = runCatching {
            if (tracksCacheFile.exists()) decodeEntities(JSONArray(tracksCacheFile.readText())) else emptyList()
        }.getOrDefault(emptyList())

        CachedLibrarySnapshot(
            likedSongs = likedSongs,
            playlists = playlists,
            albums = albums,
            artists = artists,
            tracks = tracks
        )
    }

    suspend fun saveLibrary(library: YtMusicLibraryState) = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject()
                .put("likedSongs", encodeTracks(library.likedSongs))
                .put("playlists", encodePlaylists(library.playlists))
                .put("albums", encodeAlbums(library.albums))
                .put("artists", encodeArtists(library.artists))
            atomicWrite(cacheFile, root.toString())
        }
    }

    suspend fun saveTracks(tracks: List<TrackEntity>) = withContext(Dispatchers.IO) {
        runCatching {
            atomicWrite(tracksCacheFile, encodeEntities(tracks).toString())
        }
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun encodeThumbnails(list: List<YtMusicThumbnail>): JSONArray = JSONArray().apply {
        list.forEach { t ->
            put(JSONObject().put("url", t.url).put("w", t.width).put("h", t.height))
        }
    }

    private fun decodeThumbnails(arr: JSONArray?): List<YtMusicThumbnail> {
        if (arr == null) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url")
                if (url.isNotBlank()) add(YtMusicThumbnail(url, o.optInt("w"), o.optInt("h")))
            }
        }
    }

    private fun encodeTracks(list: List<YtMusicTrackItem>): JSONArray = JSONArray().apply {
        list.forEach { t ->
            put(
                JSONObject()
                    .put("videoId", t.videoId)
                    .put("title", t.title)
                    .put("artists", JSONArray().apply {
                        t.artists.forEach { a ->
                            put(JSONObject().put("name", a.name).put("browseId", a.browseId ?: JSONObject.NULL))
                        }
                    })
                    .put("albumName", t.album?.name ?: "")
                    .put("albumBrowseId", t.album?.browseId ?: JSONObject.NULL)
                    .put("durationText", t.durationText ?: JSONObject.NULL)
                    .put("durationMs", t.durationMs)
                    .put("thumbnails", encodeThumbnails(t.thumbnails))
                    .put("isExplicit", t.isExplicit)
                    .put("isVideo", t.isVideo)
            )
        }
    }

    private fun decodeTracks(arr: JSONArray): List<YtMusicTrackItem> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val videoId = o.optString("videoId")
            if (videoId.isBlank()) continue
            val artistArr = o.optJSONArray("artists")
            val artists = buildList {
                if (artistArr != null) {
                    for (j in 0 until artistArr.length()) {
                        val ao = artistArr.optJSONObject(j) ?: continue
                        val name = ao.optString("name")
                        if (name.isNotBlank()) {
                            add(YtMusicArtistRef(name, ao.optString("browseId").takeIf { it.isNotBlank() && it != "null" }))
                        }
                    }
                }
            }
            val albumName = o.optString("albumName")
            val albumRef = if (albumName.isNotBlank()) {
                YtMusicAlbumRef(albumName, o.optString("albumBrowseId").takeIf { it.isNotBlank() && it != "null" })
            } else null
            add(
                YtMusicTrackItem(
                    videoId = videoId,
                    title = o.optString("title"),
                    artists = artists,
                    album = albumRef,
                    durationText = o.optString("durationText").takeIf { it.isNotBlank() && it != "null" },
                    durationMs = o.optLong("durationMs", 0L),
                    thumbnails = decodeThumbnails(o.optJSONArray("thumbnails")),
                    isExplicit = o.optBoolean("isExplicit", false),
                    isVideo = o.optBoolean("isVideo", false)
                )
            )
        }
    }

    private fun encodeAlbums(list: List<YtMusicAlbumItem>): JSONArray = JSONArray().apply {
        list.forEach { a ->
            put(
                JSONObject()
                    .put("browseId", a.browseId)
                    .put("title", a.title)
                    .put("artists", JSONArray().apply {
                        a.artists.forEach { r ->
                            put(JSONObject().put("name", r.name).put("browseId", r.browseId ?: JSONObject.NULL))
                        }
                    })
                    .put("year", a.year ?: JSONObject.NULL)
                    .put("albumType", a.albumType ?: JSONObject.NULL)
                    .put("thumbnails", encodeThumbnails(a.thumbnails))
            )
        }
    }

    private fun decodeAlbums(arr: JSONArray): List<YtMusicAlbumItem> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val browseId = o.optString("browseId")
            if (browseId.isBlank()) continue
            val artistArr = o.optJSONArray("artists")
            val artists = buildList {
                if (artistArr != null) {
                    for (j in 0 until artistArr.length()) {
                        val ao = artistArr.optJSONObject(j) ?: continue
                        val name = ao.optString("name")
                        if (name.isNotBlank()) {
                            add(YtMusicArtistRef(name, ao.optString("browseId").takeIf { it.isNotBlank() && it != "null" }))
                        }
                    }
                }
            }
            add(
                YtMusicAlbumItem(
                    browseId = browseId,
                    title = o.optString("title"),
                    artists = artists,
                    year = o.optString("year").takeIf { it.isNotBlank() && it != "null" },
                    albumType = o.optString("albumType").takeIf { it.isNotBlank() && it != "null" },
                    thumbnails = decodeThumbnails(o.optJSONArray("thumbnails"))
                )
            )
        }
    }

    private fun encodeArtists(list: List<YtMusicArtistItem>): JSONArray = JSONArray().apply {
        list.forEach { a ->
            put(
                JSONObject()
                    .put("browseId", a.browseId)
                    .put("name", a.name)
                    .put("sub", a.subscriberCountText ?: JSONObject.NULL)
                    .put("thumbnails", encodeThumbnails(a.thumbnails))
            )
        }
    }

    private fun decodeArtists(arr: JSONArray): List<YtMusicArtistItem> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val browseId = o.optString("browseId")
            if (browseId.isBlank()) continue
            add(
                YtMusicArtistItem(
                    browseId = browseId,
                    name = o.optString("name"),
                    subscriberCountText = o.optString("sub").takeIf { it.isNotBlank() && it != "null" },
                    thumbnails = decodeThumbnails(o.optJSONArray("thumbnails"))
                )
            )
        }
    }

    private fun encodePlaylists(list: List<YtMusicPlaylistItem>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject()
                    .put("playlistId", p.playlistId)
                    .put("browseId", p.browseId)
                    .put("title", p.title)
                    .put("author", p.author ?: JSONObject.NULL)
                    .put("count", p.trackCountText ?: JSONObject.NULL)
                    .put("thumbnails", encodeThumbnails(p.thumbnails))
            )
        }
    }

    private fun decodePlaylists(arr: JSONArray): List<YtMusicPlaylistItem> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val playlistId = o.optString("playlistId")
            if (playlistId.isBlank()) continue
            add(
                YtMusicPlaylistItem(
                    playlistId = playlistId,
                    browseId = o.optString("browseId", playlistId),
                    title = o.optString("title"),
                    author = o.optString("author").takeIf { it.isNotBlank() && it != "null" },
                    trackCountText = o.optString("count").takeIf { it.isNotBlank() && it != "null" },
                    thumbnails = decodeThumbnails(o.optJSONArray("thumbnails"))
                )
            )
        }
    }

    private fun encodeEntities(list: List<TrackEntity>): JSONArray = JSONArray().apply {
        list.forEach { t ->
            put(
                JSONObject()
                    .put("fileId", t.fileId)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("albumArtist", t.albumArtist)
                    .put("album", t.album)
                    .put("year", t.year ?: JSONObject.NULL)
                    .put("trackNumber", t.trackNumber ?: JSONObject.NULL)
                    .put("durationMs", t.durationMs)
                    .put("folderId", t.folderId)
                    .put("artworkUrl", t.artworkUrl ?: JSONObject.NULL)
                    .put("isFavorite", t.isFavorite)
            )
        }
    }

    private fun decodeEntities(arr: JSONArray): List<TrackEntity> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val fileId = o.optString("fileId")
            if (fileId.isBlank()) continue
            add(
                TrackEntity(
                    fileId = fileId,
                    fileName = o.optString("title"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    albumArtist = o.optString("albumArtist"),
                    album = o.optString("album"),
                    genre = "",
                    year = if (o.isNull("year")) null else o.optInt("year"),
                    trackNumber = if (o.isNull("trackNumber")) null else o.optInt("trackNumber"),
                    durationMs = o.optLong("durationMs", 0L),
                    sizeBytes = 0L,
                    mimeType = "audio/mp4",
                    formatLabel = "",
                    audioSpecLabel = "",
                    folderId = o.optString("folderId", TrackEntity.YTMUSIC_FOLDER_LIBRARY),
                    folderPath = "",
                    artworkUrl = o.optString("artworkUrl").takeIf { it.isNotBlank() && it != "null" },
                    modifiedTime = "",
                    tagsEnriched = true,
                    isFavorite = o.optBoolean("isFavorite", false),
                    metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                    sourceType = TrackEntity.SOURCE_YTMUSIC,
                    mediaUri = ""
                )
            )
        }
    }

    companion object {
        private const val CACHE_FILE_NAME = "ytmusic_library_cache.json"
        private const val TRACKS_CACHE_FILE_NAME = "ytmusic_tracks_cache.json"
    }
}
