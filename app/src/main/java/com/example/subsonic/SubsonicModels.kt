package com.example.subsonic

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class SubsonicAudioQuality(
    val displayName: String,
    val bitrateKbps: Int?,
    val bitrateLabel: String,
    val description: String
) {
    ORIGINAL("Original", null, "Direct", "Streams the untouched file from your Subsonic / Navidrome server"),
    HIGH_320("320 kbps", 320, "320 kbps", "High-bitrate transcoded MP3 stream"),
    MEDIUM_256("256 kbps", 256, "256 kbps", "Balanced quality for mobile listening"),
    STANDARD_192("192 kbps", 192, "192 kbps", "Good quality with moderate bandwidth"),
    DATA_SAVER_128("128 kbps", 128, "128 kbps", "Lower bandwidth for slower connections");

    fun next(): SubsonicAudioQuality = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): SubsonicAudioQuality =
            entries.firstOrNull { it.name == name } ?: ORIGINAL
    }
}

@Immutable
data class SubsonicSession(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val serverType: String = "",
    val serverVersion: String = "",
    val openSubsonic: Boolean = false
) {
    val isConnected: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    val displayServerName: String
        get() {
            val host = serverUrl
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
            val kind = serverType.takeIf { it.isNotBlank() }
                ?.replaceFirstChar { it.uppercase() }
                ?: "Subsonic"
            return if (host.isNotBlank()) "$kind ($host)" else kind
        }
}

@Serializable
data class SubsonicTrackMetadata(
    val songId: String,
    val albumId: String = "",
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val genre: String = "Unknown Genre",
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val suffix: String = "mp3",
    val contentType: String = "audio/mpeg",
    val bitRateKbps: Int? = null,
    val bitDepth: Int? = null,
    val samplingRateHz: Int? = null,
    val coverArtId: String? = null,
    val isStarred: Boolean = false
) {
    val fileId: String
        get() = "subsonic:song:$songId"

    val formatLabel: String
        get() = suffix.uppercase().ifBlank { "AUDIO" }

    val originalSpecLabel: String
        get() = buildString {
            append(formatLabel)
            when {
                bitDepth != null && bitDepth > 0 && samplingRateHz != null && samplingRateHz > 0 ->
                    append(" • $bitDepth-bit/${samplingRateHz / 1000} kHz")
                bitRateKbps != null && bitRateKbps > 0 ->
                    append(" • $bitRateKbps kbps")
            }
        }
}

@Immutable
data class SubsonicUiState(
    val session: SubsonicSession = SubsonicSession(),
    val showLoginSheet: Boolean = false,
    val isConnecting: Boolean = false,
    val isSyncingLibrary: Boolean = false,
    val syncProgressLabel: String = "",
    val syncProcessed: Int = 0,
    val syncTotal: Int = 0,
    val trackCount: Int = 0,
    val albumCount: Int = 0,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)
