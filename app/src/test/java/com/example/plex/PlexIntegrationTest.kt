package com.example.plex

import com.example.data.local.AlbumSortOrder
import com.example.data.local.PlexAudioQuality
import com.example.data.local.TrackEntity
import com.example.data.repository.CadenceRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlexIntegrationTest {

    @Test
    fun `validateServerUrl normalizes valid http and https URLs and strips query and fragment`() {
        assertEquals(
            "http://192.168.1.50:32400",
            PlexAuthManager.validateServerUrl("  http://192.168.1.50:32400/  ")
        )
        assertEquals(
            "https://my-plex.example.com:32400",
            PlexAuthManager.validateServerUrl("https://my-plex.example.com:32400/?X-Plex-Token=abc#frag")
        )
        assertEquals(
            "https://192-168-1-50.abc123.plex.direct:32400",
            PlexAuthManager.validateServerUrl("https://192-168-1-50.abc123.plex.direct:32400/")
        )
    }

    @Test
    fun `validateServerUrl rejects unsafe schemes and embedded credentials`() {
        assertNull(PlexAuthManager.validateServerUrl(""))
        assertNull(PlexAuthManager.validateServerUrl("   "))
        assertNull(PlexAuthManager.validateServerUrl("file:///etc/passwd"))
        assertNull(PlexAuthManager.validateServerUrl("javascript:alert(1)"))
        assertNull(PlexAuthManager.validateServerUrl("content://com.example/provider"))
        assertNull(PlexAuthManager.validateServerUrl("ftp://192.168.1.10/music"))
        assertNull(PlexAuthManager.validateServerUrl("http://user:pass@192.168.1.10:32400"))
        assertNull(PlexAuthManager.validateServerUrl("https://admin@plex.example.com:32400"))
        assertNull(PlexAuthManager.validateServerUrl("192.168.1.10:32400"))
    }

    @Test
    fun `buildStreamUrl uses Direct Play for ORIGINAL and complete Universal Transcoder params for bitrate caps`() {
        val session = PlexSession(
            clientId = "kern-music-test-client",
            authToken = "acct-token",
            serverAccessToken = "srv-token-123",
            serverName = "Living Room Plex",
            serverBaseUrl = "https://192-168-1-20.plex.direct:32400"
        )
        val track = PlexTrackMetadata(
            ratingKey = "4201",
            metadataKey = "/library/metadata/4201",
            partKey = "/library/parts/9801/1700000/file.flac",
            title = "Midnight City",
            artist = "M83",
            albumArtist = "M83",
            album = "Hurry Up, We're Dreaming",
            genre = "Synthpop",
            year = 2011,
            trackNumber = 2,
            durationMs = 243000L,
            sizeBytes = 32_000_000L,
            container = "flac",
            audioCodec = "flac",
            bitrateKbps = 980,
            sampleRateHz = 44100,
            thumbPath = "/library/metadata/4200/thumb/123",
            albumThumbPath = "/library/metadata/4200/thumb/123",
            userRating = null,
            updatedAtSec = 1700000000L,
            sectionTitle = "Music"
        )

        val directUrl = PlexApiClient.buildStreamUrl(track, PlexAudioQuality.ORIGINAL, session)
        assertTrue(directUrl.startsWith("https://192-168-1-20.plex.direct:32400/library/parts/9801/1700000/file.flac"))
        assertTrue(directUrl.contains("X-Plex-Token=srv-token-123"))
        assertFalse(PlexApiClient.isPlexUniversalTranscodeUrl(directUrl))

        val transcode320 = PlexApiClient.buildStreamUrl(track, PlexAudioQuality.HIGH_320, session)
        assertTrue(PlexApiClient.isPlexUniversalTranscodeUrl(transcode320))
        assertTrue(transcode320.contains("hasMDE=1"))
        assertTrue(transcode320.contains("directPlay=0"))
        assertTrue(transcode320.contains("directStream=0"))
        assertTrue(transcode320.contains("musicBitrate=320"))
        assertTrue(transcode320.contains("maxAudioBitrate=320"))
        assertTrue(transcode320.contains("audioCodec=mp3"))
        assertTrue(transcode320.contains("X-Plex-Platform=Generic"))
        assertTrue(transcode320.contains("X-Plex-Client-Profile-Name=Generic"))
        assertTrue(transcode320.contains("X-Plex-Client-Profile-Extra="))
        assertTrue(transcode320.contains("session="))
        assertTrue(transcode320.contains("X-Plex-Token=srv-token-123"))

        // Decision & fresh session URLs share the refreshed session identifier
        val pair = PlexApiClient.buildTranscodeSessionUrls(transcode320, "fresh-session-99")
        assertNotNull(pair)
        assertTrue(pair!!.first.contains("/music/:/transcode/universal/decision"))
        assertTrue(pair.first.contains("session=fresh-session-99"))
        assertTrue(pair.second.contains("/music/:/transcode/universal/start.mp3"))
        assertTrue(pair.second.contains("session=fresh-session-99"))

        // Download URL respects selected quality (Original vs transcoded bitrate)
        val dlOriginal = PlexApiClient.buildDownloadUrl(track, session, PlexAudioQuality.ORIGINAL)
        assertTrue(dlOriginal.contains("/library/parts/9801/1700000/file.flac"))
        val dl192 = PlexApiClient.buildDownloadUrl(track, session, PlexAudioQuality.STANDARD_192)
        assertTrue(PlexApiClient.isPlexUniversalTranscodeUrl(dl192))
        assertTrue(dl192.contains("musicBitrate=192"))
    }

    @Test
    fun `parseMusicSectionsJson filters only artist music libraries`() {
        val json = """
            {
              "MediaContainer": {
                "Directory": [
                  { "key": "1", "type": "movie", "title": "Movies" },
                  { "key": "2", "type": "artist", "title": "FLAC Music" },
                  { "key": "3", "type": "show", "title": "TV Shows" },
                  { "key": "4", "type": "artist", "title": "Vinyl Rips" }
                ]
              }
            }
        """.trimIndent()

        val sections = PlexApiClient.parseMusicSectionsJson(json)
        assertEquals(2, sections.size)
        assertEquals("2", sections[0].key)
        assertEquals("FLAC Music", sections[0].title)
        assertEquals("4", sections[1].key)
        assertEquals("Vinyl Rips", sections[1].title)
    }

    @Test
    fun `parseTracksPageJson parses metadata, audio specs, and pagination totals`() {
        val json = """
            {
              "MediaContainer": {
                "size": 1,
                "totalSize": 1240,
                "Metadata": [
                  {
                    "ratingKey": "7712",
                    "key": "/library/metadata/7712",
                    "title": "Time",
                    "grandparentTitle": "Pink Floyd",
                    "parentTitle": "The Dark Side of the Moon",
                    "parentYear": 1973,
                    "index": 4,
                    "parentIndex": 2,
                    "duration": 413000,
                    "thumb": "/library/metadata/7700/thumb/111",
                    "userRating": 10.0,
                    "updatedAt": 1700001111,
                    "Genre": [{ "tag": "Progressive Rock" }],
                    "Media": [
                      {
                        "container": "flac",
                        "audioCodec": "flac",
                        "bitrate": 910,
                        "Part": [
                          {
                            "key": "/library/parts/9912/170000/time.flac",
                            "size": 45000123,
                            "Stream": [
                              { "streamType": 2, "samplingRate": 96000 }
                            ]
                          }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val page = PlexApiClient.parseTracksPageJson(json, "FLAC Music")
        assertEquals(1240, page.totalSize)
        assertEquals(1, page.tracks.size)
        val track = page.tracks.first()
        assertEquals("plex:7712", track.fileId)
        assertEquals("Time", track.title)
        assertEquals("Pink Floyd", track.artist)
        assertEquals("The Dark Side of the Moon", track.album)
        assertEquals(1973, track.year)
        assertEquals(4, track.trackNumber)
        assertEquals(2, track.discNumber)
        assertEquals("Progressive Rock", track.genre)
        assertEquals("flac", track.container)
        assertEquals(96000, track.sampleRateHz)
        assertEquals("/library/parts/9912/170000/time.flac", track.partKey)
    }

    @Test
    fun `buildSafeFileName sanitizes untrusted keys and extensions`() {
        assertEquals("plex_7712.flac", PlexDownloadManager.buildSafeFileName("7712", "FLAC"))
        assertEquals("plex_abc_123.mp3", PlexDownloadManager.buildSafeFileName("../../abc_123", "mp3"))
        assertEquals("plex_99.audio", PlexDownloadManager.buildSafeFileName("99", "../sh"))
    }

    @Test
    fun `resolveConfinedFile allows safe filenames and rejects traversal attempts`() {
        val tempDir = Files.createTempDirectory("plex_dl_test").toFile()
        try {
            val safe = PlexDownloadManager.resolveConfinedFile(tempDir, "plex_4201.flac")
            assertNotNull(safe)
            assertTrue(safe.canonicalPath.startsWith(tempDir.canonicalPath + File.separator))

            val badInputs = listOf(
                "../escape.mp3",
                "..\\escape.mp3",
                "sub/file.mp3",
                "/etc/passwd",
                "   ",
                ".."
            )
            for (bad in badInputs) {
                var threw = false
                try {
                    PlexDownloadManager.resolveConfinedFile(tempDir, bad)
                } catch (_: SecurityException) {
                    threw = true
                }
                assertTrue("Expected SecurityException for input: $bad", threw)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `buildAlbums sorts by album name or by artist name then release date`() {
        fun sampleTrack(id: String, artist: String, album: String, year: Int?) = TrackEntity(
            fileId = id,
            fileName = "$id.flac",
            title = "Track $id",
            artist = artist,
            albumArtist = artist,
            album = album,
            genre = "Rock",
            year = year,
            trackNumber = 1,
            durationMs = 200_000L,
            sizeBytes = 10_000_000L,
            mimeType = "audio/flac",
            formatLabel = "FLAC",
            audioSpecLabel = "FLAC",
            folderId = "local",
            folderPath = "Music",
            artworkUrl = null,
            modifiedTime = "0"
        )

        val tracks = listOf(
            sampleTrack("1", "Radiohead", "In Rainbows", 2007),
            sampleTrack("2", "Radiohead", "OK Computer", 1997),
            sampleTrack("3", "Radiohead", "A Moon Shaped Pool", 2016),
            sampleTrack("4", "Daft Punk", "Random Access Memories", 2013),
            sampleTrack("5", "Daft Punk", "Discovery", 2001)
        )

        val byName = CadenceRepository.buildAlbums(tracks, AlbumSortOrder.BY_NAME)
        assertEquals(
            listOf("A Moon Shaped Pool", "Discovery", "In Rainbows", "OK Computer", "Random Access Memories"),
            byName.map { it.name }
        )

        val byArtist = CadenceRepository.buildAlbums(tracks, AlbumSortOrder.BY_ARTIST)
        assertEquals(
            listOf(
                "Daft Punk" to "Discovery",
                "Daft Punk" to "Random Access Memories",
                "Radiohead" to "OK Computer",
                "Radiohead" to "In Rainbows",
                "Radiohead" to "A Moon Shaped Pool"
            ),
            byArtist.map { it.artist to it.name }
        )
    }
}
