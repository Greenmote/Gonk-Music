package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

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

    /**
     * Local tracks are always eligible for Albums and Artists views; Spotify tracks are only
     * included in Albums and Artists when they belong to a user-saved Spotify album.
     */
    val isIncludedInAlbumsAndArtists: Boolean
        get() = !isSpotifyTrack || folderId == SPOTIFY_FOLDER_SAVED_ALBUM

    companion object {
        const val CURRENT_METADATA_VERSION = 2
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_SPOTIFY = "SPOTIFY"
        const val SPOTIFY_FOLDER_LIBRARY = "spotify_library"
        const val SPOTIFY_FOLDER_SAVED_ALBUM = "spotify_saved_album"
    }
}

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
