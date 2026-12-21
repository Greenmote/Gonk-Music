package com.example.spotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpotifyAuthAndApiTest {

    @Test
    fun pkceS256ChallengeMatchesRfc7636Vector() {
        // Official RFC 7636 Appendix B test vector
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expectedChallenge = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expectedChallenge, SpotifyAuthManager.computeS256Challenge(verifier))
    }

    @Test
    fun clientIdValidationAcceptsValidAndRejectsInvalid() {
        assertTrue(SpotifyAuthManager.isValidClientId("0123456789abcdef0123456789abcdef"))
        assertFalse(SpotifyAuthManager.isValidClientId("short"))
        assertFalse(SpotifyAuthManager.isValidClientId("invalid id with spaces 1234567890"))
        assertFalse(SpotifyAuthManager.isValidClientId("https://evil.example/id1234567890"))
    }

    @Test
    fun requiredScopesIncludeAllLibraryAndPlaybackScopes() {
        val expected = setOf(
            "user-library-read",
            "user-library-modify",
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-follow-read",
            "user-follow-modify",
            "user-read-private",
            "user-top-read",
            "user-read-recently-played",
            "streaming",
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing"
        )
        assertEquals(expected, SpotifyAuthManager.REQUIRED_SCOPE_LIST.toSet())
    }

    @Test
    fun trustedSpotifyApiUrlGuardBlocksUntrustedHostsAndSchemes() {
        assertTrue(SpotifyApiClient.isTrustedSpotifyApiUrl("https://api.spotify.com/v1/me/tracks?offset=50&limit=50"))
        assertFalse(SpotifyApiClient.isTrustedSpotifyApiUrl("http://api.spotify.com/v1/me/tracks"))
        assertFalse(SpotifyApiClient.isTrustedSpotifyApiUrl("https://evil.example.com/v1/me/tracks"))
        assertFalse(SpotifyApiClient.isTrustedSpotifyApiUrl("https://api.spotify.com.evil.com/v1/me"))
    }

    @Test
    fun spotifyUriValidationEnforcesStrictFormat() {
        assertTrue(SpotifyApiClient.isValidSpotifyUri("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))
        assertTrue(SpotifyApiClient.isValidSpotifyUri("spotify:album:1DFixLWuPkv3KT3TnV35m3"))
        assertTrue(SpotifyApiClient.isValidSpotifyUri("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
        assertFalse(SpotifyApiClient.isValidSpotifyUri("spotify:track:bad/uri?inject=1"))
        assertFalse(SpotifyApiClient.isValidSpotifyUri("javascript:alert(1)"))
    }

    @Test
    fun inAppPlaybackStateStrictlyTargetsSdkDeviceOnly() {
        val externalOnly = SpotifyPlaybackState(
            sdkDeviceId = null,
            activeDeviceId = "external_android_spotify_app_id"
        )
        assertEquals(null, externalOnly.preferredDeviceId)

        val inAppReady = SpotifyPlaybackState(
            sdkState = SpotifySdkConnectionState.READY,
            sdkDeviceId = "kern_web_sdk_device_123",
            activeDeviceId = "external_android_spotify_app_id"
        )
        assertEquals("kern_web_sdk_device_123", inAppReady.preferredDeviceId)
        assertTrue(inAppReady.isInAppSdkReady)
    }

    @Test
    fun webPlaybackSdkUsesDesktopChromeUserAgent() {
        val ua = SpotifyWebSdkController.DESKTOP_CHROME_USER_AGENT
        assertTrue(ua.contains("Chrome/"))
        assertFalse(ua.contains("Mobile", ignoreCase = true))
        assertFalse(ua.contains("Android", ignoreCase = true))
    }

    @Test
    fun spotifyTrackMapsCleanlyToUnifiedTrackEntity() {
        val track = SpotifyTrackItem(
            id = "4cOdK2wGLETKBW3PvgPWqT",
            uri = "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
            name = "Test Song",
            artists = "Artist One, Artist Two",
            primaryArtistId = "artist1",
            albumId = "album1",
            albumName = "Test Album",
            albumArtist = "Various Artists",
            albumArtUrl = "https://i.scdn.co/image/test",
            releaseYear = 2024,
            durationMs = 213_000L,
            trackNumber = 3
        )
        val entity = with(SpotifyController.Companion) {
            track.toUnifiedTrackEntity(isSaved = true, genre = "Indie")
        }
        assertTrue(entity.isSpotifyTrack)
        assertEquals("spotify:track:4cOdK2wGLETKBW3PvgPWqT", entity.fileId)
        assertEquals("Various Artists", entity.albumArtist)
        assertEquals("Test Album", entity.album)
        assertEquals(true, entity.isFavorite)
        assertEquals(2024, entity.year)
        assertEquals("Indie", entity.genre)
    }

    @Test
    fun extractTrackAlbumAndArtistIdsFromUrisParseStrictFormats() {
        assertEquals(
            "4cOdK2wGLETKBW3PvgPWqT",
            SpotifyApiClient.extractTrackIdFromUri("spotify:track:4cOdK2wGLETKBW3PvgPWqT")
        )
        assertEquals(null, SpotifyApiClient.extractTrackIdFromUri("spotify:album:1DFixLWuPkv3KT3TnV35m3"))
        assertEquals(null, SpotifyApiClient.extractTrackIdFromUri("spotify:local:artist:album:track:180"))

        assertEquals(
            "1DFixLWuPkv3KT3TnV35m3",
            SpotifyApiClient.extractAlbumIdFromUri("spotify:album:1DFixLWuPkv3KT3TnV35m3")
        )
        assertEquals(null, SpotifyApiClient.extractAlbumIdFromUri("spotify:track:4cOdK2wGLETKBW3PvgPWqT"))

        assertEquals(
            "0OdUWJ0sBjDrqHygGUXeCF",
            SpotifyApiClient.extractArtistIdFromUri("spotify:artist:0OdUWJ0sBjDrqHygGUXeCF")
        )
        assertEquals(null, SpotifyApiClient.extractArtistIdFromUri("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
    }

    @Test
    fun parseSearchResultsParsesArtistsTracksAlbumsAndPlaylists() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val client = SpotifyApiClient(SpotifyAuthManager(context))
        val rawJson = """
            {
              "artists": {
                "items": [
                  {
                    "id": "0OdUWJ0sBjDrqHygGUXeCF",
                    "uri": "spotify:artist:0OdUWJ0sBjDrqHygGUXeCF",
                    "name": "Band of Horses",
                    "followers": { "total": 1200000 },
                    "genres": ["indie rock", "folk rock"],
                    "images": [{ "url": "https://i.scdn.co/image/artist1" }]
                  }
                ]
              },
              "tracks": {
                "items": [
                  {
                    "id": "4cOdK2wGLETKBW3PvgPWqT",
                    "uri": "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
                    "type": "track",
                    "name": "The Funeral",
                    "duration_ms": 321000,
                    "track_number": 4,
                    "artists": [{ "id": "0OdUWJ0sBjDrqHygGUXeCF", "name": "Band of Horses" }],
                    "album": {
                      "id": "1DFixLWuPkv3KT3TnV35m3",
                      "name": "Everything All the Time",
                      "release_date": "2006-03-21",
                      "artists": [{ "name": "Band of Horses" }],
                      "images": [{ "url": "https://i.scdn.co/image/album1" }]
                    }
                  }
                ]
              },
              "albums": {
                "items": [
                  {
                    "id": "1DFixLWuPkv3KT3TnV35m3",
                    "uri": "spotify:album:1DFixLWuPkv3KT3TnV35m3",
                    "name": "Everything All the Time",
                    "album_type": "album",
                    "release_date": "2006-03-21",
                    "total_tracks": 10,
                    "artists": [{ "name": "Band of Horses" }],
                    "images": [{ "url": "https://i.scdn.co/image/album1" }]
                  }
                ]
              },
              "playlists": {
                "items": [
                  {
                    "id": "37i9dQZF1DXcBWIGoYBM5M",
                    "uri": "spotify:playlist:37i9dQZF1DXcBWIGoYBM5M",
                    "name": "Indie Classics",
                    "description": "Best indie tracks",
                    "owner": { "display_name": "Spotify" },
                    "tracks": { "total": 50 },
                    "images": [{ "url": "https://i.scdn.co/image/playlist1" }]
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = client.parseSearchResults(
            query = "Band of Horses",
            root = kotlinx.serialization.json.Json.parseToJsonElement(rawJson) as kotlinx.serialization.json.JsonObject
        )
        assertEquals("Band of Horses", parsed.query)
        assertEquals(1, parsed.artists.size)
        assertEquals("Band of Horses", parsed.artists.first().name)
        assertEquals(1, parsed.tracks.size)
        assertEquals("The Funeral", parsed.tracks.first().name)
        assertEquals(1, parsed.albums.size)
        assertEquals("album", parsed.albums.first().albumType)
        assertEquals("2006", parsed.albums.first().releaseYear)
        assertEquals(1, parsed.playlists.size)
        assertEquals(50, parsed.playlists.first().totalTracks)
    }

    @Test
    fun spotifyLibraryCacheRoundTripsTracksAndFavorites() = kotlinx.coroutines.runBlocking {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val cache = SpotifyLibraryCache(context)
        cache.clear()

        val savedAlbumTrack = with(SpotifyController.Companion) {
            SpotifyTrackItem(
                id = "4cOdK2wGLETKBW3PvgPWqT",
                uri = "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
                name = "Cached Song",
                artists = "Cache Artist",
                primaryArtistId = "a1",
                albumId = "al1",
                albumName = "Cache Album",
                albumArtist = "Cache Artist",
                albumArtUrl = "https://i.scdn.co/image/abc",
                releaseYear = 2023,
                durationMs = 198_000L,
                trackNumber = 2
            ).toUnifiedTrackEntity(isSaved = true, isFromSavedAlbum = true, genre = "Electronic")
        }
        val likedOnlyTrack = with(SpotifyController.Companion) {
            SpotifyTrackItem(
                id = "7GhIk7Il098yCjg4BQjzvb",
                uri = "spotify:track:7GhIk7Il098yCjg4BQjzvb",
                name = "Liked Only Song",
                artists = "One-Off Artist",
                primaryArtistId = "a2",
                albumId = "al2",
                albumName = "Unsaved Album",
                albumArtist = "One-Off Artist",
                albumArtUrl = null,
                releaseYear = 2024,
                durationMs = 180_000L,
                trackNumber = 1
            ).toUnifiedTrackEntity(isSaved = true, isFromSavedAlbum = false, genre = "Pop")
        }

        cache.save(listOf(savedAlbumTrack, likedOnlyTrack))
        val loaded = cache.load()
        assertEquals(2, loaded.size)
        val reloadedSaved = loaded.first { it.fileId == savedAlbumTrack.fileId }
        val reloadedLikedOnly = loaded.first { it.fileId == likedOnlyTrack.fileId }
        assertTrue(reloadedSaved.isSpotifyTrack)
        assertTrue(reloadedSaved.isFavorite)
        assertTrue(reloadedSaved.isIncludedInAlbumsAndArtists)
        assertEquals(2023, reloadedSaved.year)
        assertTrue(reloadedLikedOnly.isFavorite)
        assertFalse(reloadedLikedOnly.isIncludedInAlbumsAndArtists)

        cache.clear()
        assertTrue(cache.load().isEmpty())
    }

    @Test
    fun albumsAndArtistsExcludeUnsavedLikedSongAlbumsAndArtistsWithoutSavedAlbums() {
        val savedAlbumTrack = with(SpotifyController.Companion) {
            SpotifyTrackItem(
                id = "1111111111111111111111",
                uri = "spotify:track:1111111111111111111111",
                name = "Track From Saved Album",
                artists = "Saved Artist",
                primaryArtistId = "a1",
                albumId = "alb_saved",
                albumName = "Saved Full Album",
                albumArtist = "Saved Artist",
                albumArtUrl = null,
                releaseYear = 2022,
                durationMs = 200_000L,
                trackNumber = 1
            ).toUnifiedTrackEntity(isSaved = false, isFromSavedAlbum = true)
        }
        val likedFromSameArtistUnsavedAlbum = with(SpotifyController.Companion) {
            SpotifyTrackItem(
                id = "2222222222222222222222",
                uri = "spotify:track:2222222222222222222222",
                name = "Liked Single",
                artists = "Saved Artist",
                primaryArtistId = "a1",
                albumId = "alb_unsaved_same_artist",
                albumName = "Unsaved Single Album",
                albumArtist = "Saved Artist",
                albumArtUrl = null,
                releaseYear = 2024,
                durationMs = 190_000L,
                trackNumber = 1
            ).toUnifiedTrackEntity(isSaved = true, isFromSavedAlbum = false)
        }
        val likedFromOtherArtist = with(SpotifyController.Companion) {
            SpotifyTrackItem(
                id = "3333333333333333333333",
                uri = "spotify:track:3333333333333333333333",
                name = "Liked Song Only",
                artists = "No Saved Albums Artist",
                primaryArtistId = "a2",
                albumId = "alb_unsaved_other",
                albumName = "Unsaved Other Album",
                albumArtist = "No Saved Albums Artist",
                albumArtUrl = null,
                releaseYear = 2024,
                durationMs = 210_000L,
                trackNumber = 1
            ).toUnifiedTrackEntity(isSaved = true, isFromSavedAlbum = false)
        }

        val allTracks = listOf(savedAlbumTrack, likedFromSameArtistUnsavedAlbum, likedFromOtherArtist)
        val eligible = allTracks.filter { it.isIncludedInAlbumsAndArtists }
        val albums = com.example.data.repository.CadenceRepository.buildAlbums(eligible)
        val artists = com.example.data.repository.CadenceRepository.buildArtists(eligible)

        // Songs list still contains all 3 tracks
        assertEquals(3, allTracks.size)

        // Albums only contains the saved album
        assertEquals(listOf("Saved Full Album"), albums.map { it.name })

        // Artists only contains artists with >= 1 saved album, and only lists their saved albums
        assertEquals(listOf("Saved Artist"), artists.map { it.name })
        assertEquals(listOf("Saved Full Album"), artists.first().albums.map { it.name })
    }

    @Test
    fun gaplessPlaybackDefaultsToOnAndSpotifyQualityCyclesCleanly() {
        val defaults = com.example.data.local.CadenceSettings()
        assertTrue(defaults.gaplessPlaybackEnabled)
        assertEquals(com.example.data.local.SpotifyAudioQuality.AUTOMATIC, defaults.spotifyAudioQuality)

        val quality = com.example.data.local.SpotifyAudioQuality.AUTOMATIC
        assertEquals(com.example.data.local.SpotifyAudioQuality.LOW, quality.next())
        assertEquals(
            com.example.data.local.SpotifyAudioQuality.VERY_HIGH,
            com.example.data.local.SpotifyAudioQuality.fromName("VERY_HIGH")
        )
        assertEquals(
            com.example.data.local.SpotifyAudioQuality.AUTOMATIC,
            com.example.data.local.SpotifyAudioQuality.fromName("UNKNOWN")
        )
    }

    @Test
    fun androidVisualizerFftAndWaveformDecodersProduceLiveSpectrumTelemetry() {
        // Silence waveform centered at unsigned 128
        val silentWave = ByteArray(256) { 128.toByte() }
        val outWave = FloatArray(com.example.playback.AudioSpectrumFrame.WAVEFORM_SIZE)
        val silentEnergy = com.example.playback.SystemAudioVisualizerCapture.decodeAndroidVisualizerWaveform(
            silentWave,
            outWave
        )
        assertEquals(0f, silentEnergy, 0.001f)

        // Loud waveform alternating near +/-1
        val loudWave = ByteArray(256) { idx -> if (idx % 2 == 0) 240.toByte() else 16.toByte() }
        val loudEnergy = com.example.playback.SystemAudioVisualizerCapture.decodeAndroidVisualizerWaveform(
            loudWave,
            outWave
        )
        assertTrue("Expected non-zero energy for loud waveform, got $loudEnergy", loudEnergy > 0.5f)

        // Packed FFT with strong bass bin (bin 2 -> ~86 Hz at 44100 Hz / 1024 capture size)
        val bassFft = ByteArray(1024)
        bassFft[4] = 110.toByte() // bin 2 real
        bassFft[5] = 40.toByte()  // bin 2 imag
        val bassBands = FloatArray(com.example.playback.AudioSpectrumFrame.BAND_COUNT)
        com.example.playback.SystemAudioVisualizerCapture.decodeAndroidVisualizerFft(
            fft = bassFft,
            sampleRateHz = 44_100,
            outBands = bassBands
        )
        val bassAvg = bassBands.take(6).average()
        val trebleAvg = bassBands.takeLast(8).average()
        assertTrue("Expected bass bands ($bassAvg) > treble bands ($trebleAvg)", bassAvg > trebleAvg + 0.1)
    }

    @Test
    fun mergeAndDeduplicateArtistAlbumsKeepsFullDiscographyAndSortsAlbumsBeforeSingles() {
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            SpotifyApiClient.extractPlaylistIdFromUri("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M")
        )
        assertEquals(null, SpotifyApiClient.extractPlaylistIdFromUri("spotify:album:1DFixLWuPkv3KT3TnV35m3"))

        val page1 = listOf(
            SpotifyAlbumItem("a1", "spotify:album:a1", "New Single", "Artist", null, "2025", 1, albumType = "single", releaseDate = "2025-05-01"),
            SpotifyAlbumItem("a2", "spotify:album:a2", "Classic LP", "Artist", null, "1997", 10, albumType = "album", releaseDate = "1997-06-16"),
            SpotifyAlbumItem("a3", "spotify:album:a3", "Latest LP", "Artist", "https://i.scdn.co/image/1", "2024", 12, albumType = "album", releaseDate = "2024-03-01")
        )
        val page2 = listOf(
            // Regional duplicate of Classic LP with richer track count & artwork
            SpotifyAlbumItem("a2_deluxe_market", "spotify:album:a2dup", "Classic LP", "Artist", "https://i.scdn.co/image/classic", "1997", 12, albumType = "album", releaseDate = "1997-06-16"),
            SpotifyAlbumItem("a4", "spotify:album:a4", "Debut LP", "Artist", null, "1993", 11, albumType = "album", releaseDate = "1993-02-22"),
            SpotifyAlbumItem("a5", "spotify:album:a5", "Greatest Hits", "Artist", null, "2020", 18, albumType = "compilation", releaseDate = "2020-11-01")
        )

        val merged = SpotifyApiClient.mergeAndDeduplicateArtistAlbums(page1, page2)
        // 5 unique releases: 3 studio albums (newest first), 1 single, 1 compilation
        assertEquals(listOf("Latest LP", "Classic LP", "Debut LP", "New Single", "Greatest Hits"), merged.map { it.name })
        assertEquals(12, merged.first { it.name == "Classic LP" }.totalTracks)
        assertEquals("https://i.scdn.co/image/classic", merged.first { it.name == "Classic LP" }.imageUrl)
    }

    @Test
    fun reconcileSavedAlbumSetsPreservesCachedAlbumsOnFailedOrPartialSync() {
        val cachedAlbum = SpotifyAlbumItem(
            id = "alb_cached",
            uri = "spotify:album:alb_cached",
            name = "Cached LP",
            artists = "Cached Artist",
            imageUrl = null,
            releaseYear = "2020",
            totalTracks = 10
        )
        val freshAlbum = SpotifyAlbumItem(
            id = "alb_fresh",
            uri = "spotify:album:alb_fresh",
            name = "Fresh LP",
            artists = "Fresh Artist",
            imageUrl = null,
            releaseYear = "2025",
            totalTracks = 8
        )

        // Failed sync (e.g. offline launch or HTTP 429 on page 0) must NOT wipe prior saved albums
        val failed = SpotifyController.reconcileSavedAlbumSets(
            previousAlbums = listOf(cachedAlbum),
            previousTrackUris = setOf("spotify:track:1111111111111111111111"),
            previousAlbumIds = setOf("alb_cached"),
            fetchedAlbums = emptyList(),
            fetchedTrackUris = emptySet(),
            fetchedAlbumIds = emptySet(),
            fetchSucceeded = false,
            fetchComplete = false
        )
        assertEquals(listOf("alb_cached"), failed.albums.map { it.id })
        assertEquals(setOf("spotify:track:1111111111111111111111"), failed.trackUris)
        assertEquals(setOf("alb_cached"), failed.albumIds)

        // Partial sync (page 0 succeeded, page 2 failed) merges without dropping previously cached albums
        val partial = SpotifyController.reconcileSavedAlbumSets(
            previousAlbums = listOf(cachedAlbum),
            previousTrackUris = setOf("spotify:track:1111111111111111111111"),
            previousAlbumIds = setOf("alb_cached"),
            fetchedAlbums = listOf(freshAlbum),
            fetchedTrackUris = setOf("spotify:track:2222222222222222222222"),
            fetchedAlbumIds = setOf("alb_fresh"),
            fetchSucceeded = true,
            fetchComplete = false
        )
        assertEquals(setOf("alb_fresh", "alb_cached"), partial.albums.map { it.id }.toSet())
        assertEquals(
            setOf("spotify:track:1111111111111111111111", "spotify:track:2222222222222222222222"),
            partial.trackUris
        )
        assertEquals(setOf("alb_fresh", "alb_cached"), partial.albumIds)

        // Complete sync replaces authoritatively
        val complete = SpotifyController.reconcileSavedAlbumSets(
            previousAlbums = listOf(cachedAlbum),
            previousTrackUris = setOf("spotify:track:1111111111111111111111"),
            previousAlbumIds = setOf("alb_cached"),
            fetchedAlbums = listOf(freshAlbum),
            fetchedTrackUris = setOf("spotify:track:2222222222222222222222"),
            fetchedAlbumIds = setOf("alb_fresh"),
            fetchSucceeded = true,
            fetchComplete = true
        )
        assertEquals(listOf("alb_fresh"), complete.albums.map { it.id })
        assertEquals(setOf("spotify:track:2222222222222222222222"), complete.trackUris)
        assertEquals(setOf("alb_fresh"), complete.albumIds)
    }

    @Test
    fun parseSavedAlbumsPageExtractsInlineTracksWithDiscNumbersAndSupportsItemsSchema() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val client = SpotifyApiClient(SpotifyAuthManager(context))
        val rawJson = """
            {
              "total": 2,
              "next": null,
              "items": [
                {
                  "added_at": "2026-01-01T00:00:00Z",
                  "album": {
                    "id": "1DFixLWuPkv3KT3TnV35m3",
                    "uri": "spotify:album:1DFixLWuPkv3KT3TnV35m3",
                    "name": "Double Disc Classic",
                    "release_date": "1995-10-24",
                    "total_tracks": 2,
                    "artists": [{ "name": "Test Band" }],
                    "images": [{ "url": "https://i.scdn.co/image/cover1" }],
                    "tracks": {
                      "items": [
                        {
                          "id": "1111111111111111111111",
                          "uri": "spotify:track:1111111111111111111111",
                          "type": "track",
                          "name": "Disc 1 Opener",
                          "disc_number": 1,
                          "track_number": 1,
                          "duration_ms": 200000,
                          "artists": [{ "id": "artistA", "name": "Test Band" }]
                        },
                        {
                          "id": "2222222222222222222222",
                          "uri": "spotify:track:2222222222222222222222",
                          "type": "track",
                          "name": "Disc 2 Opener",
                          "disc_number": 2,
                          "track_number": 1,
                          "duration_ms": 210000,
                          "artists": [{ "id": "artistA", "name": "Test Band" }]
                        }
                      ]
                    }
                  }
                },
                {
                  "id": "2DFixLWuPkv3KT3TnV35m4",
                  "uri": "spotify:album:2DFixLWuPkv3KT3TnV35m4",
                  "name": "Alternate Schema LP",
                  "release_date": "2026-02-01",
                  "total_tracks": 1,
                  "artists": [{ "name": "Another Artist" }],
                  "images": [],
                  "items": {
                    "items": [
                      {
                        "id": "3333333333333333333333",
                        "uri": "spotify:track:3333333333333333333333",
                        "type": "track",
                        "name": "Track One",
                        "disc_number": 1,
                        "track_number": 1,
                        "duration_ms": 180000,
                        "artists": [{ "id": "artistB", "name": "Another Artist" }]
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val page = client.parseSavedAlbumsPage(
            kotlinx.serialization.json.Json.parseToJsonElement(rawJson) as kotlinx.serialization.json.JsonObject
        )
        assertEquals(2, page.items.size)
        val first = page.items[0]
        assertEquals("Double Disc Classic", first.name)
        assertEquals(2, first.inlineTracks.size)
        assertEquals(1, first.inlineTracks[0].discNumber)
        assertEquals(2, first.inlineTracks[1].discNumber)
        val second = page.items[1]
        assertEquals("Alternate Schema LP", second.name)
        assertEquals(1, second.inlineTracks.size)
        assertEquals("Track One", second.inlineTracks.first().name)
    }
}

