package com.example.plex

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class PlexSession(
    val clientId: String = "",
    val authToken: String = "",
    val serverAccessToken: String = "",
    val username: String = "",
    val serverName: String = "",
    val serverBaseUrl: String = "",
    val serverMachineId: String = ""
) {
    val effectiveServerToken: String
        get() = serverAccessToken.ifBlank { authToken }

    val isAccountSignedIn: Boolean
        get() = authToken.isNotBlank()

    val isConnected: Boolean
        get() = effectiveServerToken.isNotBlank() && serverBaseUrl.isNotBlank()
}

data class PlexPinSession(
    val pinId: Long,
    val code: String,
    val authUrl: String,
    val expiresAtMs: Long
)

data class PlexServerConnection(
    val uri: String,
    val local: Boolean,
    val relay: Boolean
)

data class PlexServerResource(
    val name: String,
    val clientIdentifier: String,
    val accessToken: String,
    val owned: Boolean,
    val connections: List<PlexServerConnection>
)

data class PlexMusicSection(
    val key: String,
    val title: String
)

data class PlexTrackMetadata(
    val ratingKey: String,
    val metadataKey: String,
    val partKey: String,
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
    val container: String,
    val audioCodec: String,
    val bitrateKbps: Int?,
    val sampleRateHz: Int?,
    val thumbPath: String?,
    val albumThumbPath: String?,
    val userRating: Double?,
    val updatedAtSec: Long,
    val sectionTitle: String
) {
    val fileId: String
        get() = "plex:$ratingKey"

    val formatLabel: String
        get() = container.ifBlank { audioCodec }.ifBlank { "AUDIO" }.uppercase(Locale.US)

    val originalSpecLabel: String
        get() = buildString {
            append(formatLabel)
            if (bitrateKbps != null && bitrateKbps > 0) {
                append(" • ")
                append(bitrateKbps)
                append(" kbps")
            }
            if (sampleRateHz != null && sampleRateHz > 0) {
                val khz = sampleRateHz / 1000.0
                append(" • ")
                append(if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000} kHz" else String.format(Locale.US, "%.1f kHz", khz))
            }
        }
}

data class PlexOfflineTrackItem(
    val fileId: String,
    val title: String,
    val artist: String,
    val album: String,
    val formatLabel: String,
    val quality: com.example.data.local.PlexAudioQuality,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val artworkUrl: String?,
    val fileName: String,
    val isSharedStorage: Boolean = false,
    val storageLabel: String = "Saved in app"
) {
    val qualityLabel: String
        get() = quality.displayName

    val storageBadge: String
        get() = if (isSharedStorage) "Files on phone" else "Saved in app"
}

data class PlexOfflineAlbumGroup(
    val albumKey: String,
    val albumName: String,
    val artistName: String,
    val artworkUrl: String?,
    val tracks: List<PlexOfflineTrackItem>,
    val totalBytes: Long,
    val formatSummary: String,
    val allSharedStorage: Boolean,
    val allAppStorage: Boolean
) {
    val trackCount: Int
        get() = tracks.size

    val storageBadge: String
        get() = when {
            allSharedStorage -> "Files on phone"
            allAppStorage -> "Saved in app"
            else -> "In app & phone files"
        }

    val storageDetailLabel: String
        get() = when {
            allSharedStorage -> "Files on phone (Music/Gonk Music)"
            allAppStorage -> "Saved in app"
            else -> "Mixed: saved in app & files on phone"
        }
}

@Immutable
data class PlexUiState(
    val session: PlexSession = PlexSession(),
    val isServerReachable: Boolean = false,
    val showLoginSheet: Boolean = false,
    val isSigningIn: Boolean = false,
    val activePinCode: String? = null,
    val isFetchingServers: Boolean = false,
    val availableServers: List<PlexServerResource> = emptyList(),
    val isConnectingServer: Boolean = false,
    val isSyncingLibrary: Boolean = false,
    val syncProgressLabel: String? = null,
    val syncProcessed: Int = 0,
    val syncTotal: Int = 0,
    val downloadedTrackIds: Set<String> = emptySet(),
    val downloadingTrackIds: Set<String> = emptySet(),
    val downloadStatusLabel: String? = null,
    val downloadCompletedCount: Int = 0,
    val downloadTotalCount: Int = 0,
    val downloadCurrentTrackProgress: Float? = null,
    val downloadedBytes: Long = 0L,
    val offlineItems: List<PlexOfflineTrackItem> = emptyList(),
    val offlineAlbums: List<PlexOfflineAlbumGroup> = emptyList(),
    val streamCacheBytes: Long = 0L,
    val streamCacheFileCount: Int = 0,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val isBusy: Boolean
        get() = isSigningIn || isFetchingServers || isConnectingServer

    val isDownloading: Boolean
        get() = downloadingTrackIds.isNotEmpty() || !downloadStatusLabel.isNullOrBlank()

    /**
     * Normalized 0f..1f progress across the active single-track or multi-track download batch,
     * or `null` when total size is unknown (e.g. live transcoded stream for a single song).
     */
    val downloadOverallProgress: Float?
        get() = when {
            !isDownloading || downloadTotalCount <= 0 -> null
            downloadTotalCount == 1 -> downloadCurrentTrackProgress?.coerceIn(0f, 1f)
            else -> {
                val trackFraction = downloadCurrentTrackProgress?.coerceIn(0f, 1f) ?: 0f
                ((downloadCompletedCount.toFloat() + trackFraction) / downloadTotalCount.toFloat())
                    .coerceIn(0f, 1f)
            }
        }
}

