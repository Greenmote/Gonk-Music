package com.example.lyrics

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class LyricLine(
    val timestampMs: Long?,
    val text: String
)

enum class LyricsSource(val badgeLabel: String) {
    EMBEDDED("Embedded"),
    SUBSONIC("Subsonic"),
    LRCLIB("Online"),
    NONE("")
}

@Immutable
data class TrackLyrics(
    val trackFileId: String,
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val source: LyricsSource,
    val plainText: String = ""
) {
    fun activeLineIndex(positionMs: Long): Int {
        if (!isSynced || lines.isEmpty()) return -1
        val targetMs = positionMs + 160L
        var low = 0
        var high = lines.lastIndex
        var best = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val ts = lines[mid].timestampMs ?: Long.MAX_VALUE
            if (ts <= targetMs) {
                best = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return best
    }
}

@Immutable
data class LyricsUiState(
    val trackFileId: String? = null,
    val isLoading: Boolean = false,
    val lyrics: TrackLyrics? = null,
    val errorMessage: String? = null
)

object LrcParser {

    private val lineTimestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val inlineWordTimestampRegex = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")
    private val metadataTagRegex = Regex("""^\[(?:ar|ti|al|au|by|length|offset|re|ve|tool|id):.*]$""", RegexOption.IGNORE_CASE)
    private val leadingVoiceTagRegex = Regex(
        """^(?:[\[(<{]\s*(?:v\d+|bg|voice\s*\d+|male|female|duet)\s*[\])>}]\s*[:：\-]?\s*|(?:v\d+|bg|voice\s*\d+)\s*[:：\-]\s*|v\d+\s+(?=\S))""",
        RegexOption.IGNORE_CASE
    )
    private val standaloneVoiceTagRegex = Regex(
        """^[\[(<{]?\s*(?:v\d+|bg|voice\s*\d+)\s*[\])>}]?\s*[:：\-]?$""",
        RegexOption.IGNORE_CASE
    )
    private val inlineVoiceTagRegex = Regex(
        """(?:^|\s)[\[(<{]?(?:v\d+|bg)\s*[:：]\s*""",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeLyricLineText(raw: String): String {
        var cleaned = raw
            .replace(inlineWordTimestampRegex, "")
            .trim()
        // Strip repeated leading voice/speaker markers such as "v1:", "v1 ", "[v1]", "v2:", "bg:"
        var previous: String
        do {
            previous = cleaned
            cleaned = leadingVoiceTagRegex.replace(cleaned, "").trimStart()
        } while (cleaned != previous && cleaned.isNotEmpty())

        if (standaloneVoiceTagRegex.matches(cleaned)) {
            return ""
        }
        // Also clean any mid-line Apple/TTML voice tag like "v2:" or "bg:" if present
        cleaned = inlineVoiceTagRegex.replace(cleaned, " ").trim()
        return cleaned
    }

    fun parse(
        trackFileId: String,
        rawText: String,
        source: LyricsSource
    ): TrackLyrics? {
        val normalized = rawText.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isBlank()) return null

        val syncedEntries = mutableListOf<LyricLine>()
        val rawLines = normalized.lines()

        for (rawLine in rawLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || metadataTagRegex.matches(trimmed)) continue

            val matches = lineTimestampRegex.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricBody = sanitizeLyricLineText(
                    trimmed.replace(lineTimestampRegex, "")
                )
                for (match in matches) {
                    val minutes = match.groupValues[1].toLongOrNull() ?: continue
                    val seconds = match.groupValues[2].toLongOrNull() ?: continue
                    val fracRaw = match.groupValues[3]
                    val millis = when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                    val tsMs = minutes * 60_000L + seconds * 1_000L + millis
                    syncedEntries.add(
                        LyricLine(
                            timestampMs = tsMs,
                            text = lyricBody.ifBlank { "♪" }
                        )
                    )
                }
            }
        }

        if (syncedEntries.isNotEmpty()) {
            val sorted = syncedEntries
                .sortedBy { it.timestampMs ?: 0L }
                .dropLastWhile { it.text == "♪" }
            if (sorted.isNotEmpty()) {
                return TrackLyrics(
                    trackFileId = trackFileId,
                    lines = sorted,
                    isSynced = true,
                    source = source,
                    plainText = sorted.joinToString("\n") { it.text }
                )
            }
        }

        val plainLines = rawLines
            .filterNot { metadataTagRegex.matches(it.trim()) }
            .map { sanitizeLyricLineText(it) }
            .dropWhile { it.isEmpty() }
            .dropLastWhile { it.isEmpty() }
            .map { LyricLine(timestampMs = null, text = it) }

        val nonEmptyCount = plainLines.count { it.text.isNotBlank() }
        if (nonEmptyCount == 0) return null

        return TrackLyrics(
            trackFileId = trackFileId,
            lines = plainLines,
            isSynced = false,
            source = source,
            plainText = plainLines.joinToString("\n") { it.text }
        )
    }

    fun formatTimestamp(timestampMs: Long): String {
        val totalSec = (timestampMs.coerceAtLeast(0L)) / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val centis = (timestampMs.coerceAtLeast(0L) % 1000L) / 10L
        return String.format(Locale.US, "[%02d:%02d.%02d]", mins, secs, centis)
    }
}
