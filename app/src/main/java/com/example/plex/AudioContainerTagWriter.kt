package com.example.plex

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * Spec-compliant metadata and album artwork tag writers for transcoded non-MP3 downloads:
 * - **AAC / M4A**: Losslessly remuxes raw ADTS AAC into a standard `.m4a` (MP4) container via
 *   Android `MediaExtractor` + `MediaMuxer` and writes complete iTunes `moov/udta/meta/ilst`
 *   atoms (`©nam`, `©ART`, `aART`, `©alb`, `©gen`, `©day`, `trkn`, `disk`, `covr`).
 * - **Opus / OGG Vorbis**: Rewrites Ogg header packets (`OpusTags` or `\x03vorbis`) with full
 *   VorbisComment fields plus Base64 `METADATA_BLOCK_PICTURE` cover art, renumbers audio pages,
 *   and recomputes exact Ogg CRC-32 checksums.
 */
object AudioContainerTagWriter {

    private const val MAX_ARTWORK_BYTES = 5 * 1024 * 1024
    private const val OGG_MAX_SEGMENTS_PER_PAGE = 255
    private const val OGG_MAX_BODY_PER_PAGE = OGG_MAX_SEGMENTS_PER_PAGE * 255 // 65,025 bytes

    // Standard Ogg CRC-32 lookup table (polynomial 0x04C11DB7, MSB-first, no reflection, no final XOR)
    private val OGG_CRC_TABLE: IntArray = IntArray(256).also { table ->
        for (i in 0 until 256) {
            var r = i shl 24
            for (j in 0 until 8) {
                r = if ((r and 0x80000000.toInt()) != 0) {
                    (r shl 1) xor 0x04C11DB7
                } else {
                    r shl 1
                }
            }
            table[i] = r
        }
    }

    /**
     * Converts a downloaded AAC file (raw ADTS or MP4) into a tagged `.m4a` file with embedded
     * metadata and cover art.
     *
     * Returns `"m4a"` when the file is saved as a valid MP4/M4A container, or `"aac"` if remuxing
     * was unavailable and the file fell back to raw ADTS AAC with an ID3v2.3 tag header.
     */
    fun remuxAndTagAacToM4a(audioFile: File, metadata: Mp3TagMetadata): String {
        if (!audioFile.exists() || audioFile.length() < 16L) return "aac"

        // If Plex already delivered an MP4/M4A container (`ftyp` at byte offset 4), tag it in-place
        if (isMp4Container(audioFile)) {
            writeMp4Tags(audioFile, metadata)
            return "m4a"
        }

        // Losslessly remux ADTS AAC into a standard M4A (MP4) container via MediaExtractor + MediaMuxer
        val remuxed = remuxAdtsToM4a(audioFile)
        if (remuxed) {
            writeMp4Tags(audioFile, metadata)
            return "m4a"
        }

        // Graceful fallback: keep ADTS AAC and prepend standard ID3v2.3 tags + cover art
        Mp3Id3TagWriter.writeTags(audioFile, metadata)
        return "aac"
    }

    private fun isMp4Container(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { input ->
                val header = ByteArray(12)
                if (input.read(header) < 12) return@use false
                header[4] == 'f'.code.toByte() &&
                    header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() &&
                    header[7] == 'p'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun remuxAdtsToM4a(sourceFile: File): Boolean {
        val parentDir = sourceFile.parentFile ?: return false
        val m4aTemp = File(parentDir, "${sourceFile.name}.remux.m4a")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        return try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    audioTrackIndex = i
                    audioFormat = format
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return false

            extractor.selectTrack(audioTrackIndex)
            muxer = MediaMuxer(m4aTemp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrackIndex = muxer.addTrack(audioFormat)
            muxer.start()
            muxerStarted = true

            val bufferSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(64 * 1024, 1024 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocate(bufferSize)
            val bufferInfo = MediaCodec.BufferInfo()

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }

            muxer.stop()
            muxerStarted = false
            muxer.release()
            muxer = null
            extractor.release()

            if (!m4aTemp.exists() || m4aTemp.length() <= 0L) {
                m4aTemp.delete()
                return false
            }

            if (sourceFile.delete() && m4aTemp.renameTo(sourceFile)) {
                true
            } else {
                m4aTemp.copyTo(sourceFile, overwrite = true)
                m4aTemp.delete()
                true
            }
        } catch (_: Throwable) {
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
            runCatching { m4aTemp.delete() }
            false
        }
    }

    // -------------------------------------------------------------------------
    // MP4 / M4A iTunes Atom Tagging (moov -> udta -> meta -> hdlr + ilst)
    // -------------------------------------------------------------------------

    /**
     * Writes complete iTunes metadata atoms (`©nam`, `©ART`, `aART`, `©alb`, `©gen`, `©day`,
     * `trkn`, `disk`, `covr`) into an MP4/M4A file, adjusting `stco`/`co64` chunk offsets if
     * `moov` appears before `mdat`.
     */
    fun writeMp4Tags(m4aFile: File, metadata: Mp3TagMetadata): Boolean {
        if (!m4aFile.exists() || !m4aFile.isFile || m4aFile.length() < 16L) return false
        val udtaAtom = buildMp4UdtaAtom(metadata) ?: return false
        val parentDir = m4aFile.parentFile ?: return false

        val fileLen = m4aFile.length()
        val topBoxes = readTopLevelMp4Boxes(m4aFile, fileLen)
        val moovBox = topBoxes.firstOrNull { it.type == "moov" } ?: return false
        val mdatBox = topBoxes.firstOrNull { it.type == "mdat" }

        // Read existing `moov` box payload (skipping its 8- or 16-byte header)
        val moovPayloadLen = (moovBox.size - moovBox.headerSize).toInt()
        if (moovPayloadLen <= 0 || moovPayloadLen > 32 * 1024 * 1024) return false
        val moovPayload = ByteArray(moovPayloadLen)
        FileInputStream(m4aFile).use { input ->
            skipFully(input, moovBox.offset + moovBox.headerSize)
            if (!readFully(input, moovPayload)) return false
        }

        // Rebuild `moov` child boxes: keep all non-`udta` children intact, then append our fresh `udta`
        val newMoovChildren = ByteArrayOutputStream(moovPayload.size + udtaAtom.size)
        var pos = 0
        while (pos + 8 <= moovPayload.size) {
            val childSize = readBeInt(moovPayload, pos)
            val childType = String(moovPayload, pos + 4, 4, StandardCharsets.ISO_8859_1)
            val resolvedSize = if (childSize == 0) moovPayload.size - pos else childSize
            if (resolvedSize < 8 || pos + resolvedSize > moovPayload.size) break
            if (childType != "udta") {
                newMoovChildren.write(moovPayload, pos, resolvedSize)
            }
            pos += resolvedSize
        }
        newMoovChildren.write(udtaAtom)

        val updatedChildrenBytes = newMoovChildren.toByteArray()
        val newMoovTotalSize = 8L + updatedChildrenBytes.size.toLong()
        if (newMoovTotalSize > Int.MAX_VALUE.toLong()) return false
        val sizeDelta = newMoovTotalSize - moovBox.size

        // If `moov` precedes `mdat`, shift every `stco`/`co64` chunk offset inside `moov` by `sizeDelta`
        val moovBeforeMdat = mdatBox != null && moovBox.offset < mdatBox.offset
        if (moovBeforeMdat && sizeDelta != 0L) {
            shiftMp4ChunkOffsets(updatedChildrenBytes, 0, updatedChildrenBytes.size, sizeDelta)
        }

        val taggedTemp = File(parentDir, "${m4aFile.name}.mp4tmp")
        try {
            FileOutputStream(taggedTemp).use { out ->
                FileInputStream(m4aFile).use { input ->
                    // 1. Copy everything before `moov`
                    copyBytes(input, out, moovBox.offset)
                    // 2. Write updated `moov` box
                    out.write(beIntBytes(newMoovTotalSize.toInt()))
                    out.write("moov".toByteArray(StandardCharsets.ISO_8859_1))
                    out.write(updatedChildrenBytes)
                    // 3. Skip old `moov` and copy everything after `moov`
                    skipFully(input, moovBox.size)
                    val remaining = fileLen - (moovBox.offset + moovBox.size)
                    if (remaining > 0L) {
                        copyBytes(input, out, remaining)
                    }
                }
                out.flush()
            }

            if (taggedTemp.length() <= 0L) {
                taggedTemp.delete()
                return false
            }

            if (m4aFile.delete() && taggedTemp.renameTo(m4aFile)) {
                return true
            }
            taggedTemp.copyTo(m4aFile, overwrite = true)
            taggedTemp.delete()
            return true
        } catch (_: Throwable) {
            runCatching { taggedTemp.delete() }
            return false
        }
    }

    private data class Mp4BoxInfo(
        val type: String,
        val offset: Long,
        val size: Long,
        val headerSize: Long
    )

    private fun readTopLevelMp4Boxes(file: File, fileLen: Long): List<Mp4BoxInfo> {
        val boxes = mutableListOf<Mp4BoxInfo>()
        runCatching {
            FileInputStream(file).use { input ->
                var offset = 0L
                val header8 = ByteArray(8)
                val ext8 = ByteArray(8)
                while (offset + 8L <= fileLen) {
                    if (!readFully(input, header8)) break
                    val size32 = readBeInt(header8, 0).toLong() and 0xFFFFFFFFL
                    val type = String(header8, 4, 4, StandardCharsets.ISO_8859_1)
                    val boxSize: Long
                    val headerSize: Long
                    when (size32) {
                        0L -> {
                            boxSize = fileLen - offset
                            headerSize = 8L
                        }
                        1L -> {
                            if (offset + 16L > fileLen || !readFully(input, ext8)) break
                            boxSize = readBeLong(ext8, 0)
                            headerSize = 16L
                        }
                        else -> {
                            boxSize = size32
                            headerSize = 8L
                        }
                    }
                    if (boxSize < headerSize || offset + boxSize > fileLen) break
                    boxes.add(Mp4BoxInfo(type, offset, boxSize, headerSize))
                    val payloadToSkip = boxSize - headerSize
                    if (payloadToSkip > 0L) {
                        skipFully(input, payloadToSkip)
                    }
                    offset += boxSize
                }
            }
        }
        return boxes
    }

    private fun shiftMp4ChunkOffsets(data: ByteArray, start: Int, end: Int, delta: Long) {
        var pos = start
        while (pos + 8 <= end) {
            val rawSize = readBeInt(data, pos)
            val size = if (rawSize == 0) end - pos else rawSize
            if (size < 8 || pos + size > end) break
            val type = String(data, pos + 4, 4, StandardCharsets.ISO_8859_1)
            when (type) {
                "trak", "mdia", "minf", "stbl", "edts" -> {
                    shiftMp4ChunkOffsets(data, pos + 8, pos + size, delta)
                }
                "stco" -> {
                    // FullBox: 4 version/flags + 4 entryCount + entryCount * 4-byte offsets
                    if (pos + 16 <= pos + size) {
                        val count = readBeInt(data, pos + 12)
                        var entryPos = pos + 16
                        repeat(count.coerceAtLeast(0)) {
                            if (entryPos + 4 <= pos + size) {
                                val oldOff = readBeInt(data, entryPos).toLong() and 0xFFFFFFFFL
                                val newOff = (oldOff + delta).coerceAtLeast(0L)
                                writeBeInt(data, entryPos, newOff.toInt())
                                entryPos += 4
                            }
                        }
                    }
                }
                "co64" -> {
                    if (pos + 16 <= pos + size) {
                        val count = readBeInt(data, pos + 12)
                        var entryPos = pos + 16
                        repeat(count.coerceAtLeast(0)) {
                            if (entryPos + 8 <= pos + size) {
                                val oldOff = readBeLong(data, entryPos)
                                val newOff = (oldOff + delta).coerceAtLeast(0L)
                                writeBeLong(data, entryPos, newOff)
                                entryPos += 8
                            }
                        }
                    }
                }
            }
            pos += size
        }
    }

    internal fun buildMp4UdtaAtom(metadata: Mp3TagMetadata): ByteArray? {
        val ilstBody = ByteArrayOutputStream(1024)

        val title = metadata.title.trim()
        if (title.isNotEmpty()) {
            writeMp4TextItem(ilstBody, byteArrayOf(0xA9.toByte(), 'n'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte()), title)
        }
        val artist = metadata.artist.trim()
        if (artist.isNotEmpty()) {
            writeMp4TextItem(ilstBody, byteArrayOf(0xA9.toByte(), 'A'.code.toByte(), 'R'.code.toByte(), 'T'.code.toByte()), artist)
        }
        val albumArtist = metadata.albumArtist.trim().ifEmpty { artist }
        if (albumArtist.isNotEmpty()) {
            writeMp4TextItem(ilstBody, "aART".toByteArray(StandardCharsets.ISO_8859_1), albumArtist)
        }
        val album = metadata.album.trim()
        if (album.isNotEmpty()) {
            writeMp4TextItem(ilstBody, byteArrayOf(0xA9.toByte(), 'a'.code.toByte(), 'l'.code.toByte(), 'b'.code.toByte()), album)
        }
        val genre = metadata.genre.trim()
        if (genre.isNotEmpty()) {
            writeMp4TextItem(ilstBody, byteArrayOf(0xA9.toByte(), 'g'.code.toByte(), 'e'.code.toByte(), 'n'.code.toByte()), genre)
        }
        val year = metadata.year?.takeIf { it in 1000..9999 }
        if (year != null) {
            writeMp4TextItem(ilstBody, byteArrayOf(0xA9.toByte(), 'd'.code.toByte(), 'a'.code.toByte(), 'y'.code.toByte()), year.toString())
        }
        val trackNum = metadata.trackNumber?.takeIf { it > 0 }
        if (trackNum != null) {
            val total = metadata.totalTracks?.takeIf { it >= trackNum } ?: 0
            val payload = byteArrayOf(
                0x00, 0x00,
                ((trackNum ushr 8) and 0xFF).toByte(), (trackNum and 0xFF).toByte(),
                ((total ushr 8) and 0xFF).toByte(), (total and 0xFF).toByte(),
                0x00, 0x00
            )
            writeMp4DataItem(ilstBody, "trkn".toByteArray(StandardCharsets.ISO_8859_1), dataType = 0, payload = payload)
        }
        val discNum = metadata.discNumber?.takeIf { it > 0 }
        if (discNum != null) {
            val payload = byteArrayOf(
                0x00, 0x00,
                ((discNum ushr 8) and 0xFF).toByte(), (discNum and 0xFF).toByte(),
                0x00, 0x00
            )
            writeMp4DataItem(ilstBody, "disk".toByteArray(StandardCharsets.ISO_8859_1), dataType = 0, payload = payload)
        }
        val artwork = metadata.artworkBytes
        if (artwork != null && artwork.size in 16..MAX_ARTWORK_BYTES) {
            val isPng = metadata.artworkMimeType.contains("png", ignoreCase = true)
            // MP4 iTunes data type: 13 = JPEG, 14 = PNG
            writeMp4DataItem(
                out = ilstBody,
                atomType = "covr".toByteArray(StandardCharsets.ISO_8859_1),
                dataType = if (isPng) 14 else 13,
                payload = artwork
            )
        }

        val ilstBytes = ilstBody.toByteArray()
        if (ilstBytes.isEmpty()) return null

        val ilstBox = wrapMp4Box("ilst", ilstBytes)
        // Standard iTunes `hdlr` FullBox for `meta`: version/flags(4) + pre_defined(4) + "mdir" + "appl" + reserved(8) + name(0)
        val hdlrPayload = byteArrayOf(
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            'm'.code.toByte(), 'd'.code.toByte(), 'i'.code.toByte(), 'r'.code.toByte(),
            'a'.code.toByte(), 'p'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(),
            0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00,
            0x00
        )
        val hdlrBox = wrapMp4Box("hdlr", hdlrPayload)

        val metaPayload = ByteArrayOutputStream(4 + hdlrBox.size + ilstBox.size).apply {
            write(byteArrayOf(0x00, 0x00, 0x00, 0x00)) // `meta` is a FullBox (version=0, flags=0)
            write(hdlrBox)
            write(ilstBox)
        }.toByteArray()
        val metaBox = wrapMp4Box("meta", metaPayload)
        return wrapMp4Box("udta", metaBox)
    }

    private fun writeMp4TextItem(out: ByteArrayOutputStream, atomType: ByteArray, value: String) {
        writeMp4DataItem(out, atomType, dataType = 1, payload = value.toByteArray(StandardCharsets.UTF_8))
    }

    private fun writeMp4DataItem(
        out: ByteArrayOutputStream,
        atomType: ByteArray,
        dataType: Int,
        payload: ByteArray
    ) {
        val dataSize = 16 + payload.size
        val itemSize = 8 + dataSize
        out.write(beIntBytes(itemSize))
        out.write(atomType, 0, 4)
        out.write(beIntBytes(dataSize))
        out.write("data".toByteArray(StandardCharsets.ISO_8859_1))
        out.write(beIntBytes(dataType))
        out.write(beIntBytes(0)) // locale = 0
        out.write(payload)
    }

    private fun wrapMp4Box(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val result = ByteArray(total)
        writeBeInt(result, 0, total)
        val typeBytes = type.toByteArray(StandardCharsets.ISO_8859_1)
        System.arraycopy(typeBytes, 0, result, 4, 4)
        System.arraycopy(payload, 0, result, 8, payload.size)
        return result
    }

    // -------------------------------------------------------------------------
    // Ogg Opus & Ogg Vorbis Tagging (OpusTags / \x03vorbis + METADATA_BLOCK_PICTURE)
    // -------------------------------------------------------------------------

    /**
     * Rewrites the Ogg header comment packet (`OpusTags` for Ogg Opus, or `\x03vorbis` for Ogg
     * Vorbis) inside [oggFile] with complete VorbisComment metadata and Base64-encoded
     * `METADATA_BLOCK_PICTURE` album artwork, updating all subsequent Ogg page sequence numbers
     * and recomputing exact Ogg CRC-32 checksums.
     */
    fun writeOggTags(oggFile: File, metadata: Mp3TagMetadata): Boolean {
        if (!oggFile.exists() || !oggFile.isFile || oggFile.length() < 28L) return false
        val parentDir = oggFile.parentFile ?: return false
        val taggedTemp = File(parentDir, "${oggFile.name}.oggtmp")

        return try {
            FileInputStream(oggFile).use { input ->
                // 1. Read Page 0 (BOS: OpusHead or \x01vorbis)
                val bosPage = readOggPage(input) ?: return false
                if ((bosPage.headerType and 0x02) == 0) return false
                val isOpus = bosPage.body.size >= 8 &&
                    startsWithAscii(bosPage.body, 0, "OpusHead")
                val isVorbis = bosPage.body.size >= 7 &&
                    bosPage.body[0] == 0x01.toByte() &&
                    startsWithAscii(bosPage.body, 1, "vorbis")
                if (!isOpus && !isVorbis) return false

                val serialNumber = bosPage.serialNumber
                val targetHeaderPacketCount = if (isOpus) 1 else 2 // Opus: [OpusTags]; Vorbis: [\x03vorbis, \x05vorbis]

                // 2. Reassemble the remaining logical header packets (comment + optional vorbis setup)
                val headerPackets = mutableListOf<ByteArray>()
                var currentPacket = ByteArrayOutputStream()
                var firstAudioPage: OggPage? = null

                while (headerPackets.size < targetHeaderPacketCount) {
                    val page = readOggPage(input) ?: break
                    // If audio starts unexpectedly early (granule > 0), stop collecting header packets
                    if (page.granulePosition > 0L && headerPackets.isNotEmpty()) {
                        firstAudioPage = page
                        break
                    }
                    var bodyOffset = 0
                    for (segLen in page.segmentTable) {
                        if (segLen > 0) {
                            currentPacket.write(page.body, bodyOffset, segLen)
                            bodyOffset += segLen
                        }
                        if (segLen < 255) {
                            headerPackets.add(currentPacket.toByteArray())
                            currentPacket = ByteArrayOutputStream()
                        }
                    }
                }

                if (isVorbis && headerPackets.size < 2) {
                    // Must have the Vorbis setup packet (\x05vorbis) to keep the stream playable
                    return false
                }

                val newCommentPacket = buildOggCommentPacket(isOpus = isOpus, metadata = metadata)
                val outputHeaderPackets = if (isOpus) {
                    listOf(newCommentPacket)
                } else {
                    listOf(newCommentPacket, headerPackets[1])
                }

                // 3. Write BOS page, rebuilt header page(s), then stream all audio pages with updated seq + CRC
                FileOutputStream(taggedTemp).use { out ->
                    var pageSeq = 0
                    // Write untouched BOS page (seq 0)
                    out.write(encodeOggPage(bosPage.copy(pageSequence = pageSeq++)))

                    // Write new header packet(s) with granulePosition = 0L
                    for (packet in outputHeaderPackets) {
                        val pages = packetizeOggHeaderPacket(
                            packet = packet,
                            serialNumber = serialNumber,
                            startSequence = pageSeq
                        )
                        for (p in pages) {
                            out.write(p)
                            pageSeq++
                        }
                    }

                    // Stream any pre-read audio page plus all remaining audio pages
                    if (firstAudioPage != null) {
                        out.write(encodeOggPage(firstAudioPage.copy(pageSequence = pageSeq++)))
                    }
                    while (true) {
                        val audioPage = readOggPage(input) ?: break
                        out.write(encodeOggPage(audioPage.copy(pageSequence = pageSeq++)))
                    }
                    out.flush()
                }
            }

            if (!taggedTemp.exists() || taggedTemp.length() <= 28L) {
                taggedTemp.delete()
                return false
            }

            if (oggFile.delete() && taggedTemp.renameTo(oggFile)) {
                true
            } else {
                taggedTemp.copyTo(oggFile, overwrite = true)
                taggedTemp.delete()
                true
            }
        } catch (_: Throwable) {
            runCatching { taggedTemp.delete() }
            false
        }
    }

    private data class OggPage(
        val version: Int,
        val headerType: Int,
        val granulePosition: Long,
        val serialNumber: Int,
        val pageSequence: Int,
        val segmentTable: IntArray,
        val body: ByteArray
    )

    private fun readOggPage(input: InputStream): OggPage? {
        val header = ByteArray(27)
        if (!readFully(input, header)) return null
        if (header[0] != 'O'.code.toByte() ||
            header[1] != 'g'.code.toByte() ||
            header[2] != 'g'.code.toByte() ||
            header[3] != 'S'.code.toByte()
        ) {
            return null
        }
        val version = header[4].toInt() and 0xFF
        val headerType = header[5].toInt() and 0xFF
        val granulePos = readLeLong(header, 6)
        val serial = readLeInt(header, 14)
        val seq = readLeInt(header, 18)
        val segCount = header[26].toInt() and 0xFF

        val segBytes = ByteArray(segCount)
        if (segCount > 0 && !readFully(input, segBytes)) return null

        val segTable = IntArray(segCount)
        var bodyLen = 0
        for (i in 0 until segCount) {
            val v = segBytes[i].toInt() and 0xFF
            segTable[i] = v
            bodyLen += v
        }

        val body = ByteArray(bodyLen)
        if (bodyLen > 0 && !readFully(input, body)) return null

        return OggPage(
            version = version,
            headerType = headerType,
            granulePosition = granulePos,
            serialNumber = serial,
            pageSequence = seq,
            segmentTable = segTable,
            body = body
        )
    }

    private fun encodeOggPage(page: OggPage): ByteArray {
        val segCount = page.segmentTable.size
        val totalLen = 27 + segCount + page.body.size
        val out = ByteArray(totalLen)
        out[0] = 'O'.code.toByte()
        out[1] = 'g'.code.toByte()
        out[2] = 'g'.code.toByte()
        out[3] = 'S'.code.toByte()
        out[4] = (page.version and 0xFF).toByte()
        out[5] = (page.headerType and 0xFF).toByte()
        writeLeLong(out, 6, page.granulePosition)
        writeLeInt(out, 14, page.serialNumber)
        writeLeInt(out, 18, page.pageSequence)
        // Bytes 22..25 are CRC, zeroed before calculation
        out[22] = 0
        out[23] = 0
        out[24] = 0
        out[25] = 0
        out[26] = (segCount and 0xFF).toByte()
        for (i in 0 until segCount) {
            out[27 + i] = (page.segmentTable[i] and 0xFF).toByte()
        }
        if (page.body.isNotEmpty()) {
            System.arraycopy(page.body, 0, out, 27 + segCount, page.body.size)
        }
        val crc = computeOggCrc32(out)
        writeLeInt(out, 22, crc)
        return out
    }

    private fun packetizeOggHeaderPacket(
        packet: ByteArray,
        serialNumber: Int,
        startSequence: Int
    ): List<ByteArray> {
        val pages = mutableListOf<ByteArray>()
        var offset = 0
        var seq = startSequence
        var isContinuation = false

        while (true) {
            val remaining = packet.size - offset
            val chunkLen = minOf(remaining, OGG_MAX_BODY_PER_PAGE)
            val isFinalChunk = (offset + chunkLen) >= packet.size

            val fullSegs = chunkLen / 255
            val remainder = chunkLen % 255
            // Per Ogg spec: a packet ends on a lacing value < 255. If final chunk is an exact
            // multiple of 255, append a terminating 0-byte lacing value (on this page if < 255 segs,
            // otherwise emit one final continuation page with a single 0-byte lacing segment).
            val needTrailingZeroHere = isFinalChunk && remainder == 0 && fullSegs < OGG_MAX_SEGMENTS_PER_PAGE
            val needExtraZeroPage = isFinalChunk && remainder == 0 && fullSegs == OGG_MAX_SEGMENTS_PER_PAGE

            val segCount = fullSegs + (if (remainder > 0 || needTrailingZeroHere) 1 else 0)
            val segTable = IntArray(segCount)
            for (i in 0 until fullSegs) segTable[i] = 255
            if (remainder > 0) {
                segTable[fullSegs] = remainder
            } else if (needTrailingZeroHere) {
                segTable[fullSegs] = 0
            }

            val bodySlice = packet.copyOfRange(offset, offset + chunkLen)
            val granule = if (isFinalChunk && !needExtraZeroPage) 0L else -1L
            val headerType = if (isContinuation) 0x01 else 0x00

            pages.add(
                encodeOggPage(
                    OggPage(
                        version = 0,
                        headerType = headerType,
                        granulePosition = granule,
                        serialNumber = serialNumber,
                        pageSequence = seq++,
                        segmentTable = segTable,
                        body = bodySlice
                    )
                )
            )
            offset += chunkLen
            isContinuation = true

            if (needExtraZeroPage) {
                pages.add(
                    encodeOggPage(
                        OggPage(
                            version = 0,
                            headerType = 0x01,
                            granulePosition = 0L,
                            serialNumber = serialNumber,
                            pageSequence = seq++,
                            segmentTable = intArrayOf(0),
                            body = ByteArray(0)
                        )
                    )
                )
            }
            if (isFinalChunk) break
        }
        return pages
    }

    internal fun buildOggCommentPacket(isOpus: Boolean, metadata: Mp3TagMetadata): ByteArray {
        val out = ByteArrayOutputStream(1024)
        if (isOpus) {
            out.write("OpusTags".toByteArray(StandardCharsets.ISO_8859_1))
        } else {
            out.write(0x03)
            out.write("vorbis".toByteArray(StandardCharsets.ISO_8859_1))
        }

        val vendor = "Gonk Music".toByteArray(StandardCharsets.UTF_8)
        out.write(leIntBytes(vendor.size))
        out.write(vendor)

        val comments = mutableListOf<String>()
        val title = metadata.title.trim()
        if (title.isNotEmpty()) comments.add("TITLE=$title")

        val artist = metadata.artist.trim()
        if (artist.isNotEmpty()) comments.add("ARTIST=$artist")

        val albumArtist = metadata.albumArtist.trim().ifEmpty { artist }
        if (albumArtist.isNotEmpty()) comments.add("ALBUMARTIST=$albumArtist")

        val album = metadata.album.trim()
        if (album.isNotEmpty()) comments.add("ALBUM=$album")

        val genre = metadata.genre.trim()
        if (genre.isNotEmpty()) comments.add("GENRE=$genre")

        val year = metadata.year?.takeIf { it in 1000..9999 }
        if (year != null) comments.add("DATE=$year")

        val trackNum = metadata.trackNumber?.takeIf { it > 0 }
        if (trackNum != null) {
            comments.add("TRACKNUMBER=$trackNum")
            val total = metadata.totalTracks?.takeIf { it >= trackNum }
            if (total != null) comments.add("TRACKTOTAL=$total")
        }

        val discNum = metadata.discNumber?.takeIf { it > 0 }
        if (discNum != null) comments.add("DISCNUMBER=$discNum")

        val artwork = metadata.artworkBytes
        if (artwork != null && artwork.size in 16..MAX_ARTWORK_BYTES) {
            val mime = metadata.artworkMimeType.trim().ifBlank { "image/jpeg" }
            val flacPictureBlock = buildFlacPictureBlock(mime, artwork)
            comments.add("METADATA_BLOCK_PICTURE=${encodeBase64(flacPictureBlock)}")
        }

        out.write(leIntBytes(comments.size))
        for (comment in comments) {
            val bytes = comment.toByteArray(StandardCharsets.UTF_8)
            out.write(leIntBytes(bytes.size))
            out.write(bytes)
        }

        // Ogg Vorbis comment header requires a trailing framing bit (0x01); OpusTags does not.
        if (!isOpus) {
            out.write(0x01)
        }
        return out.toByteArray()
    }

    internal fun buildFlacPictureBlock(mimeType: String, imageBytes: ByteArray): ByteArray {
        val mimeBytes = mimeType.toByteArray(StandardCharsets.ISO_8859_1)
        val total = 32 + mimeBytes.size + imageBytes.size
        val buf = ByteArray(total)
        var pos = 0
        writeBeInt(buf, pos, 3) // Picture type 3 = Cover (front)
        pos += 4
        writeBeInt(buf, pos, mimeBytes.size)
        pos += 4
        System.arraycopy(mimeBytes, 0, buf, pos, mimeBytes.size)
        pos += mimeBytes.size
        writeBeInt(buf, pos, 0) // Description length = 0
        pos += 4
        writeBeInt(buf, pos, 0) // Width = 0 (unspecified)
        pos += 4
        writeBeInt(buf, pos, 0) // Height = 0 (unspecified)
        pos += 4
        writeBeInt(buf, pos, 0) // Color depth = 0
        pos += 4
        writeBeInt(buf, pos, 0) // Indexed colors = 0
        pos += 4
        writeBeInt(buf, pos, imageBytes.size)
        pos += 4
        System.arraycopy(imageBytes, 0, buf, pos, imageBytes.size)
        return buf
    }

    internal fun computeOggCrc32(pageBytes: ByteArray): Int {
        var crc = 0
        for (b in pageBytes) {
            val idx = ((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF
            crc = (crc shl 8) xor OGG_CRC_TABLE[idx]
        }
        return crc
    }

    // Pure-Kotlin RFC 4648 Base64 encoder (works identically on Android API 24+ and JVM tests)
    private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    internal fun encodeBase64(data: ByteArray): String {
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    // -------------------------------------------------------------------------
    // Binary Helpers
    // -------------------------------------------------------------------------

    private fun startsWithAscii(data: ByteArray, offset: Int, text: String): Boolean {
        if (offset < 0 || offset + text.length > data.size) return false
        for (i in text.indices) {
            if (data[offset + i].toInt().toChar() != text[i]) return false
        }
        return true
    }

    private fun readBeInt(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    private fun writeBeInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 24) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }

    private fun beIntBytes(value: Int): ByteArray = ByteArray(4).also { writeBeInt(it, 0, value) }

    private fun readBeLong(data: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = (result shl 8) or (data[offset + i].toLong() and 0xFFL)
        }
        return result
    }

    private fun writeBeLong(data: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            data[offset + i] = ((value ushr ((7 - i) * 8)) and 0xFFL).toByte()
        }
    }

    private fun readLeInt(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun writeLeInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun leIntBytes(value: Int): ByteArray = ByteArray(4).also { writeLeInt(it, 0, value) }

    private fun readLeLong(data: ByteArray, offset: Int): Long {
        var result = 0L
        for (i in 0 until 8) {
            result = result or ((data[offset + i].toLong() and 0xFFL) shl (i * 8))
        }
        return result
    }

    private fun writeLeLong(data: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            data[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read <= 0) return false
            offset += read
        }
        return true
    }

    private fun skipFully(input: InputStream, bytesToSkip: Long) {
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

    private fun copyBytes(input: InputStream, output: FileOutputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(16 * 1024)
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, toRead)
            if (read <= 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
    }
}
