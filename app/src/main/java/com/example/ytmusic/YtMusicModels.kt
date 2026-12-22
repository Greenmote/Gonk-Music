package com.example.ytmusic

import androidx.compose.runtime.Immutable
import com.example.data.local.TrackEntity

@Immutable
data class YtMusicSession(
    val rawCookie: String = "",
    val baseUrl: String = DEFAULT_BASE_URL,
    val accountName: String = "",
    val lastAuthError: String? = null
) {
    val sapisid: String?
        get() = extractSapisidFromCookie(rawCookie)

    val isAuthenticated: Boolean
        get() = !sapisid.isNullOrBlank()

    val effectiveBaseUrl: String
        get() = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_BASE_URL }

    companion object {
        const val DEFAULT_BASE_URL = "https://music.youtube.com"
        const val ORIGIN = "https://music.youtube.com"

        fun extractSapisidFromCookie(rawCookie: String): String? {
            if (rawCookie.isBlank()) return null
            val pairs = rawCookie.split(';')
                .mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null
                    else part.substring(0, idx).trim() to part.substring(idx + 1).trim()
                }
                .toMap()
            return pairs["SAPISID"]
                ?: pairs["__Secure-3PAPISID"]
                ?: pairs["__Secure-1PAPISID"]
        }
    }
}

@Immutable
data class YtMusicThumbnail(
    val url: String,
    val width: Int = 0,
    val height: Int = 0
)

@Immutable
data class YtMusicArtistRef(
    val name: String,
    val browseId: String? = null
)

@Immutable
data class YtMusicAlbumRef(
    val name: String,
    val browseId: String? = null
)

@Immutable
data class YtMusicTrackItem(
    val videoId: String,
    val title: String,
    val artists: List<YtMusicArtistRef> = emptyList(),
    val album: YtMusicAlbumRef? = null,
    val durationText: String? = null,
    val durationMs: Long = 0L,
    val thumbnails: List<YtMusicThumbnail> = emptyList(),
    val playlistSetVideoId: String? = null,
    val isExplicit: Boolean = false,
    val isPlayable: Boolean = true,
    val musicVideoType: String? = null,
    val isVideo: Boolean = false
) {
    val artistDisplay: String
        get() = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }

    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url

    fun toTrackEntity(
        streamUrl: String = "",
        isFavorite: Boolean = false
    ): TrackEntity {
        return TrackEntity(
            fileId = "$TRACK_ID_PREFIX$videoId",
            fileName = title,
            title = title,
            artist = artistDisplay,
            albumArtist = artists.firstOrNull()?.name ?: artistDisplay,
            album = album?.name.orEmpty(),
            genre = "",
            year = null,
            trackNumber = null,
            durationMs = durationMs,
            sizeBytes = 0L,
            mimeType = "audio/mp4",
            formatLabel = "",
            audioSpecLabel = "",
            folderId = TrackEntity.YTMUSIC_FOLDER_LIBRARY,
            folderPath = "",
            artworkUrl = bestThumbnailUrl,
            modifiedTime = "",
            tagsEnriched = true,
            isFavorite = isFavorite,
            metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
            sourceType = TrackEntity.SOURCE_YTMUSIC,
            mediaUri = streamUrl
        )
    }

    companion object {
        const val TRACK_ID_PREFIX = "ytmusic:"
        fun videoIdFromFileId(fileId: String): String =
            fileId.removePrefix(TRACK_ID_PREFIX)
    }
}

@Immutable
data class YtMusicAlbumItem(
    val browseId: String,
    val title: String,
    val artists: List<YtMusicArtistRef> = emptyList(),
    val year: String? = null,
    val albumType: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList()
) {
    val artistDisplay: String
        get() = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" }

    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
data class YtMusicArtistItem(
    val browseId: String,
    val name: String,
    val subscriberCountText: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList()
) {
    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
data class YtMusicPlaylistItem(
    val playlistId: String,
    val browseId: String,
    val title: String,
    val author: String? = null,
    val trackCountText: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList()
) {
    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
sealed interface YtMusicShelfItem {
    val id: String
    val title: String
    val subtitle: String
    val thumbnailUrl: String?

    data class Track(val track: YtMusicTrackItem) : YtMusicShelfItem {
        override val id: String get() = "track:${track.videoId}"
        override val title: String get() = track.title
        override val subtitle: String get() = buildString {
            append(track.artistDisplay)
            track.album?.name?.takeIf { it.isNotBlank() }?.let {
                append(" • ")
                append(it)
            }
        }
        override val thumbnailUrl: String? get() = track.bestThumbnailUrl
    }

    data class Album(val album: YtMusicAlbumItem) : YtMusicShelfItem {
        override val id: String get() = "album:${album.browseId}"
        override val title: String get() = album.title
        override val subtitle: String get() = listOfNotNull(album.albumType, album.artistDisplay, album.year)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
        override val thumbnailUrl: String? get() = album.bestThumbnailUrl
    }

    data class Artist(val artist: YtMusicArtistItem) : YtMusicShelfItem {
        override val id: String get() = "artist:${artist.browseId}"
        override val title: String get() = artist.name
        override val subtitle: String get() = artist.subscriberCountText ?: "Artist"
        override val thumbnailUrl: String? get() = artist.bestThumbnailUrl
    }

    data class Playlist(val playlist: YtMusicPlaylistItem) : YtMusicShelfItem {
        override val id: String get() = "playlist:${playlist.playlistId}"
        override val title: String get() = playlist.title
        override val subtitle: String get() = listOfNotNull(playlist.author, playlist.trackCountText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
        override val thumbnailUrl: String? get() = playlist.bestThumbnailUrl
    }
}

@Immutable
data class YtMusicHomeShelf(
    val title: String,
    val items: List<YtMusicShelfItem>,
    val continuation: String? = null
)

@Immutable
data class YtMusicHomeFeed(
    val shelves: List<YtMusicHomeShelf> = emptyList(),
    val continuation: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null
) {
    val isEmpty: Boolean get() = shelves.isEmpty()
}

enum class YtMusicSearchFilter(val label: String, val params: String?) {
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"),
    VIDEOS("Videos", "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D"),
    ARTISTS("Artists", "EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D"),
    ALBUMS("Albums", "EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D"),
    PLAYLISTS("Playlists", "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo%3D"),
    PODCASTS("Podcasts", "EgWKAQJQAWoOEBEQEBAEEAMQChAJEBU%3D"),
    EPISODES("Episodes", "EgWKAQJIAWoOEBEQEBAEEAMQChAJEBU%3D")
}

@Immutable
data class YtMusicSearchResults(
    val query: String = "",
    val filter: YtMusicSearchFilter = YtMusicSearchFilter.ALL,
    val items: List<YtMusicShelfItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val isEmpty: Boolean get() = items.isEmpty()
}

@Immutable
data class YtMusicArtistPage(
    val browseId: String,
    val name: String,
    val description: String? = null,
    val subscriberCountText: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList(),
    val topSongs: List<YtMusicTrackItem> = emptyList(),
    val albums: List<YtMusicAlbumItem> = emptyList(),
    val singles: List<YtMusicAlbumItem> = emptyList(),
    val relatedArtists: List<YtMusicArtistItem> = emptyList(),
    val albumsBrowseId: String? = null,
    val albumsParams: String? = null,
    val singlesBrowseId: String? = null,
    val singlesParams: String? = null
) {
    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
data class YtMusicAlbumPage(
    val browseId: String,
    val title: String,
    val artist: String = "",
    val releaseYear: String? = null,
    val description: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList(),
    val tracks: List<YtMusicTrackItem> = emptyList(),
    val audioPlaylistId: String? = null
) {
    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
data class YtMusicPlaylistPage(
    val playlistId: String,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val trackCountText: String? = null,
    val thumbnails: List<YtMusicThumbnail> = emptyList(),
    val tracks: List<YtMusicTrackItem> = emptyList(),
    val continuation: String? = null
) {
    val bestThumbnailUrl: String?
        get() = thumbnails.maxByOrNull { it.width * it.height }?.url ?: thumbnails.lastOrNull()?.url
}

@Immutable
data class YtMusicStreamInfo(
    val videoId: String,
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val contentLength: Long? = null,
    val expiresAtMs: Long,
    val durationMs: Long = 0L,
    val userAgent: String? = null,
    val isPartialFallback: Boolean = false
) {
    fun isExpiredOrExpiringSoon(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAtMs <= nowMs + 60_000L
}

enum class YtMusicLibrarySubTab(val label: String) {
    LIKED_SONGS("Liked Songs"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PODCASTS("Podcasts")
}

@Immutable
data class YtMusicLibraryState(
    val selectedTab: YtMusicLibrarySubTab = YtMusicLibrarySubTab.LIKED_SONGS,
    val likedSongs: List<YtMusicTrackItem> = emptyList(),
    val likedSongsContinuation: String? = null,
    val playlists: List<YtMusicPlaylistItem> = emptyList(),
    val albums: List<YtMusicAlbumItem> = emptyList(),
    val artists: List<YtMusicArtistItem> = emptyList(),
    val podcastShelves: List<YtMusicHomeShelf> = emptyList(),
    val isLoadingPodcasts: Boolean = false,
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null
)

sealed class YtMusicException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class AuthExpired(message: String = "YouTube Music session cookie expired or is invalid. Please update your cookies in Settings.") :
        YtMusicException(message)

    class Network(message: String, cause: Throwable? = null) : YtMusicException(message, cause)
    class Unplayable(message: String) : YtMusicException(message)
    class Parse(message: String, cause: Throwable? = null) : YtMusicException(message, cause)
}

@Immutable
data class YtMusicUiState(
    val session: YtMusicSession = YtMusicSession(),
    val showSetupScreen: Boolean = false,
    val homeFeed: YtMusicHomeFeed = YtMusicHomeFeed(),
    val searchQuery: String = "",
    val searchFilter: YtMusicSearchFilter = YtMusicSearchFilter.ALL,
    val searchSuggestions: List<String> = emptyList(),
    val searchResults: YtMusicSearchResults = YtMusicSearchResults(),
    val library: YtMusicLibraryState = YtMusicLibraryState(),
    val selectedArtist: YtMusicArtistPage? = null,
    val selectedAlbum: YtMusicAlbumPage? = null,
    val selectedPlaylist: YtMusicPlaylistPage? = null,
    val isLoadingDetail: Boolean = false,
    val isLoadingMorePlaylist: Boolean = false,
    val detailError: String? = null,
    val upNextQueue: List<YtMusicTrackItem> = emptyList(),
    val isResolvingStream: Boolean = false,
    val playbackError: String? = null,
    val downloadedTrackIds: Set<String> = emptySet(),
    val downloadingTrackIds: Set<String> = emptySet()
)
