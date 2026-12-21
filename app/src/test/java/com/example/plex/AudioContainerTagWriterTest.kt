package com.example.plex

import com.example.data.local.AudioHeaderTagParser
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class AudioContainerTagWriterTest {

    private fun fakeJpegBytes(extraPadding: Int = 0): ByteArray {
        val base = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00
        )
        val out = ByteArray(base.size + extraPadding + 2)
        System.arraycopy(base, 0, out, 0, base.size)
        for (i in 0 until extraPadding) {
            out[base.size + i] = ((i * 17 + 5) and 0x7F).toByte()
        }
        out[out.size - 2] = 0xFF.toByte()
        out[out.size - 1] = 0xD9.toByte()
        return out
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val total = 8 + payload.size
        val out = ByteArray(total)
        out[0] = ((total ushr 24) and 0xFF).toByte()
        out[1] = ((total ushr 16) and 0xFF).toByte()
        out[2] = ((total ushr 8) and 0xFF).toByte()
        out[3] = (total and 0xFF).toByte()
        val t = type.toByteArray(StandardCharsets.ISO_8859_1)
        System.arraycopy(t, 0, out, 4, 4)
        System.arraycopy(payload, 0, out, 8, payload.size)
        return out
    }

    private fun buildMinimalMp4(moovBeforeMdat: Boolean): Pair<ByteArray, Int> {
        val ftyp = box("ftyp", "M4A \u0000\u0000\u0000\u0000M4A isom".toByteArray(StandardCharsets.ISO_8859_1))
        val mdatPayload = ByteArray(64) { (it + 1).toByte() }
        val mdat = box("mdat", mdatPayload)

        // Minimal stco inside moov -> trak -> mdia -> minf -> stbl -> stco with 1 chunk offset
        fun makeMoov(chunkOffset: Int): ByteArray {
            val stcoPayload = ByteArray(12).apply {
                // version/flags = 0, entry_count = 1, chunk_offset = chunkOffset
                this[7] = 1
                this[8] = ((chunkOffset ushr 24) and 0xFF).toByte()
                this[9] = ((chunkOffset ushr 16) and 0xFF).toByte()
                this[10] = ((chunkOffset ushr 8) and 0xFF).toByte()
                this[11] = (chunkOffset and 0xFF).toByte()
            }
            val stco = box("stco", stcoPayload)
            val stbl = box("stbl", stco)
            val minf = box("minf", stbl)
            val mdia = box("mdia", minf)
            val trak = box("trak", mdia)
            return box("moov", trak)
        }

        return if (moovBeforeMdat) {
            val dummyMoov = makeMoov(0)
            val initialMdatDataOffset = ftyp.size + dummyMoov.size + 8
            val moov = makeMoov(initialMdatDataOffset)
            (ftyp + moov + mdat) to initialMdatDataOffset
        } else {
            val initialMdatDataOffset = ftyp.size + 8
            val moov = makeMoov(initialMdatDataOffset)
            (ftyp + mdat + moov) to initialMdatDataOffset
        }
    }

    private fun readSingleStcoOffset(mp4Bytes: ByteArray): Int {
        val needle = "stco".toByteArray(StandardCharsets.ISO_8859_1)
        for (i in 0..(mp4Bytes.size - 16)) {
            if (mp4Bytes[i] == needle[0] &&
                mp4Bytes[i + 1] == needle[1] &&
                mp4Bytes[i + 2] == needle[2] &&
                mp4Bytes[i + 3] == needle[3]
            ) {
                val p = i + 12 // 4("stco") + 4(ver/flags) + 4(count)
                return ((mp4Bytes[p].toInt() and 0xFF) shl 24) or
                    ((mp4Bytes[p + 1].toInt() and 0xFF) shl 16) or
                    ((mp4Bytes[p + 2].toInt() and 0xFF) shl 8) or
                    (mp4Bytes[p + 3].toInt() and 0xFF)
            }
        }
        return -1
    }

    private fun makeOggPage(
        headerType: Int,
        granulePos: Long,
        serial: Int,
        seq: Int,
        payload: ByteArray
    ): ByteArray {
        val segCount = (payload.size / 255) + 1
        val segs = IntArray(segCount) { idx ->
            if (idx < segCount - 1) 255 else payload.size % 255
        }
        val out = ByteArray(27 + segCount + payload.size)
        out[0] = 'O'.code.toByte()
        out[1] = 'g'.code.toByte()
        out[2] = 'g'.code.toByte()
        out[3] = 'S'.code.toByte()
        out[4] = 0
        out[5] = headerType.toByte()
        for (i in 0 until 8) out[6 + i] = ((granulePos ushr (i * 8)) and 0xFFL).toByte()
        for (i in 0 until 4) out[14 + i] = ((serial ushr (i * 8)) and 0xFF).toByte()
        for (i in 0 until 4) out[18 + i] = ((seq ushr (i * 8)) and 0xFF).toByte()
        out[26] = segCount.toByte()
        for (i in 0 until segCount) out[27 + i] = segs[i].toByte()
        System.arraycopy(payload, 0, out, 27 + segCount, payload.size)
        val crc = AudioContainerTagWriter.computeOggCrc32(out)
        for (i in 0 until 4) out[22 + i] = ((crc ushr (i * 8)) and 0xFF).toByte()
        return out
    }

    @Test
    fun buildDownloadUrl_supportsAacOpusOggAndNewBitrates() {
        val session = PlexSession(
            clientId = "test-client",
            serverAccessToken = "secret-token",
            serverBaseUrl = "https://plex.example.com:32400"
        )
        val track = PlexTrackMetadata(
            ratingKey = "42",
            metadataKey = "/library/metadata/42",
            partKey = "/library/parts/42/file.flac",
            title = "Test Song",
            artist = "Test Artist",
            albumArtist = "Test Artist",
            album = "Test Album",
            genre = "Indie",
            year = 2024,
            trackNumber = 1,
            discNumber = 1,
            durationMs = 200_000L,
            sizeBytes = 25_000_000L,
            container = "flac",
            audioCodec = "flac",
            bitrateKbps = 950,
            sampleRateHz = 44100,
            thumbPath = "/library/metadata/42/thumb/1",
            albumThumbPath = null,
            userRating = null,
            updatedAtSec = 0L,
            sectionTitle = "Music"
        )

        val opusUrl = PlexApiClient.buildDownloadUrl(
            track = track,
            session = session,
            quality = PlexAudioQuality.BALANCED_160,
            format = PlexDownloadFormat.OPUS
        )
        assertTrue(opusUrl.contains("/music/:/transcode/universal/start.ogg"))
        assertTrue(opusUrl.contains("audioCodec=opus"))
        assertTrue(opusUrl.contains("audioBitrate=160"))
        assertTrue(PlexApiClient.isPlexUniversalTranscodeUrl(opusUrl))
        val opusPair = PlexApiClient.buildTranscodeSessionUrls(opusUrl, "sess-opus")
        assertNotNull(opusPair)
        assertTrue(opusPair!!.first.contains("/music/:/transcode/universal/decision"))

        val aacUrl = PlexApiClient.buildDownloadUrl(
            track = track,
            session = session,
            quality = PlexAudioQuality.MEDIUM_256,
            format = PlexDownloadFormat.AAC
        )
        assertTrue(aacUrl.contains("/music/:/transcode/universal/start.aac"))
        assertTrue(aacUrl.contains("audioCodec=aac"))
        assertTrue(aacUrl.contains("audioBitrate=256"))
        assertTrue(PlexApiClient.isPlexUniversalTranscodeUrl(aacUrl))
        val aacPair = PlexApiClient.buildTranscodeSessionUrls(aacUrl, "sess-aac")
        assertNotNull(aacPair)
        assertTrue(aacPair!!.first.contains("/music/:/transcode/universal/decision"))

        val oggUrl = PlexApiClient.buildDownloadUrl(
            track = track,
            session = session,
            quality = PlexAudioQuality.ULTRA_SAVER_64,
            format = PlexDownloadFormat.OGG_VORBIS
        )
        assertTrue(oggUrl.contains("/music/:/transcode/universal/start.ogg"))
        assertTrue(oggUrl.contains("audioCodec=vorbis"))
        assertTrue(oggUrl.contains("audioBitrate=64"))
    }

    @Test
    fun writeMp4Tags_embedsAllMetadataAndArtwork_andShiftsStcoWhenMoovBeforeMdat() {
        val tempDir = Files.createTempDirectory("mp4_tag_test").toFile()
        val m4aFile = File(tempDir, "track.m4a")
        try {
            val (initialBytes, initialStco) = buildMinimalMp4(moovBeforeMdat = true)
            m4aFile.writeBytes(initialBytes)

            val artwork = fakeJpegBytes(128)
            val ok = AudioContainerTagWriter.writeMp4Tags(
                m4aFile = m4aFile,
                metadata = Mp3TagMetadata(
                    title = "Starlight",
                    artist = "Muse",
                    albumArtist = "Muse",
                    album = "Black Holes and Revelations",
                    genre = "Alternative Rock",
                    year = 2006,
                    trackNumber = 2,
                    totalTracks = 11,
                    discNumber = 1,
                    durationMs = 240_000L,
                    artworkBytes = artwork,
                    artworkMimeType = "image/jpeg"
                )
            )
            assertTrue(ok)

            val tagged = m4aFile.readBytes()
            val sizeDelta = tagged.size - initialBytes.size
            assertTrue(sizeDelta > artwork.size)
            assertEquals(initialStco + sizeDelta, readSingleStcoOffset(tagged))

            val parsed = AudioHeaderTagParser.parseHeaderBytes(tagged, "M4A", tagged.size.toLong())
            assertEquals("Starlight", parsed.title)
            assertEquals("Muse", parsed.artist)
            assertEquals("Muse", parsed.albumArtist)
            assertEquals("Black Holes and Revelations", parsed.album)
            assertEquals("Alternative Rock", parsed.genre)
            assertEquals(2006, parsed.year)
            assertEquals(2, parsed.trackNumber)
            assertEquals(1, parsed.discNumber)
            assertArrayEquals(artwork, parsed.embeddedArtworkBytes)
        } finally {
            m4aFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun writeOggTags_opusMultiPageArtwork_roundTripsAndPreservesAudioPage() {
        val tempDir = Files.createTempDirectory("opus_tag_test").toFile()
        val opusFile = File(tempDir, "track.opus")
        try {
            val serial = 0x12345678
            val opusHead = "OpusHead".toByteArray(StandardCharsets.ISO_8859_1) + ByteArray(11)
            val emptyTags = AudioContainerTagWriter.buildOggCommentPacket(isOpus = true, metadata = Mp3TagMetadata())
            val audioPayload = ByteArray(120) { ((it * 7) and 0xFF).toByte() }

            val initialStream = ByteArrayOutputStream().apply {
                write(makeOggPage(headerType = 0x02, granulePos = 0L, serial = serial, seq = 0, payload = opusHead))
                write(makeOggPage(headerType = 0x00, granulePos = 0L, serial = serial, seq = 1, payload = emptyTags))
                write(makeOggPage(headerType = 0x04, granulePos = 48000L, serial = serial, seq = 2, payload = audioPayload))
            }.toByteArray()
            opusFile.writeBytes(initialStream)

            // Large ~70 KB artwork forces OpusTags to span multiple Ogg pages (testing continuation & renumbering)
            val largeArtwork = fakeJpegBytes(extraPadding = 70_000)
            val ok = AudioContainerTagWriter.writeOggTags(
                oggFile = opusFile,
                metadata = Mp3TagMetadata(
                    title = "Nude",
                    artist = "Radiohead",
                    albumArtist = "Radiohead",
                    album = "In Rainbows",
                    genre = "Art Rock",
                    year = 2007,
                    trackNumber = 3,
                    totalTracks = 10,
                    discNumber = 1,
                    artworkBytes = largeArtwork,
                    artworkMimeType = "image/jpeg"
                )
            )
            assertTrue(ok)

            val taggedBytes = opusFile.readBytes()
            val parsed = AudioHeaderTagParser.parseHeaderBytes(taggedBytes, "OPUS", taggedBytes.size.toLong())
            assertEquals("Nude", parsed.title)
            assertEquals("Radiohead", parsed.artist)
            assertEquals("Radiohead", parsed.albumArtist)
            assertEquals("In Rainbows", parsed.album)
            assertEquals("Art Rock", parsed.genre)
            assertEquals(2007, parsed.year)
            assertEquals(3, parsed.trackNumber)
            assertEquals(1, parsed.discNumber)
            assertEquals("OPUS", parsed.audioSpecLabel)
            assertArrayEquals(largeArtwork, parsed.embeddedArtworkBytes)
        } finally {
            opusFile.delete()
            tempDir.delete()
        }
    }

    @Test
    fun writeOggTags_vorbisPreservesSetupPacket_andEmbedsArtwork() {
        val tempDir = Files.createTempDirectory("vorbis_tag_test").toFile()
        val oggFile = File(tempDir, "track.ogg")
        try {
            val serial = 0x0A0B0C0D
            val vorbisId = byteArrayOf(0x01) + "vorbis".toByteArray(StandardCharsets.ISO_8859_1) + ByteArray(23)
            val oldComment = AudioContainerTagWriter.buildOggCommentPacket(isOpus = false, metadata = Mp3TagMetadata())
            val vorbisSetup = byteArrayOf(0x05) + "vorbis".toByteArray(StandardCharsets.ISO_8859_1) + ByteArray(40) { 0x55 }
            val audioPayload = ByteArray(90) { (it + 3).toByte() }

            val initialStream = ByteArrayOutputStream().apply {
                write(makeOggPage(headerType = 0x02, granulePos = 0L, serial = serial, seq = 0, payload = vorbisId))
                write(makeOggPage(headerType = 0x00, granulePos = 0L, serial = serial, seq = 1, payload = oldComment))
                write(makeOggPage(headerType = 0x00, granulePos = 0L, serial = serial, seq = 2, payload = vorbisSetup))
                write(makeOggPage(headerType = 0x04, granulePos = 44100L, serial = serial, seq = 3, payload = audioPayload))
            }.toByteArray()
            oggFile.writeBytes(initialStream)

            val artwork = fakeJpegBytes(256)
            val ok = AudioContainerTagWriter.writeOggTags(
                oggFile = oggFile,
                metadata = Mp3TagMetadata(
                    title = "Teardrop",
                    artist = "Massive Attack",
                    albumArtist = "Massive Attack",
                    album = "Mezzanine",
                    genre = "Trip-Hop",
                    year = 1998,
                    trackNumber = 3,
                    totalTracks = 11,
                    discNumber = 1,
                    artworkBytes = artwork,
                    artworkMimeType = "image/jpeg"
                )
            )
            assertTrue(ok)

            val taggedBytes = oggFile.readBytes()
            val parsed = AudioHeaderTagParser.parseHeaderBytes(taggedBytes, "OGG", taggedBytes.size.toLong())
            assertEquals("Teardrop", parsed.title)
            assertEquals("Massive Attack", parsed.artist)
            assertEquals("Mezzanine", parsed.album)
            assertEquals("Trip-Hop", parsed.genre)
            assertEquals(1998, parsed.year)
            assertEquals(3, parsed.trackNumber)
            assertArrayEquals(artwork, parsed.embeddedArtworkBytes)
        } finally {
            oggFile.delete()
            tempDir.delete()
        }
    }
}
