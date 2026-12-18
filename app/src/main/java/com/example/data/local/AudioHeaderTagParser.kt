package com.example.data.local

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

data class ScanProgressUpdate(
    val phaseLabel: String,
    val processed: Int = 0,
    val total: Int = 0,
    val isEnrichingHeaders: Boolean = false
)

data class ParsedAudioMetadata(
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val durationMs: Long? = null,
    val audioSpecLabel: String? = null,
    val embeddedArtworkBytes: ByteArray? = null,
    val needsTailBytes: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedAudioMetadata) return false
        return title == other.title &&
            artist == other.artist &&
            albumArtist == other.albumArtist &&
            album == other.album &&
            genre == other.genre &&
            year == other.year &&
            trackNumber == other.trackNumber &&
            durationMs == other.durationMs &&
            audioSpecLabel == other.audioSpecLabel &&
            needsTailBytes == other.needsTailBytes &&
            embeddedArtworkBytes.contentEquals(other.embeddedArtworkBytes)
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (albumArtist?.hashCode() ?: 0)
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (genre?.hashCode() ?: 0)
        result = 31 * result + (year ?: 0)
        result = 31 * result + (trackNumber ?: 0)
        result = 31 * result + (durationMs?.hashCode() ?: 0)
        result = 31 * result + (audioSpecLabel?.hashCode() ?: 0)
        result = 31 * result + needsTailBytes.hashCode()
        result = 31 * result + (embeddedArtworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class PathHeuristicMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val trackNumber: Int?,
    val year: Int?,
    val formatLabel: String,
    val audioSpecLabel: String
)

/**
 * Fast binary header parser for local audio files (FLAC, MP3/ID3v2, M4A/MP4, WAV, OGG/OPUS).
 * Extracts metadata tags, audio specs (bit depth, sample rate, bitrate), durations, and embedded
 * album artwork directly from file header bytes.
 */
object AudioHeaderTagParser {

    private val trackPrefixRegex = Regex("""^\s*(\d{1,3})\s*[-._)\]]\s*(.+)$""")
    private val yearInParensRegex = Regex("""[\[(]?((?:19|20)\d{2})[\])]?""")

    fun parseFromPathAndName(
        fileName: String,
        folderPath: String,
        mimeType: String,
        fileExtension: String?
    ): PathHeuristicMetadata {
        val ext = (fileExtension?.takeIf { it.isNotBlank() }
            ?: fileName.substringAfterLast('.', ""))
            .lowercase()

        val formatLabel = when {
            ext == "flac" || mimeType.contains("flac", ignoreCase = true) -> "FLAC"
            ext == "mp3" || mimeType.contains("mpeg", ignoreCase = true) -> "MP3"
            ext == "m4a" || ext == "mp4" || ext == "aac" || mimeType.contains("mp4", ignoreCase = true) -> "M4A"
            ext == "wav" || mimeType.contains("wav", ignoreCase = true) -> "WAV"
            ext == "opus" || mimeType.contains("opus", ignoreCase = true) -> "OPUS"
            ext == "ogg" || mimeType.contains("ogg", ignoreCase = true) -> "OGG"
            else -> ext.uppercase().ifBlank { "AUDIO" }
        }

        val baseName = fileName.substringBeforeLast('.').replace('_', ' ').trim()
        var trackNumber: Int? = null
        var cleanedName = baseName

        val prefixMatch = trackPrefixRegex.matchEntire(baseName)
        if (prefixMatch != null) {
            trackNumber = prefixMatch.groupValues[1].toIntOrNull()
            cleanedName = prefixMatch.groupValues[2].trim()
        }

        val segments = folderPath.split("/")
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    !it.equals("Device", ignoreCase = true) &&
                    !it.equals("Internal Storage", ignoreCase = true)
            }

        var inferredAlbum = "Unknown Album"
        var inferredArtist = "Unknown Artist"
        var inferredYear: Int? = null

        // Only infer Artist from structured folder hierarchies (.../Artist/Album/track),
        // never by blindly splitting hyphens in song filenames (which pollutes the Artists tab with songs).
        if (segments.size >= 2) {
            val rawAlbum = segments.last()
            inferredYear = yearInParensRegex.find(rawAlbum)?.groupValues?.getOrNull(1)?.toIntOrNull()
            inferredAlbum = rawAlbum
                .replace(Regex("""^\s*[\[(]?(?:19|20)\d{2}[\])]?\s*[-–]?\s*"""), "")
                .replace(Regex("""\s*[\[(](?:19|20)\d{2}[\])]\s*$"""), "")
                .trim()
                .ifBlank { rawAlbum }
            val parentCandidate = segments[segments.size - 2]
            if (!isGenericMusicFolder(parentCandidate)) {
                inferredArtist = parentCandidate
            }
        } else if (segments.size == 1 && !isGenericMusicFolder(segments.first())) {
            inferredAlbum = segments.first()
        }

        val inferredTitle = cleanedName.ifBlank { fileName }

        return PathHeuristicMetadata(
            title = inferredTitle,
            artist = inferredArtist,
            album = inferredAlbum,
            trackNumber = trackNumber,
            year = inferredYear,
            formatLabel = formatLabel,
            audioSpecLabel = formatLabel
        )
    }

    fun isGenericMusicFolder(name: String): Boolean {
        val lower = name.trim().lowercase()
        return lower in setOf(
            "music", "my music", "audio", "songs", "tracks", "downloads",
            "media", "library", "flac", "mp3", "albums", "playlists", "local audio"
        )
    }

    fun parseHeaderBytes(
        bytes: ByteArray,
        formatLabel: String,
        totalFileSize: Long
    ): ParsedAudioMetadata {
        if (bytes.size < 16) return ParsedAudioMetadata()
        return when {
            startsWithAscii(bytes, 0, "fLaC") -> parseFlac(bytes)
            startsWithAscii(bytes, 0, "ID3") -> parseId3v2(bytes, totalFileSize)
            bytes.size >= 12 && startsWithAscii(bytes, 4, "ftyp") -> parseMp4Atoms(bytes, isTailChunk = false)
            startsWithAscii(bytes, 0, "RIFF") && bytes.size >= 12 && startsWithAscii(bytes, 8, "WAVE") -> parseWav(bytes)
            startsWithAscii(bytes, 0, "OggS") -> parseOgg(bytes)
            formatLabel == "M4A" -> parseMp4Atoms(bytes, isTailChunk = false)
            else -> ParsedAudioMetadata()
        }
    }

    fun parseTailBytes(bytes: ByteArray, formatLabel: String): ParsedAudioMetadata {
        if (bytes.size < 16) return ParsedAudioMetadata()
        if (formatLabel == "M4A" || containsAscii(bytes, "moov") || containsAscii(bytes, "ilst")) {
            return parseMp4Atoms(bytes, isTailChunk = true)
        }
        return ParsedAudioMetadata()
    }

    private fun parseFlac(data: ByteArray): ParsedAudioMetadata {
        var pos = 4
        var durationMs: Long? = null
        var bitsPerSample: Int? = null
        var sampleRate: Int? = null
        var embeddedArt: ByteArray? = null
        val tags = mutableMapOf<String, String>()

        while (pos + 4 <= data.size) {
            val header = data[pos].toInt() and 0xFF
            val isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            pos += 4

            if (length < 0 || pos + length > data.size) {
                if (blockType == 4 && pos + 8 <= data.size) {
                    parseVorbisCommentBlock(data, pos, data.size - pos, tags)
                }
                break
            }

            when (blockType) {
                0 -> if (length >= 18) { // STREAMINFO
                    val b10 = data[pos + 10].toInt() and 0xFF
                    val b11 = data[pos + 11].toInt() and 0xFF
                    val b12 = data[pos + 12].toInt() and 0xFF
                    val b13 = data[pos + 13].toInt() and 0xFF
                    val b14 = data[pos + 14].toInt() and 0xFF
                    val b15 = data[pos + 15].toInt() and 0xFF
                    val b16 = data[pos + 16].toInt() and 0xFF
                    val b17 = data[pos + 17].toInt() and 0xFF

                    sampleRate = (b10 shl 12) or (b11 shl 4) or (b12 ushr 4)
                    bitsPerSample = (((b12 and 0x01) shl 4) or (b13 ushr 4)) + 1
                    val totalSamples = ((b13.toLong() and 0x0FL) shl 32) or
                        ((b14.toLong() and 0xFFL) shl 24) or
                        ((b15.toLong() and 0xFFL) shl 16) or
                        ((b16.toLong() and 0xFFL) shl 8) or
                        (b17.toLong() and 0xFFL)
                    if (sampleRate > 0 && totalSamples > 0) {
                        durationMs = (totalSamples * 1000L) / sampleRate
                    }
                }
                4 -> parseVorbisCommentBlock(data, pos, length, tags)
                6 -> if (embeddedArt == null) {
                    embeddedArt = parseFlacPictureBlock(data, pos, length)
                }
            }

            pos += length
            if (isLast) break
        }

        val spec = buildString {
            append("FLAC")
            if (bitsPerSample != null && bitsPerSample > 0) {
                append(" • ${bitsPerSample}-bit")
            } else if (sampleRate != null && sampleRate > 0) {
                append(" • ${sampleRate / 1000} kHz")
            }
        }

        return ParsedAudioMetadata(
            title = tags["TITLE"],
            artist = tags["ARTIST"],
            albumArtist = tags["ALBUMARTIST"] ?: tags["ALBUM ARTIST"],
            album = tags["ALBUM"],
            genre = tags["GENRE"],
            year = parseYear(tags["DATE"] ?: tags["YEAR"]),
            trackNumber = parseTrackNumber(tags["TRACKNUMBER"]),
            durationMs = durationMs,
            audioSpecLabel = spec,
            embeddedArtworkBytes = embeddedArt
        )
    }

    private fun parseFlacPictureBlock(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val end = minOf(data.size, offset + length)
        var p = offset
        if (p + 8 > end) return null
        p += 4 // picture type
        val mimeLen = bigEndianInt(data, p)
        p += 4
        if (mimeLen < 0 || p + mimeLen + 4 > end) return null
        p += mimeLen
        val descLen = bigEndianInt(data, p)
        p += 4
        if (descLen < 0 || p + descLen + 20 > end) return null
        p += descLen + 16 // skip width, height, color depth, indexed colors
        val picLen = bigEndianInt(data, p)
        p += 4
        if (picLen <= 0 || p + picLen > end) return null
        return data.copyOfRange(p, p + picLen)
    }

    private fun parseVorbisCommentBlock(
        data: ByteArray,
        offset: Int,
        length: Int,
        out: MutableMap<String, String>
    ) {
        val end = minOf(data.size, offset + length)
        if (offset + 8 > end) return
        val bb = ByteBuffer.wrap(data, offset, end - offset).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = bb.int
        if (vendorLen < 0 || bb.remaining() < vendorLen + 4) return
        bb.position(bb.position() + vendorLen)
        val count = bb.int
        if (count < 0 || count > 2000) return

        for (i in 0 until count) {
            if (bb.remaining() < 4) break
            val commentLen = bb.int
            if (commentLen < 0 || bb.remaining() < commentLen) break
            val commentBytes = ByteArray(commentLen)
            bb.get(commentBytes)
            val entry = String(commentBytes, StandardCharsets.UTF_8)
            val eqIdx = entry.indexOf('=')
            if (eqIdx > 0) {
                val key = entry.substring(0, eqIdx).uppercase()
                val value = entry.substring(eqIdx + 1).trim()
                if (value.isNotEmpty() && !out.containsKey(key)) {
                    out[key] = value
                }
            }
        }
    }

    private fun parseId3v2(data: ByteArray, totalFileSize: Long): ParsedAudioMetadata {
        if (data.size < 10) return ParsedAudioMetadata()
        val majorVersion = data[3].toInt() and 0xFF
        val flags = data[5].toInt() and 0xFF
        val tagSize = syncSafeToInt(data, 6)
        val tagEnd = minOf(data.size, 10 + tagSize)
        var pos = 10

        // Skip extended header if present
        if ((flags and 0x40) != 0 && pos + 4 <= tagEnd) {
            val extSize = if (majorVersion == 4) syncSafeToInt(data, pos) else bigEndianInt(data, pos)
            pos += if (majorVersion == 4) extSize else (extSize + 4)
        }

        val frames = mutableMapOf<String, String>()
        var embeddedArt: ByteArray? = null

        if (majorVersion == 3 || majorVersion == 4) {
            while (pos + 10 <= tagEnd) {
                val frameId = String(data, pos, 4, StandardCharsets.ISO_8859_1)
                if (frameId[0] == '\u0000') break
                val frameSize = if (majorVersion == 4) {
                    syncSafeToInt(data, pos + 4)
                } else {
                    bigEndianInt(data, pos + 4)
                }
                pos += 10
                if (frameSize <= 0) break
                if (pos + frameSize > data.size) break

                if (frameId.startsWith("T") && frameId != "TXXX") {
                    val text = decodeId3Text(data, pos, frameSize)
                    if (text.isNotBlank()) {
                        frames[frameId] = text
                    }
                } else if (frameId == "APIC" && embeddedArt == null) {
                    embeddedArt = parseId3ApicFrame(data, pos, frameSize)
                }
                pos += frameSize
            }
        } else if (majorVersion == 2) {
            while (pos + 6 <= tagEnd) {
                val frameId = String(data, pos, 3, StandardCharsets.ISO_8859_1)
                if (frameId[0] == '\u0000') break
                val frameSize = ((data[pos + 3].toInt() and 0xFF) shl 16) or
                    ((data[pos + 4].toInt() and 0xFF) shl 8) or
                    (data[pos + 5].toInt() and 0xFF)
                pos += 6
                if (frameSize <= 0 || pos + frameSize > data.size) break
                if (frameId.startsWith("T") && frameId != "TXX") {
                    val text = decodeId3Text(data, pos, frameSize)
                    if (text.isNotBlank()) {
                        frames[frameId] = text
                    }
                }
                pos += frameSize
            }
        }

        var durationMs = (frames["TLEN"] ?: frames["TLE"])?.toLongOrNull()
        var bitrateKbps: Int? = null

        val audioStart = 10 + tagSize
        if (audioStart + 4 <= data.size) {
            bitrateKbps = findMpegBitrateKbps(data, audioStart)
            if (durationMs == null && bitrateKbps != null && bitrateKbps > 0 && totalFileSize > audioStart) {
                val audioBytes = totalFileSize - audioStart
                durationMs = (audioBytes * 8L) / bitrateKbps
            }
        }

        val spec = if (bitrateKbps != null && bitrateKbps > 0) {
            "MP3 • $bitrateKbps kbps"
        } else {
            "MP3"
        }

        return ParsedAudioMetadata(
            title = frames["TIT2"] ?: frames["TT2"],
            artist = frames["TPE1"] ?: frames["TP1"],
            albumArtist = frames["TPE2"] ?: frames["TP2"],
            album = frames["TALB"] ?: frames["TAL"],
            genre = cleanId3Genre(frames["TCON"] ?: frames["TCO"]),
            year = parseYear(frames["TDRC"] ?: frames["TYER"] ?: frames["TYE"]),
            trackNumber = parseTrackNumber(frames["TRCK"] ?: frames["TRK"]),
            durationMs = durationMs,
            audioSpecLabel = spec,
            embeddedArtworkBytes = embeddedArt
        )
    }

    private fun parseId3ApicFrame(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val end = minOf(data.size, offset + length)
        if (offset + 4 >= end) return null
        val encoding = data[offset].toInt() and 0xFF
        var p = offset + 1
        while (p < end && data[p].toInt() != 0) p++
        if (p + 2 >= end) return null
        p += 1
        p += 1
        if (encoding == 1 || encoding == 2) {
            while (p + 1 < end && !(data[p].toInt() == 0 && data[p + 1].toInt() == 0)) {
                p += 2
            }
            p += 2
        } else {
            while (p < end && data[p].toInt() != 0) p++
            p += 1
        }
        if (p >= end) return null
        return data.copyOfRange(p, end)
    }

    private fun decodeId3Text(data: ByteArray, offset: Int, length: Int): String {
        if (length <= 1) return ""
        val encoding = data[offset].toInt() and 0xFF
        val contentStart = offset + 1
        val contentLen = length - 1
        val charset: Charset = when (encoding) {
            0 -> StandardCharsets.ISO_8859_1
            1 -> StandardCharsets.UTF_16
            2 -> StandardCharsets.UTF_16BE
            3 -> StandardCharsets.UTF_8
            else -> StandardCharsets.UTF_8
        }
        return String(data, contentStart, contentLen, charset)
            .replace("\u0000", "")
            .trim()
    }

    fun cleanId3Genre(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.replace(Regex("""^\(\d+\)\s*"""), "").trim()
        return cleaned.ifBlank { null }
    }

    private fun findMpegBitrateKbps(data: ByteArray, startOffset: Int): Int? {
        val v1Layer3Bitrates = intArrayOf(
            0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
        )
        val searchLimit = minOf(data.size - 4, startOffset + 4096)
        for (i in startOffset until searchLimit) {
            val b0 = data[i].toInt() and 0xFF
            val b1 = data[i + 1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                val versionBits = (b1 ushr 3) and 0x03
                val layerBits = (b1 ushr 1) and 0x03
                val b2 = data[i + 2].toInt() and 0xFF
                val bitrateIdx = (b2 ushr 4) and 0x0F
                if (versionBits == 3 && layerBits == 1 && bitrateIdx in 1..14) {
                    return v1Layer3Bitrates[bitrateIdx]
                }
            }
        }
        return null
    }

    private fun parseMp4Atoms(data: ByteArray, isTailChunk: Boolean): ParsedAudioMetadata {
        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var genre: String? = null
        var year: Int? = null
        var trackNumber: Int? = null
        var durationMs: Long? = null
        var embeddedArt: ByteArray? = null
        var foundMoov = false

        val mvhdIdx = indexOfAscii(data, "mvhd")
        if (mvhdIdx >= 4 && mvhdIdx + 24 < data.size) {
            foundMoov = true
            val version = data[mvhdIdx + 4].toInt() and 0xFF
            if (version == 0 && mvhdIdx + 24 <= data.size) {
                val timescale = bigEndianInt(data, mvhdIdx + 16).toLong() and 0xFFFFFFFFL
                val duration = bigEndianInt(data, mvhdIdx + 20).toLong() and 0xFFFFFFFFL
                if (timescale > 0 && duration > 0) {
                    durationMs = (duration * 1000L) / timescale
                }
            } else if (version == 1 && mvhdIdx + 36 <= data.size) {
                val timescale = bigEndianInt(data, mvhdIdx + 24).toLong() and 0xFFFFFFFFL
                val bb = ByteBuffer.wrap(data, mvhdIdx + 28, 8).order(ByteOrder.BIG_ENDIAN)
                val duration = bb.long
                if (timescale > 0 && duration > 0) {
                    durationMs = (duration * 1000L) / timescale
                }
            }
        }

        val ilstIdx = indexOfAscii(data, "ilst")
        if (ilstIdx >= 4) {
            foundMoov = true
            val ilstSize = bigEndianInt(data, ilstIdx - 4)
            val ilstEnd = minOf(data.size, ilstIdx - 4 + maxOf(ilstSize, 0))
            var pos = ilstIdx + 4
            while (pos + 8 <= ilstEnd) {
                val atomSize = bigEndianInt(data, pos)
                if (atomSize < 8 || pos + atomSize > data.size) break
                val atomType = byteArrayOf(data[pos + 4], data[pos + 5], data[pos + 6], data[pos + 7])
                val dataAtomPos = findChildDataAtom(data, pos + 8, pos + atomSize)
                if (dataAtomPos != -1 && dataAtomPos + 16 <= pos + atomSize) {
                    val dataSize = bigEndianInt(data, dataAtomPos)
                    val payloadStart = dataAtomPos + 16
                    val payloadLen = minOf(dataSize - 16, pos + atomSize - payloadStart)
                    if (payloadLen > 0) {
                        val key = String(atomType, StandardCharsets.ISO_8859_1)
                        when (key) {
                            "\u00A9nam" -> title = String(data, payloadStart, payloadLen, StandardCharsets.UTF_8).trim()
                            "\u00A9ART" -> artist = String(data, payloadStart, payloadLen, StandardCharsets.UTF_8).trim()
                            "aART" -> albumArtist = String(data, payloadStart, payloadLen, StandardCharsets.UTF_8).trim()
                            "\u00A9alb" -> album = String(data, payloadStart, payloadLen, StandardCharsets.UTF_8).trim()
                            "\u00A9gen" -> genre = String(data, payloadStart, payloadLen, StandardCharsets.UTF_8).trim()
                            "\u00A9day" -> year = parseYear(String(data, payloadStart, payloadLen, StandardCharsets.UTF_8))
                            "trkn" -> if (payloadLen >= 4) {
                                trackNumber = ((data[payloadStart + 2].toInt() and 0xFF) shl 8) or
                                    (data[payloadStart + 3].toInt() and 0xFF)
                            }
                            "covr" -> if (embeddedArt == null) {
                                embeddedArt = data.copyOfRange(payloadStart, payloadStart + payloadLen)
                            }
                        }
                    }
                }
                pos += atomSize
            }
        }

        val codec = when {
            containsAscii(data, "alac") -> "M4A • ALAC"
            else -> "M4A • AAC"
        }

        return ParsedAudioMetadata(
            title = title?.takeIf { it.isNotBlank() },
            artist = artist?.takeIf { it.isNotBlank() },
            albumArtist = albumArtist?.takeIf { it.isNotBlank() },
            album = album?.takeIf { it.isNotBlank() },
            genre = genre?.takeIf { it.isNotBlank() },
            year = year,
            trackNumber = trackNumber?.takeIf { it > 0 },
            durationMs = durationMs,
            audioSpecLabel = codec,
            embeddedArtworkBytes = embeddedArt,
            needsTailBytes = !isTailChunk && !foundMoov
        )
    }

    private fun findChildDataAtom(data: ByteArray, start: Int, end: Int): Int {
        var pos = start
        while (pos + 8 <= end) {
            val size = bigEndianInt(data, pos)
            if (size < 8) return -1
            if (startsWithAscii(data, pos + 4, "data")) return pos
            pos += size
        }
        return -1
    }

    private fun parseWav(data: ByteArray): ParsedAudioMetadata {
        var pos = 12
        var byteRate = 0
        var bitsPerSample = 0
        var dataChunkSize = 0L
        while (pos + 8 <= data.size) {
            val chunkId = String(data, pos, 4, StandardCharsets.ISO_8859_1)
            val chunkSize = littleEndianInt(data, pos + 4)
            pos += 8
            if (chunkId == "fmt " && pos + 16 <= data.size) {
                byteRate = littleEndianInt(data, pos + 8)
                bitsPerSample = ((data[pos + 15].toInt() and 0xFF) shl 8) or (data[pos + 14].toInt() and 0xFF)
            } else if (chunkId == "data") {
                dataChunkSize = chunkSize.toLong() and 0xFFFFFFFFL
                break
            }
            if (chunkSize < 0) break
            pos += chunkSize + (chunkSize and 1)
        }
        val durationMs = if (byteRate > 0 && dataChunkSize > 0) (dataChunkSize * 1000L) / byteRate else null
        val spec = if (bitsPerSample > 0) "WAV • ${bitsPerSample}-bit" else "WAV"
        return ParsedAudioMetadata(durationMs = durationMs, audioSpecLabel = spec)
    }

    private fun parseOgg(data: ByteArray): ParsedAudioMetadata {
        val tags = mutableMapOf<String, String>()
        val opusIdx = indexOfAscii(data, "OpusTags")
        val vorbisIdx = indexOfBytes(
            data,
            byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte())
        )
        val spec = when {
            opusIdx >= 0 -> {
                parseVorbisCommentBlock(data, opusIdx + 8, data.size - (opusIdx + 8), tags)
                "OPUS"
            }
            vorbisIdx >= 0 -> {
                parseVorbisCommentBlock(data, vorbisIdx + 7, data.size - (vorbisIdx + 7), tags)
                "OGG • Vorbis"
            }
            else -> "OGG"
        }
        return ParsedAudioMetadata(
            title = tags["TITLE"],
            artist = tags["ARTIST"],
            albumArtist = tags["ALBUMARTIST"],
            album = tags["ALBUM"],
            genre = tags["GENRE"],
            year = parseYear(tags["DATE"] ?: tags["YEAR"]),
            trackNumber = parseTrackNumber(tags["TRACKNUMBER"]),
            audioSpecLabel = spec
        )
    }

    fun parseYear(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return Regex("""(19|20)\d{2}""").find(raw)?.value?.toIntOrNull()
    }

    fun parseTrackNumber(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return raw.substringBefore('/').trim().toIntOrNull()?.takeIf { it > 0 }
    }

    private fun syncSafeToInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun littleEndianInt(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun startsWithAscii(data: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > data.size) return false
        for (i in text.indices) {
            if (data[offset + i].toInt().toChar() != text[i]) return false
        }
        return true
    }

    private fun containsAscii(data: ByteArray, text: String): Boolean = indexOfAscii(data, text) >= 0

    private fun indexOfAscii(data: ByteArray, text: String): Int {
        val needle = text.toByteArray(StandardCharsets.ISO_8859_1)
        return indexOfBytes(data, needle)
    }

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray): Int {
        if (needle.isEmpty() || haystack.size < needle.size) return -1
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }
}
