package com.example.data.repository

import com.example.data.local.TrackEntity

enum class ScanMode {
    FULL_SCAN,
    SELECTED_FOLDERS
}

enum class LibraryTab {
    HOME,
    ARTISTS,
    ALBUMS,
    SONGS,
    PLAYLISTS,
    GENRES,
    FAVORITES
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class AlbumSummary(
    val key: String,
    val name: String,
    val artist: String,
    val year: Int?,
    val trackCount: Int,
    val formatLabel: String,
    val folderPath: String,
    val artworkUrl: String?,
    val tracks: List<TrackEntity>
)

data class ArtistSummary(
    val name: String,
    val genre: String,
    val albumCount: Int,
    val trackCount: Int,
    val artworkUrl: String?,
    val albums: List<AlbumSummary>,
    val tracks: List<TrackEntity>
)

data class GenreSummary(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val artworkUrl: String?,
    val tracks: List<TrackEntity>
)

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data class Syncing(
        val label: String,
        val processed: Int = 0,
        val total: Int = 0,
        val isEnrichingHeaders: Boolean = false
    ) : SyncStatus
    data class Error(val message: String) : SyncStatus
}
