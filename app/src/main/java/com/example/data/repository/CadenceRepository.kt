package com.example.data.repository

import com.example.data.local.AlbumSortOrder
import com.example.data.local.CadenceDao
import com.example.data.local.CadencePreferences
import com.example.data.local.CadenceSettings
import com.example.data.local.LocalFolderEntity
import com.example.data.local.LocalMusicScanner
import com.example.data.local.ScanProgressUpdate
import com.example.data.local.TrackEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CadenceRepository(
    private val dao: CadenceDao,
    val preferences: CadencePreferences,
    private val localScanner: LocalMusicScanner
) {
    val settings: Flow<CadenceSettings> = preferences.settingsFlow

    val allTracks: Flow<List<TrackEntity>> = dao.observeTracks()

    val allFolders: Flow<List<LocalFolderEntity>> = dao.observeFolders()

    val albums: Flow<List<AlbumSummary>> = allTracks.map { tracks ->
        buildAlbums(tracks)
    }

    val artists: Flow<List<ArtistSummary>> = allTracks.map { tracks ->
        buildArtists(tracks)
    }

    val genres: Flow<List<GenreSummary>> = allTracks.map { tracks ->
        buildGenres(tracks)
    }

    suspend fun refreshLocalFolders(treeUris: Set<String>): List<LocalFolderEntity> =
        localScanner.refreshLocalFolders(treeUris)

    suspend fun toggleFolderSelection(folderId: String, selected: Boolean) {
        dao.setFolderSelected(folderId, selected)
    }

    suspend fun toggleTrackFavorite(fileId: String, isFavorite: Boolean) {
        dao.setTrackFavorite(fileId, isFavorite)
    }

    suspend fun updateTrackDurationIfMissing(fileId: String, durationMs: Long) {
        if (durationMs > 0L) {
            dao.updateTrackDurationIfMissing(fileId, durationMs)
        }
    }

    suspend fun scanLocalLibrary(
        scanMode: ScanMode,
        selectedFolderIds: Set<String>,
        treeUris: Set<String>,
        onProgress: (ScanProgressUpdate) -> Unit
    ): Int {
        val count = localScanner.scanLocalLibrary(
            scanMode = scanMode,
            selectedFolderIds = selectedFolderIds,
            treeUris = treeUris,
            onProgress = onProgress
        )
        preferences.setLastSyncTimestamp(System.currentTimeMillis())
        return count
    }

    suspend fun enrichLocalTracks(onProgress: (ScanProgressUpdate) -> Unit): Int {
        val count = localScanner.enrichPendingLocalTracks(onProgress)
        if (count > 0) {
            preferences.setLastSyncTimestamp(System.currentTimeMillis())
        }
        return count
    }

    companion object {
        private val featuredSuffixRegex = Regex(
            """\s*(?:[\[(]\s*)?(?:feat\.?|ft\.?|featuring)\s+.*$""",
            RegexOption.IGNORE_CASE
        )
        private val multiSpaceRegex = Regex("""\s+""")

        fun primaryArtistFor(track: TrackEntity): String {
            val albumArtist = track.albumArtist.trim()
            if (albumArtist.isNotEmpty() && !albumArtist.equals("Unknown Artist", ignoreCase = true)) {
                return cleanArtistDisplay(albumArtist, stripFeatured = false)
            }
            val artist = track.artist.trim()
            if (artist.isNotEmpty() && !artist.equals("Unknown Artist", ignoreCase = true)) {
                return cleanArtistDisplay(artist, stripFeatured = true)
            }
            return "Unknown Artist"
        }

        fun normalizeArtistKey(rawArtist: String): String {
            val cleaned = cleanArtistDisplay(rawArtist, stripFeatured = true)
            return if (cleaned.isEmpty()) "unknown artist" else cleaned.lowercase()
        }

        private fun cleanArtistDisplay(raw: String, stripFeatured: Boolean): String {
            var value = raw.trim().replace(multiSpaceRegex, " ")
            if (stripFeatured) {
                val stripped = value.replace(featuredSuffixRegex, "").trim()
                if (stripped.isNotEmpty()) {
                    value = stripped
                }
            }
            return value.ifBlank { "Unknown Artist" }
        }

        fun albumKeyFor(artist: String, album: String): String =
            "${normalizeArtistKey(artist)}::${album.trim().lowercase()}"

        fun buildAlbums(
            tracks: List<TrackEntity>,
            sortOrder: AlbumSortOrder = AlbumSortOrder.BY_NAME
        ): List<AlbumSummary> {
            val summaries = tracks.groupBy { albumKeyFor(primaryArtistFor(it), it.album) }
                .map { (key, group) ->
                    val sorted = group.sortedWith(
                        compareBy<TrackEntity> { it.discNumber?.takeIf { d -> d > 0 } ?: 1 }
                            .thenBy { it.trackNumber ?: Int.MAX_VALUE }
                            .thenBy { it.title.lowercase() }
                    )
                    val first = sorted.first()
                    val artistName = pickCanonicalDisplayName(
                        group.map { primaryArtistFor(it) },
                        fallback = "Unknown Artist"
                    )
                    val albumName = pickCanonicalDisplayName(
                        group.map { it.album.trim() },
                        fallback = "Unknown Album"
                    )
                    val year = sorted.mapNotNull { it.year }.firstOrNull()
                    val art = sorted.firstNotNullOfOrNull { it.artworkUrl?.takeIf { url -> url.isNotBlank() } }
                    AlbumSummary(
                        key = key,
                        name = albumName,
                        artist = artistName,
                        year = year,
                        trackCount = sorted.size,
                        formatLabel = first.formatLabel,
                        folderPath = first.folderPath,
                        artworkUrl = art,
                        tracks = sorted
                    )
                }

            return when (sortOrder) {
                AlbumSortOrder.BY_NAME -> summaries.sortedWith(
                    compareBy<AlbumSummary> { it.name.equals("Unknown Album", ignoreCase = true) }
                        .thenBy { it.name.lowercase() }
                        .thenBy { it.artist.lowercase() }
                )
                AlbumSortOrder.BY_ARTIST -> summaries.sortedWith(
                    compareBy<AlbumSummary> { it.artist.equals("Unknown Artist", ignoreCase = true) }
                        .thenBy { it.artist.lowercase() }
                        .thenBy { it.year ?: Int.MAX_VALUE }
                        .thenBy { it.name.lowercase() }
                )
            }
        }

        fun buildArtists(
            tracks: List<TrackEntity>,
            albumSortOrder: AlbumSortOrder = AlbumSortOrder.BY_NAME
        ): List<ArtistSummary> {
            return tracks.groupBy { normalizeArtistKey(primaryArtistFor(it)) }
                .map { (_, group) ->
                    val displayName = pickCanonicalDisplayName(
                        group.map { primaryArtistFor(it) },
                        fallback = "Unknown Artist"
                    )
                    val artistAlbums = buildAlbums(group, albumSortOrder)
                    val topGenre = group
                        .map { it.genre.trim() }
                        .filter {
                            it.isNotBlank() &&
                                !it.equals("Local Audio", ignoreCase = true)
                        }
                        .groupingBy { it }
                        .eachCount()
                        .maxByOrNull { it.value }
                        ?.key ?: "Local Audio"
                    val art = group.firstNotNullOfOrNull { it.artworkUrl?.takeIf { url -> url.isNotBlank() } }
                    ArtistSummary(
                        name = displayName,
                        genre = topGenre,
                        albumCount = artistAlbums.size,
                        trackCount = group.size,
                        artworkUrl = art,
                        albums = artistAlbums,
                        tracks = group.sortedWith(
                            compareBy<TrackEntity> { it.album.lowercase() }
                                .thenBy { it.discNumber?.takeIf { d -> d > 0 } ?: 1 }
                                .thenBy { it.trackNumber ?: Int.MAX_VALUE }
                                .thenBy { it.title.lowercase() }
                        )
                    )
                }
                .sortedWith(
                    compareBy<ArtistSummary> { it.name.equals("Unknown Artist", ignoreCase = true) }
                        .thenBy { it.name.lowercase() }
                )
        }

        fun buildGenres(tracks: List<TrackEntity>): List<GenreSummary> {
            val defaultGenre = "Local Audio"
            return tracks.groupBy { it.genre.trim().ifBlank { defaultGenre }.lowercase() }
                .map { (_, group) ->
                    val genreName = pickCanonicalDisplayName(
                        group.map { it.genre.trim() },
                        fallback = defaultGenre
                    )
                    val albumCount = group.map { albumKeyFor(primaryArtistFor(it), it.album) }.distinct().size
                    GenreSummary(
                        name = genreName,
                        trackCount = group.size,
                        albumCount = albumCount,
                        artworkUrl = group.firstNotNullOfOrNull { it.artworkUrl?.takeIf { url -> url.isNotBlank() } },
                        tracks = group
                    )
                }
                .sortedByDescending { it.trackCount }
        }

        private fun pickCanonicalDisplayName(candidates: List<String>, fallback: String): String {
            return candidates
                .filter { it.isNotBlank() }
                .groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                ?: fallback
        }
    }
}
