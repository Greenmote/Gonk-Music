package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Immutable
@Entity(
    tableName = "tracks",
    indices = [
        Index("artist"),
        Index("album"),
        Index("genre"),
        Index("folderId"),
        Index("sourceType")
    ]
)
data class TrackEntity(
    @PrimaryKey val fileId: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val genre: String,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int? = null,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val formatLabel: String,
    val audioSpecLabel: String,
    val folderId: String,
    val folderPath: String,
    val artworkUrl: String?,
    val modifiedTime: String,
    val tagsEnriched: Boolean = false,
    val isFavorite: Boolean = false,
    val metadataVersion: Int = 0,
    val sourceType: String = SOURCE_LOCAL,
    val mediaUri: String = ""
) {
    val isSpotifyTrack: Boolean
        get() = sourceType == SOURCE_SPOTIFY || fileId.startsWith("spotify:")

    val isPlexTrack: Boolean
        get() = sourceType == SOURCE_PLEX || fileId.startsWith("plex:")

    val isDownloadedPlexTrack: Boolean
        get() = isPlexTrack && folderId == PLEX_FOLDER_OFFLINE

    val isSubsonicTrack: Boolean
        get() = sourceType == SOURCE_SUBSONIC || fileId.startsWith(SUBSONIC_SONG_PREFIX)

    val subsonicSongId: String?
        get() = if (isSubsonicTrack) {
            fileId.removePrefix(SUBSONIC_SONG_PREFIX).takeIf { it.isNotBlank() }
        } else {
            null
        }

    val isYtMusicTrack: Boolean
        get() = sourceType == SOURCE_YTMUSIC || fileId.startsWith(YTMUSIC_TRACK_PREFIX)

    val ytMusicVideoId: String?
        get() = if (isYtMusicTrack) {
            fileId.removePrefix(YTMUSIC_TRACK_PREFIX).takeIf { it.isNotBlank() }
        } else {
            null
        }

    /**
     * Local, Plex, and Subsonic tracks are always eligible for Albums and Artists views;
     * Spotify and YouTube Music tracks are only included in Albums and Artists when they
     * belong to a user-saved album (not individual liked songs).
     */
    val isIncludedInAlbumsAndArtists: Boolean
        get() = (!isSpotifyTrack || folderId == SPOTIFY_FOLDER_SAVED_ALBUM) &&
            (!isYtMusicTrack || folderId == YTMUSIC_FOLDER_SAVED_ALBUM)

    companion object {
        const val CURRENT_METADATA_VERSION = 3
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_SPOTIFY = "SPOTIFY"
        const val SOURCE_PLEX = "PLEX"
        const val SOURCE_SUBSONIC = "SUBSONIC"
        const val SOURCE_YTMUSIC = "YTMUSIC"
        const val SPOTIFY_FOLDER_LIBRARY = "spotify_library"
        const val SPOTIFY_FOLDER_SAVED_ALBUM = "spotify_saved_album"
        const val PLEX_FOLDER_STREAM = "plex_stream"
        const val PLEX_FOLDER_OFFLINE = "plex_offline"
        const val SUBSONIC_SONG_PREFIX = "subsonic:song:"
        const val SUBSONIC_FOLDER_STREAM = "subsonic_stream"
        const val YTMUSIC_TRACK_PREFIX = "ytmusic:"
        const val YTMUSIC_FOLDER_LIBRARY = "ytmusic_library"
        const val YTMUSIC_FOLDER_SAVED_ALBUM = "ytmusic_saved_album"
    }
}

@Immutable
@Entity(
    tableName = "drive_folders",
    indices = [Index("sourceType")]
)
data class LocalFolderEntity(
    @PrimaryKey val folderId: String,
    val name: String,
    val displayPath: String,
    val parentId: String?,
    val isShared: Boolean = false,
    val isSelected: Boolean = false,
    val trackCount: Int = 0,
    val totalSizeBytes: Long = 0L,
    val sourceType: String = TrackEntity.SOURCE_LOCAL
)
