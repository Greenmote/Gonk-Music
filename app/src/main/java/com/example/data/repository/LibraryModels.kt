package com.example.data.repository

import androidx.compose.runtime.Immutable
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
    PODCASTS,
    GENRES,
    FAVORITES
}

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

@Immutable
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
) {
    /**
     * Ordered list of distinct effective disc numbers in this album (defaults untagged tracks to Disc 1).
     */
    val distinctDiscNumbers: List<Int>
        get() = tracks
            .map { it.discNumber?.takeIf { d -> d > 0 } ?: 1 }
            .distinct()
            .sorted()

    val discCount: Int
        get() = distinctDiscNumbers.size.coerceAtLeast(1)

    /**
     * True whenever the album spans multiple discs or contains tracks explicitly tagged as Disc 2+.
     */
    val showsDiscHeaders: Boolean
        get() = distinctDiscNumbers.size > 1 || distinctDiscNumbers.any { it > 1 }
}

@Immutable
data class ArtistSummary(
    val name: String,
    val genre: String,
    val albumCount: Int,
    val trackCount: Int,
    val artworkUrl: String?,
    val albums: List<AlbumSummary>,
    val tracks: List<TrackEntity>
)

@Immutable
data class GenreSummary(
    val name: String,
    val trackCount: Int,
    val albumCount: Int,
    val artworkUrl: String?,
    val tracks: List<TrackEntity>
)

@Immutable
sealed interface SyncStatus {
    data object Idle : SyncStatus
    @Immutable
    data class Syncing(
        val label: String,
        val processed: Int = 0,
        val total: Int = 0,
        val isEnrichingHeaders: Boolean = false
    ) : SyncStatus
    @Immutable
    data class Error(val message: String) : SyncStatus
}
