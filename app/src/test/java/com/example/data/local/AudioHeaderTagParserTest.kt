package com.example.data.local

import com.example.data.repository.CadenceRepository
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

class AudioHeaderTagParserTest {

    @Test
    fun parseFromPathAndName_extractsArtistAlbumYearTrackAndFormat() {
        val result = AudioHeaderTagParser.parseFromPathAndName(
            fileName = "03 - Nemo.flac",
            folderPath = "Device / Metal / Nightwish / (2004) Once",
            mimeType = "audio/flac",
            fileExtension = "flac"
        )
        assertEquals("Nemo", result.title)
        assertEquals("Nightwish", result.artist)
        assertEquals("Once", result.album)
        assertEquals(3, result.trackNumber)
        assertEquals(2004, result.year)
        assertEquals("FLAC", result.formatLabel)
    }

    @Test
    fun parseFromPathAndName_doesNotTurnHyphenatedSongNamesIntoArtistsInFlatFolders() {
        val result = AudioHeaderTagParser.parseFromPathAndName(
            fileName = "Bohemian Rhapsody - Remastered 2011.mp3",
            folderPath = "Device / Music",
            mimeType = "audio/mpeg",
            fileExtension = "mp3"
        )
        assertEquals("Bohemian Rhapsody - Remastered 2011", result.title)
        assertEquals("Unknown Artist", result.artist)
        assertEquals("Unknown Album", result.album)
    }

    @Test
    fun parseFromPathAndName_handlesLocalDeviceArtistAlbumHierarchy() {
        val result = AudioHeaderTagParser.parseFromPathAndName(
            fileName = "01 - Angel.flac",
            folderPath = "Device / Music / Massive Attack / Mezzanine (1998)",
            mimeType = "audio/flac",
            fileExtension = "flac"
        )
        assertEquals("Angel", result.title)
        assertEquals("Massive Attack", result.artist)
        assertEquals("Mezzanine", result.album)
        assertEquals(1, result.trackNumber)
        assertEquals(1998, result.year)
        assertEquals("FLAC", result.formatLabel)
    }

    @Test
    fun buildArtists_deduplicatesCaseAndFeaturedSuffixesAndSortsUnknownLast() {
        fun sampleTrack(id: String, title: String, artist: String, albumArtist: String = "", album: String = "Discovery") =
            TrackEntity(
                fileId = id,
                fileName = "$title.mp3",
                title = title,
                artist = artist,
                albumArtist = albumArtist,
                album = album,
                genre = "Electronic",
                year = 2001,
                trackNumber = 1,
                durationMs = 210_000L,
                sizeBytes = 5_000_000L,
                mimeType = "audio/mpeg",
                formatLabel = "MP3",
                audioSpecLabel = "MP3 • 320 kbps",
                folderId = "f1",
                folderPath = "Device / Music",
                artworkUrl = null,
                modifiedTime = "2026-01-01T00:00:00Z"
            )

        val tracks = listOf(
            sampleTrack("1", "One More Time", "Daft Punk", "Daft Punk"),
            sampleTrack("2", "Aerodynamic", "daft punk", ""),
            sampleTrack("3", "Get Lucky", "Daft Punk feat. Pharrell Williams", ""),
            sampleTrack("4", "Mystery Track", "Unknown Artist", "Unknown Artist", "Unknown Album"),
            sampleTrack("5", "Teardrop", "Massive Attack", "Massive Attack", "Mezzanine")
        )

        val artists = CadenceRepository.buildArtists(tracks)
        assertEquals(3, artists.size)
        assertEquals("Daft Punk", artists[0].name)
        assertEquals(3, artists[0].trackCount)
        assertEquals("Massive Attack", artists[1].name)
        assertEquals(1, artists[1].trackCount)
        assertEquals("Unknown Artist", artists[2].name)
    }

    @Test
    fun parseFlacHeader_extractsVorbisCommentsBitDepthDurationAndPicture() {
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(StandardCharsets.ISO_8859_1))

        // STREAMINFO block (type 0, not last, 34 bytes)
        out.write(0x00)
        out.write(byteArrayOf(0x00, 0x00, 34))
        val streamInfo = ByteArray(34)
        val sr = 48000
        val chMinus1 = 1
        val bpsMinus1 = 23
        val totalSamples = 48000L * 276L
        streamInfo[10] = ((sr ushr 12) and 0xFF).toByte()
        streamInfo[11] = ((sr ushr 4) and 0xFF).toByte()
        streamInfo[12] = (((sr and 0x0F) shl 4) or ((chMinus1 and 0x07) shl 1) or ((bpsMinus1 ushr 4) and 0x01)).toByte()
        streamInfo[13] = (((bpsMinus1 and 0x0F) shl 4) or ((totalSamples ushr 32).toInt() and 0x0F)).toByte()
        streamInfo[14] = ((totalSamples ushr 24) and 0xFF).toByte()
        streamInfo[15] = ((totalSamples ushr 16) and 0xFF).toByte()
        streamInfo[16] = ((totalSamples ushr 8) and 0xFF).toByte()
        streamInfo[17] = (totalSamples and 0xFF).toByte()
        out.write(streamInfo)

        // VORBIS_COMMENT block (type 4, not last = 0x04)
        val comments = listOf(
            "TITLE=Nemo",
            "ARTIST=Nightwish",
            "ALBUM=Once",
            "GENRE=Symphonic Metal",
            "DATE=2004",
            "TRACKNUMBER=03",
            "DISCNUMBER=2/2"
        )
        val vcBuf = ByteArrayOutputStream()
        fun writeLeInt(v: Int) {
            vcBuf.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }
        val vendor = "reference libFLAC".toByteArray(StandardCharsets.UTF_8)
        writeLeInt(vendor.size)
        vcBuf.write(vendor)
        writeLeInt(comments.size)
        comments.forEach { c ->
            val cb = c.toByteArray(StandardCharsets.UTF_8)
            writeLeInt(cb.size)
            vcBuf.write(cb)
        }
        val vcBytes = vcBuf.toByteArray()
        out.write(0x04)
        out.write(byteArrayOf(((vcBytes.size ushr 16) and 0xFF).toByte(), ((vcBytes.size ushr 8) and 0xFF).toByte(), (vcBytes.size and 0xFF).toByte()))
        out.write(vcBytes)

        // PICTURE block (type 6, last = 0x86)
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val picBuf = ByteArrayOutputStream()
        fun writeBeInt(v: Int) {
            picBuf.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(v).array())
        }
        val mime = "image/jpeg".toByteArray(StandardCharsets.ISO_8859_1)
        writeBeInt(3) // Front cover
        writeBeInt(mime.size)
        picBuf.write(mime)
        writeBeInt(0) // description
        writeBeInt(500) // width
        writeBeInt(500) // height
        writeBeInt(24) // depth
        writeBeInt(0) // indexed colors
        writeBeInt(fakeJpeg.size)
        picBuf.write(fakeJpeg)
        val picBytes = picBuf.toByteArray()
        out.write(0x86)
        out.write(byteArrayOf(((picBytes.size ushr 16) and 0xFF).toByte(), ((picBytes.size ushr 8) and 0xFF).toByte(), (picBytes.size and 0xFF).toByte()))
        out.write(picBytes)

        val parsed = AudioHeaderTagParser.parseHeaderBytes(out.toByteArray(), "FLAC", 40_000_000L)
        assertEquals("Nemo", parsed.title)
        assertEquals("Nightwish", parsed.artist)
        assertEquals("Once", parsed.album)
        assertEquals("Symphonic Metal", parsed.genre)
        assertEquals(2004, parsed.year)
        assertEquals(3, parsed.trackNumber)
        assertEquals(2, parsed.discNumber)
        assertEquals(276_000L, parsed.durationMs)
        assertEquals("FLAC • 24-bit", parsed.audioSpecLabel)
        assertArrayEquals(fakeJpeg, parsed.embeddedArtworkBytes)
    }

    @Test
    fun parseId3v23Header_extractsFramesAndApicArtwork() {
        val frames = ByteArrayOutputStream()
        fun addTextFrame(id: String, value: String) {
            val payload = byteArrayOf(0x03) + value.toByteArray(StandardCharsets.UTF_8)
            frames.write(id.toByteArray(StandardCharsets.ISO_8859_1))
            frames.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array())
            frames.write(byteArrayOf(0, 0))
            frames.write(payload)
        }
        addTextFrame("TIT2", "Ghost Love Score")
        addTextFrame("TPE1", "Nightwish")
        addTextFrame("TALB", "Once")
        addTextFrame("TCON", "(137)Symphonic Metal")
        addTextFrame("TYER", "2004")
        addTextFrame("TRCK", "6/11")
        addTextFrame("TPOS", "2/2")

        // APIC frame
        val fakePng = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 9, 8, 7)
        val apicPayload = ByteArrayOutputStream().apply {
            write(0x00) // ISO-8859-1
            write("image/png".toByteArray(StandardCharsets.ISO_8859_1))
            write(0x00) // MIME terminator
            write(0x03) // Front cover
            write(0x00) // empty description terminator
            write(fakePng)
        }.toByteArray()
        frames.write("APIC".toByteArray(StandardCharsets.ISO_8859_1))
        frames.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(apicPayload.size).array())
        frames.write(byteArrayOf(0, 0))
        frames.write(apicPayload)

        val frameBytes = frames.toByteArray()
        val tagSize = frameBytes.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            3, 0, 0,
            ((tagSize ushr 21) and 0x7F).toByte(),
            ((tagSize ushr 14) and 0x7F).toByte(),
            ((tagSize ushr 7) and 0x7F).toByte(),
            (tagSize and 0x7F).toByte()
        )
        val parsed = AudioHeaderTagParser.parseHeaderBytes(header + frameBytes, "MP3", 12_000_000L)
        assertEquals("Ghost Love Score", parsed.title)
        assertEquals("Nightwish", parsed.artist)
        assertEquals("Once", parsed.album)
        assertEquals("Symphonic Metal", parsed.genre)
        assertEquals(2004, parsed.year)
        assertEquals(6, parsed.trackNumber)
        assertEquals(2, parsed.discNumber)
        assertTrue(parsed.audioSpecLabel?.startsWith("MP3") == true)
        assertArrayEquals(fakePng, parsed.embeddedArtworkBytes)
    }

    @Test
    fun parseFromPathAndName_extractsDiscNumberFromFolderAndFilenamePrefix() {
        val fromFolder = AudioHeaderTagParser.parseFromPathAndName(
            fileName = "01 - Hey You.flac",
            folderPath = "Device / Music / Pink Floyd / The Wall (1979) / Disc 2",
            mimeType = "audio/flac",
            fileExtension = "flac"
        )
        assertEquals("Hey You", fromFolder.title)
        assertEquals("Pink Floyd", fromFolder.artist)
        assertEquals("The Wall", fromFolder.album)
        assertEquals(2, fromFolder.discNumber)
        assertEquals(1, fromFolder.trackNumber)
        assertEquals(1979, fromFolder.year)

        val fromFilename = AudioHeaderTagParser.parseFromPathAndName(
            fileName = "2-03 - Comfortably Numb.flac",
            folderPath = "Device / Music / Pink Floyd / The Wall",
            mimeType = "audio/flac",
            fileExtension = "flac"
        )
        assertEquals("Comfortably Numb", fromFilename.title)
        assertEquals(2, fromFilename.discNumber)
        assertEquals(3, fromFilename.trackNumber)
    }

    @Test
    fun buildAlbums_ordersDisc2AfterDisc1InsteadOfInterleavingTrackNumbers() {
        fun wallTrack(id: String, title: String, disc: Int?, trackNo: Int) = TrackEntity(
            fileId = id,
            fileName = "$title.flac",
            title = title,
            artist = "Pink Floyd",
            albumArtist = "Pink Floyd",
            album = "The Wall",
            genre = "Progressive Rock",
            year = 1979,
            trackNumber = trackNo,
            discNumber = disc,
            durationMs = 240_000L,
            sizeBytes = 20_000_000L,
            mimeType = "audio/flac",
            formatLabel = "FLAC",
            audioSpecLabel = "FLAC",
            folderId = "f1",
            folderPath = "Device / Music / Pink Floyd / The Wall",
            artworkUrl = null,
            modifiedTime = "0"
        )

        val tracks = listOf(
            wallTrack("d2t1", "Hey You", disc = 2, trackNo = 1),
            wallTrack("d1t2", "The Thin Ice", disc = 1, trackNo = 2),
            wallTrack("d2t2", "Is There Anybody Out There?", disc = 2, trackNo = 2),
            wallTrack("d1t1", "In the Flesh?", disc = 1, trackNo = 1)
        )

        val albums = CadenceRepository.buildAlbums(tracks)
        assertEquals(1, albums.size)
        val album = albums.first()
        assertTrue(album.showsDiscHeaders)
        assertEquals(2, album.discCount)
        assertEquals(listOf(1, 2), album.distinctDiscNumbers)
        assertEquals(
            listOf("In the Flesh?", "The Thin Ice", "Hey You", "Is There Anybody Out There?"),
            album.tracks.map { it.title }
        )
    }
}
