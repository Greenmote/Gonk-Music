package com.example.plex

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/**
 * Metadata payload to embed into a transcoded MP3 file as an ID3v2.3 tag header.
 */
data class Mp3TagMetadata(
    val title: String = "",
    val artist: String = "",
    val albumArtist: String = "",
    val album: String = "",
    val genre: String = "",
    val year: Int? = null,
    val trackNumber: Int? = null,
    val totalTracks: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long? = null,
    val artworkBytes: ByteArray? = null,
    val artworkMimeType: String = "image/jpeg"
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Mp3TagMetadata) return false
        return title == other.title &&
            artist == other.artist &&
            albumArtist == other.albumArtist &&
            album == other.album &&
            genre == other.genre &&
            year == other.year &&
            trackNumber == other.trackNumber &&
            totalTracks == other.totalTracks &&
            discNumber == other.discNumber &&
            durationMs == other.durationMs &&
            artworkMimeType == other.artworkMimeType &&
            artworkBytes.contentEquals(other.artworkBytes)
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + artist.hashCode()
        result = 31 * result + albumArtist.hashCode()
        result = 31 * result + album.hashCode()
        result = 31 * result + genre.hashCode()
        result = 31 * result + (year ?: 0)
        result = 31 * result + (trackNumber ?: 0)
        result = 31 * result + (totalTracks ?: 0)
        result = 31 * result + (discNumber ?: 0)
        result = 31 * result + (durationMs?.hashCode() ?: 0)
        result = 31 * result + artworkMimeType.hashCode()
        result = 31 * result + (artworkBytes?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * Spec-compliant ID3v2.3 binary tag writer for transcoded MP3 files.
 *
 * Plex Universal Transcoder strips original tags and cover art when downsampling to MP3.
 * This writer strips any partial/empty leading ID3v2 header emitted by the transcoder and
 * prepends a complete ID3v2.3 tag block containing text frames (`TIT2`, `TPE1`, `TPE2`, `TALB`,
 * `TCON`, `TYER`, `TRCK`, `TPOS`, `TLEN`) plus embedded front-cover artwork (`APIC`) for full
 * compatibility with Android MediaStore, MediaMetadataRetriever, ExoPlayer, Windows, macOS,
 * and third-party music players.
 */
object Mp3Id3TagWriter {

    private const val ID3_HEADER_SIZE = 10
    private const val STREAM_BUFFER_SIZE = 16 * 1024
    private const val MAX_ARTWORK_BYTES = 5 * 1024 * 1024

    /**
     * Rewrites [mp3File] in-place (via an atomic sibling temp file) with a full ID3v2.3 tag
     * header built from [metadata], preserving the underlying MPEG audio stream intact.
     */
    fun writeTags(mp3File: File, metadata: Mp3TagMetadata): Boolean {
        if (!mp3File.exists() || !mp3File.isFile || mp3File.length() <= 0L) return false
        val tagBytes = buildId3v23TagBytes(metadata)
        if (tagBytes.isEmpty()) return false

        val parentDir = mp3File.parentFile ?: return false
        val audioPayloadOffset = findAudioPayloadOffset(mp3File)
        val taggedTemp = File(parentDir, "${mp3File.name}.id3tmp")

        try {
            FileOutputStream(taggedTemp).use { out ->
                out.write(tagBytes)
                FileInputStream(mp3File).use { input ->
                    skipFully(input, audioPayloadOffset)
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.flush()
            }

            if (taggedTemp.length() <= tagBytes.size.toLong()) {
                taggedTemp.delete()
                return false
            }

            if (mp3File.delete() && taggedTemp.renameTo(mp3File)) {
                return true
            }
            // Fallback if rename across file handle failed
            taggedTemp.copyTo(mp3File, overwrite = true)
            taggedTemp.delete()
            return true
        } catch (_: Throwable) {
            runCatching { taggedTemp.delete() }
            return false
        }
    }

    /**
     * Builds a complete ID3v2.3 header + frame payload byte array for [metadata].
     * Text frames are written before `APIC` so lightweight header scanners always see text first.
     */
    fun buildId3v23TagBytes(metadata: Mp3TagMetadata): ByteArray {
        val framesOut = ByteArrayOutputStream(1024)

        val title = metadata.title.trim()
        if (title.isNotEmpty()) {
            writeTextFrame(framesOut, "TIT2", title)
        }

        val artist = metadata.artist.trim()
        if (artist.isNotEmpty()) {
            writeTextFrame(framesOut, "TPE1", artist)
        }

        val albumArtist = metadata.albumArtist.trim().ifEmpty { artist }
        if (albumArtist.isNotEmpty()) {
            writeTextFrame(framesOut, "TPE2", albumArtist)
        }

        val album = metadata.album.trim()
        if (album.isNotEmpty()) {
            writeTextFrame(framesOut, "TALB", album)
        }

        val genre = metadata.genre.trim()
        if (genre.isNotEmpty()) {
            writeTextFrame(framesOut, "TCON", genre)
        }

        val year = metadata.year?.takeIf { it in 1000..9999 }
        if (year != null) {
            writeTextFrame(framesOut, "TYER", year.toString(), forceAscii = true)
        }

        val trackNumber = metadata.trackNumber?.takeIf { it > 0 }
        if (trackNumber != null) {
            val total = metadata.totalTracks?.takeIf { it >= trackNumber }
            val trackValue = if (total != null) "$trackNumber/$total" else trackNumber.toString()
            writeTextFrame(framesOut, "TRCK", trackValue, forceAscii = true)
        }

        val discNumber = metadata.discNumber?.takeIf { it > 0 }
        if (discNumber != null) {
            writeTextFrame(framesOut, "TPOS", discNumber.toString(), forceAscii = true)
        }

        val durationMs = metadata.durationMs?.takeIf { it > 0L }
        if (durationMs != null) {
            writeTextFrame(framesOut, "TLEN", durationMs.toString(), forceAscii = true)
        }

        val artwork = metadata.artworkBytes
        if (artwork != null && artwork.size in 16..MAX_ARTWORK_BYTES) {
            val mime = metadata.artworkMimeType.trim().ifBlank { "image/jpeg" }
            writeApicFrame(framesOut, mime, artwork)
        }

        val framesPayload = framesOut.toByteArray()
        if (framesPayload.isEmpty()) return ByteArray(0)

        val totalSize = framesPayload.size
        // ID3v2 header size field is a 28-bit synchsafe integer (max 256 MiB)
        if (totalSize > 0x0FFFFFFF) return ByteArray(0)

        val result = ByteArray(ID3_HEADER_SIZE + totalSize)
        result[0] = 'I'.code.toByte()
        result[1] = 'D'.code.toByte()
        result[2] = '3'.code.toByte()
        result[3] = 0x03 // ID3v2.3
        result[4] = 0x00 // revision 0
        result[5] = 0x00 // flags
        result[6] = ((totalSize ushr 21) and 0x7F).toByte()
        result[7] = ((totalSize ushr 14) and 0x7F).toByte()
        result[8] = ((totalSize ushr 7) and 0x7F).toByte()
        result[9] = (totalSize and 0x7F).toByte()
        System.arraycopy(framesPayload, 0, result, ID3_HEADER_SIZE, totalSize)
        return result
    }

    /**
     * Detects JPEG/PNG magic bytes directly or transcodes other image formats (e.g., WebP)
     * into standard JPEG so all MP3 players and OSes display embedded cover art reliably.
     */
    fun normalizeArtworkForApic(rawBytes: ByteArray): Pair<ByteArray, String>? {
        if (rawBytes.size < 16 || rawBytes.size > MAX_ARTWORK_BYTES) return null

        // JPEG: FF D8 FF
        if ((rawBytes[0].toInt() and 0xFF) == 0xFF &&
            (rawBytes[1].toInt() and 0xFF) == 0xD8 &&
            (rawBytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return rawBytes to "image/jpeg"
        }

        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((rawBytes[0].toInt() and 0xFF) == 0x89 &&
            rawBytes[1] == 0x50.toByte() &&
            rawBytes[2] == 0x4E.toByte() &&
            rawBytes[3] == 0x47.toByte() &&
            rawBytes[4] == 0x0D.toByte() &&
            rawBytes[5] == 0x0A.toByte() &&
            rawBytes[6] == 0x1A.toByte() &&
            rawBytes[7] == 0x0A.toByte()
        ) {
            return rawBytes to "image/png"
        }

        // Convert WebP / GIF / BMP / etc. to universal JPEG
        return runCatching {
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
            try {
                val out = ByteArrayOutputStream()
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                if (!ok) return null
                val jpeg = out.toByteArray()
                if (jpeg.size in 16..MAX_ARTWORK_BYTES) jpeg to "image/jpeg" else null
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    /**
     * Returns the byte offset immediately after any leading ID3v2 header(s) in [mp3File],
     * or `0L` if none are present (or if the header appears corrupt/truncated).
     */
    internal fun findAudioPayloadOffset(mp3File: File): Long {
        val fileLength = mp3File.length()
        if (fileLength < ID3_HEADER_SIZE) return 0L

        return runCatching {
            RandomAccessFile(mp3File, "r").use { raf ->
                var offset = 0L
                val header = ByteArray(ID3_HEADER_SIZE)
                // Loop handles the rare case of stacked ID3v2 headers
                repeat(4) {
                    if (offset + ID3_HEADER_SIZE > fileLength) return@use offset
                    raf.seek(offset)
                    val read = raf.read(header)
                    if (read < ID3_HEADER_SIZE) return@use offset
                    if (header[0] != 'I'.code.toByte() ||
                        header[1] != 'D'.code.toByte() ||
                        header[2] != '3'.code.toByte()
                    ) {
                        return@use offset
                    }
                    val majorVersion = header[3].toInt() and 0xFF
                    val revision = header[4].toInt() and 0xFF
                    val flags = header[5].toInt() and 0xFF
                    if (majorVersion !in 2..4 || revision == 0xFF) {
                        return@use offset
                    }
                    // Synchsafe bytes must have MSB cleared
                    for (i in 6..9) {
                        if ((header[i].toInt() and 0x80) != 0) {
                            return@use offset
                        }
                    }
                    val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                        ((header[7].toInt() and 0x7F) shl 14) or
                        ((header[8].toInt() and 0x7F) shl 7) or
                        (header[9].toInt() and 0x7F)
                    val footerSize = if (majorVersion == 4 && (flags and 0x10) != 0) 10L else 0L
                    val nextOffset = offset + ID3_HEADER_SIZE + tagSize.toLong() + footerSize
                    if (nextOffset <= offset || nextOffset >= fileLength) {
                        return@use offset
                    }
                    offset = nextOffset
                }
                offset
            }
        }.getOrDefault(0L)
    }

    private fun writeTextFrame(
        out: ByteArrayOutputStream,
        frameId: String,
        value: String,
        forceAscii: Boolean = false
    ) {
        val useIso = forceAscii || isPurePrintableAscii(value)
        val body = if (useIso) {
            val textBytes = value.toByteArray(StandardCharsets.ISO_8859_1)
            ByteArray(1 + textBytes.size).apply {
                this[0] = 0x00 // ISO-8859-1
                System.arraycopy(textBytes, 0, this, 1, textBytes.size)
            }
        } else {
            val utf16Bytes = value.toByteArray(StandardCharsets.UTF_16LE)
            ByteArray(3 + utf16Bytes.size).apply {
                this[0] = 0x01 // UTF-16 with BOM (universal ID3v2.3 Unicode encoding)
                this[1] = 0xFF.toByte()
                this[2] = 0xFE.toByte()
                System.arraycopy(utf16Bytes, 0, this, 3, utf16Bytes.size)
            }
        }
        writeFrame(out, frameId, body)
    }

    private fun writeApicFrame(
        out: ByteArrayOutputStream,
        mimeType: String,
        imageBytes: ByteArray
    ) {
        val mimeBytes = mimeType.toByteArray(StandardCharsets.ISO_8859_1)
        // Layout: [encoding=0x00][mime ASCII][0x00][pictureType=0x03 front cover][desc=0x00][imageBytes]
        val body = ByteArray(1 + mimeBytes.size + 1 + 1 + 1 + imageBytes.size)
        var pos = 0
        body[pos++] = 0x00 // ISO-8859-1
        System.arraycopy(mimeBytes, 0, body, pos, mimeBytes.size)
        pos += mimeBytes.size
        body[pos++] = 0x00 // MIME null terminator
        body[pos++] = 0x03 // Front cover
        body[pos++] = 0x00 // Empty description null terminator
        System.arraycopy(imageBytes, 0, body, pos, imageBytes.size)
        writeFrame(out, "APIC", body)
    }

    private fun writeFrame(out: ByteArrayOutputStream, frameId: String, body: ByteArray) {
        require(frameId.length == 4) { "ID3v2.3 frame ID must be 4 ASCII chars: $frameId" }
        val idBytes = frameId.toByteArray(StandardCharsets.ISO_8859_1)
        val size = body.size
        // ID3v2.3 uses standard 32-bit big-endian frame sizes
        out.write(idBytes, 0, 4)
        out.write((size ushr 24) and 0xFF)
        out.write((size ushr 16) and 0xFF)
        out.write((size ushr 8) and 0xFF)
        out.write(size and 0xFF)
        out.write(0x00) // flags byte 1
        out.write(0x00) // flags byte 2
        out.write(body)
    }

    private fun isPurePrintableAscii(value: String): Boolean {
        for (i in value.indices) {
            val c = value[i].code
            if (c < 0x20 || c > 0x7E) return false
        }
        return true
    }

    private fun skipFully(input: FileInputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped <= 0L) {
                if (input.read() < 0) break
                remaining -= 1L
            } else {
                remaining -= skipped
            }
        }
    }
}
