package com.example.plex

import com.example.data.local.AudioHeaderTagParser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Mp3Id3TagWriterTest {

    // Minimal valid MPEG1 Layer III 128 kbps 44.1 kHz frame header followed by dummy audio bytes
    private fun fakeMpegAudioPayload(extraBytes: Int = 512): ByteArray {
        return ByteArray(4 + extraBytes).apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xFB.toByte()
            this[2] = 0x90.toByte()
            this[3] = 0x00.toByte()
            for (i in 4 until size) {
                this[i] = ((i * 31) and 0xFF).toByte()
            }
        }
    }

    private fun fakeJpegBytes(): ByteArray {
        return byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
            0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01,
            0x01, 0x01, 0x00, 0x48, 0x00, 0x48, 0x00, 0x00,
            0xFF.toByte(), 0xD9.toByte()
        )
    }

    private fun fakePngBytes(): ByteArray {
        return byteArrayOf(
            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01
        )
    }

    @Test
    fun writeTags_embedsAllMetadataAndArtwork_andPreservesAudioPayload() {
        val tempDir = Files.createTempDirectory("mp3_tag_test").toFile()
        val mp3File = File(tempDir, "transcoded.mp3")
        try {
            val rawAudio = fakeMpegAudioPayload()
            mp3File.writeBytes(rawAudio)

            val artwork = fakeJpegBytes()
            val normalized = Mp3Id3TagWriter.normalizeArtworkForApic(artwork)
            assertNotNull(normalized)
            assertEquals("image/jpeg", normalized!!.second)

            val success = Mp3Id3TagWriter.writeTags(
                mp3File = mp3File,
                metadata = Mp3TagMetadata(
                    title = "Jóga — Live",
                    artist = "Björk",
                    albumArtist = "Björk",
                    album = "Homogenic (Deluxe)",
                    genre = "Electronic",
                    year = 1997,
                    trackNumber = 2,
                    totalTracks = 10,
                    discNumber = 1,
                    durationMs = 305_000L,
                    artworkBytes = normalized.first,
                    artworkMimeType = normalized.second
                )
            )
            assertTrue(success)

            val taggedBytes = mp3File.readBytes()
            val parsed = AudioHeaderTagParser.parseHeaderBytes(
                bytes = taggedBytes,
                formatLabel = "MP3",
                totalFileSize = taggedBytes.size.toLong()
            )

            assertEquals("Jóga — Live", parsed.title)
            assertEquals("Björk", parsed.artist)
            assertEquals("Björk", parsed.albumArtist)
            assertEquals("Homogenic (Deluxe)", parsed.album)
            assertEquals("Electronic", parsed.genre)
            assertEquals(1997, parsed.year)
            assertEquals(2, parsed.trackNumber)
            assertEquals(1, parsed.discNumber)
            assertEquals(305_000L, parsed.durationMs)
            assertArrayEquals(artwork, parsed.embeddedArtworkBytes)

            // Verify raw MPEG audio payload immediately follows the new ID3v2.3 tag intact
            val audioOffset = Mp3Id3TagWriter.findAudioPayloadOffset(mp3File).toInt()
            assertTrue(audioOffset > 10)
            val extractedAudio = taggedBytes.copyOfRange(audioOffset, taggedBytes.size)
            assertArrayEquals(rawAudio, extractedAudio)
        } finally {
            mp3File.delete()
            tempDir.delete()
        }
    }

    @Test
    fun writeTags_replacesExistingPartialId3Header_withoutDuplicatingHeaders() {
        val tempDir = Files.createTempDirectory("mp3_tag_replace_test").toFile()
        val mp3File = File(tempDir, "ffmpeg_stub.mp3")
        try {
            // Simulate a stub ID3v2 header emitted by Plex FFmpeg (e.g. only title, no artist/artwork)
            val stubTag = Mp3Id3TagWriter.buildId3v23TagBytes(
                Mp3TagMetadata(title = "Old Stub Title")
            )
            val rawAudio = fakeMpegAudioPayload(256)
            mp3File.writeBytes(stubTag + rawAudio)

            val pngArtwork = fakePngBytes()
            val normalized = Mp3Id3TagWriter.normalizeArtworkForApic(pngArtwork)
            assertNotNull(normalized)
            assertEquals("image/png", normalized!!.second)

            val success = Mp3Id3TagWriter.writeTags(
                mp3File = mp3File,
                metadata = Mp3TagMetadata(
                    title = "Midnight City",
                    artist = "M83",
                    albumArtist = "M83",
                    album = "Hurry Up, We're Dreaming",
                    genre = "Synthpop",
                    year = 2011,
                    trackNumber = 2,
                    totalTracks = 22,
                    discNumber = 1,
                    durationMs = 243_000L,
                    artworkBytes = normalized.first,
                    artworkMimeType = normalized.second
                )
            )
            assertTrue(success)

            val finalBytes = mp3File.readBytes()
            val audioOffset = Mp3Id3TagWriter.findAudioPayloadOffset(mp3File).toInt()
            // After the single ID3v2.3 header, raw audio begins directly with MPEG sync (0xFF 0xFB)
            val remainingAudio = finalBytes.copyOfRange(audioOffset, finalBytes.size)
            assertArrayEquals(rawAudio, remainingAudio)

            val parsed = AudioHeaderTagParser.parseHeaderBytes(
                bytes = finalBytes,
                formatLabel = "MP3",
                totalFileSize = finalBytes.size.toLong()
            )
            assertEquals("Midnight City", parsed.title)
            assertEquals("M83", parsed.artist)
            assertEquals("Hurry Up, We're Dreaming", parsed.album)
            assertEquals(2011, parsed.year)
            assertEquals(2, parsed.trackNumber)
            assertArrayEquals(pngArtwork, parsed.embeddedArtworkBytes)
        } finally {
            mp3File.delete()
            tempDir.delete()
        }
    }

    @Test
    fun findAudioPayloadOffset_returnsZeroForPlainMpegWithoutId3() {
        val tempDir = Files.createTempDirectory("mp3_no_id3_test").toFile()
        val mp3File = File(tempDir, "raw.mp3")
        try {
            mp3File.writeBytes(fakeMpegAudioPayload())
            assertEquals(0L, Mp3Id3TagWriter.findAudioPayloadOffset(mp3File))
        } finally {
            mp3File.delete()
            tempDir.delete()
        }
    }
}
