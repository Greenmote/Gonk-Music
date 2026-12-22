package com.example.ytmusic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtMusicAuthAndParserTest {

    @Test
    fun extractSapisid_prefersSapisidThenSecureFallbacks() {
        assertEquals(
            "abc123",
            YtMusicSession.extractSapisidFromCookie("FOO=bar; SAPISID=abc123; __Secure-3PAPISID=fallback")
        )
        assertEquals(
            "fallback3p",
            YtMusicSession.extractSapisidFromCookie("FOO=bar; __Secure-3PAPISID=fallback3p; __Secure-1PAPISID=fallback1p")
        )
        assertEquals(
            "fallback1p",
            YtMusicSession.extractSapisidFromCookie("__Secure-1PAPISID=fallback1p")
        )
        assertNull(YtMusicSession.extractSapisidFromCookie("FOO=bar; BAZ=qux"))
    }

    @Test
    fun computeSapisidHash_isDeterministicAndFormattedProperly() {
        val header = YtMusicAuthManager.computeSapisidHash(
            sapisid = "test_sapisid",
            origin = "https://music.youtube.com",
            timestampSec = 1700000000L
        )
        assertTrue(header.startsWith("SAPISIDHASH 1700000000_"))
        val digestHex = header.substringAfter('_')
        assertEquals(40, digestHex.length)
        // Same inputs produce identical hash
        val header2 = YtMusicAuthManager.computeSapisidHash(
            sapisid = "test_sapisid",
            origin = "https://music.youtube.com",
            timestampSec = 1700000000L
        )
        assertEquals(header, header2)
    }

    @Test
    fun parseYtCfg_extractsPublicKeyAndVersion() {
        val html = """
            <script>
            ytcfg.set({"INNERTUBE_API_KEY":"AIzaSyPublicExampleKey","INNERTUBE_CLIENT_VERSION":"1.20260101.01.00"});
            </script>
        """.trimIndent()
        val (apiKey, version) = InnerTubeParser.parseYtCfg(html)
        assertEquals("AIzaSyPublicExampleKey", apiKey)
        assertEquals("1.20260101.01.00", version)
    }

    @Test
    fun parseDurationMs_handlesMinutesAndHours() {
        assertEquals(225_000L, InnerTubeParser.parseDurationMs("3:45"))
        assertEquals(3_723_000L, InnerTubeParser.parseDurationMs("1:02:03"))
        assertEquals(0L, InnerTubeParser.parseDurationMs(""))
        assertEquals(0L, InnerTubeParser.parseDurationMs(null))
    }

    @Test
    fun parsePlayerStream_selectsHighestBitrateAudioMp4AndReadsExpire() {
        val raw = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "expiresInSeconds": "21540",
                "adaptiveFormats": [
                  {
                    "mimeType": "video/mp4; codecs=\"avc1.4d401f\"",
                    "bitrate": 900000,
                    "url": "https://example.com/video.mp4?expire=1900000000"
                  },
                  {
                    "mimeType": "audio/webm; codecs=\"opus\"",
                    "bitrate": 160000,
                    "url": "https://example.com/audio.webm?expire=1900000000"
                  },
                  {
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 128000,
                    "approxDurationMs": "200000",
                    "url": "https://example.com/audio128.m4a?expire=1900000000"
                  },
                  {
                    "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                    "bitrate": 256000,
                    "approxDurationMs": "200000",
                    "url": "https://example.com/audio256.m4a?expire=1900000500"
                  }
                ]
              }
            }
        """.trimIndent()
        val result = InnerTubeParser.parsePlayerStream(InnerTubeParser.parseJsonObject(raw), "vid123")
        assertTrue(result.isSuccess)
        val info = result.getOrThrow()
        assertEquals("https://example.com/audio256.m4a?expire=1900000500", info.url)
        assertEquals("audio/mp4", info.mimeType)
        assertEquals(256000, info.bitrate)
        assertEquals(1900000500_000L, info.expiresAtMs)
        assertFalse(info.isExpiredOrExpiringSoon(nowMs = 1700000000_000L))
    }

    @Test
    fun parsePlayerStream_returnsFailureWhenUnplayable() {
        val raw = """
            {
              "playabilityStatus": {
                "status": "UNPLAYABLE",
                "reason": "Video unavailable"
              }
            }
        """.trimIndent()
        val result = InnerTubeParser.parsePlayerStream(InnerTubeParser.parseJsonObject(raw), "vid999")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is YtMusicException.Unplayable)
    }

    @Test
    fun parseHomeResponse_extractsShelfAndContinuation() {
        val raw = """
            {
              "contents": {
                "singleColumnBrowseResultsRenderer": {
                  "tabs": [
                    {
                      "tabRenderer": {
                        "selected": true,
                        "content": {
                          "sectionListRenderer": {
                            "contents": [
                              {
                                "musicCarouselShelfRenderer": {
                                  "header": {
                                    "musicCarouselShelfBasicHeaderRenderer": {
                                      "title": { "runs": [ { "text": "Quick picks" } ] }
                                    }
                                  },
                                  "contents": [
                                    {
                                      "musicTwoRowItemRenderer": {
                                        "title": { "runs": [ { "text": "Test Song" } ] },
                                        "subtitle": {
                                          "runs": [
                                            {
                                              "text": "Test Artist",
                                              "navigationEndpoint": {
                                                "browseEndpoint": { "browseId": "UC123456" }
                                              }
                                            }
                                          ]
                                        },
                                        "navigationEndpoint": {
                                          "watchEndpoint": { "videoId": "abcDEF12345" }
                                        }
                                      }
                                    }
                                  ]
                                }
                              }
                            ],
                            "continuations": [
                              {
                                "nextContinuationData": { "continuation": "CONT_TOKEN_1" }
                              }
                            ]
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val (shelves, continuation) = InnerTubeParser.parseHomeResponse(InnerTubeParser.parseJsonObject(raw))
        assertEquals(1, shelves.size)
        assertEquals("Quick picks", shelves[0].title)
        assertEquals(1, shelves[0].items.size)
        val item = shelves[0].items[0] as YtMusicShelfItem.Track
        assertEquals("abcDEF12345", item.track.videoId)
        assertEquals("Test Song", item.track.title)
        assertEquals("Test Artist", item.track.artistDisplay)
        assertEquals("CONT_TOKEN_1", continuation)
    }

    @Test
    fun parseSearchSuggestions_returnsDistinctStrings() {
        val raw = """
            {
              "contents": [
                {
                  "searchSuggestionsSectionRenderer": {
                    "contents": [
                      {
                        "searchSuggestionRenderer": {
                          "suggestion": { "runs": [ { "text": "daft punk" } ] },
                          "navigationEndpoint": { "searchEndpoint": { "query": "daft punk" } }
                        }
                      },
                      {
                        "searchSuggestionRenderer": {
                          "suggestion": { "runs": [ { "text": "daft punk discovery" } ] }
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
        val suggestions = InnerTubeParser.parseSearchSuggestions(InnerTubeParser.parseJsonObject(raw))
        assertNotNull(suggestions)
        assertEquals(listOf("daft punk", "daft punk discovery"), suggestions)
    }

    @Test
    fun parsePlaylistResponse_parsesPodcastMultiRowEpisodes() {
        val raw = """
            {
              "header": {
                "musicResponsiveHeaderRenderer": {
                  "title": { "runs": [ { "text": "Tech Show" } ] },
                  "subtitle": { "runs": [ { "text": "Host Name" } ] }
                }
              },
              "contents": {
                "twoColumnBrowseResultsRenderer": {
                  "secondaryContents": {
                    "sectionListRenderer": {
                      "contents": [
                        {
                          "musicShelfRenderer": {
                            "contents": [
                              {
                                "musicMultiRowListItemRenderer": {
                                  "title": { "runs": [ { "text": "Episode 1: Hello" } ] },
                                  "subtitle": { "runs": [ { "text": "10K views" }, { "text": " • " }, { "text": "42:15" } ] },
                                  "onTap": {
                                    "watchEndpoint": {
                                      "videoId": "epVideoId01",
                                      "watchEndpointMusicSupportedConfigs": {
                                        "watchEndpointMusicConfig": {
                                          "musicVideoType": "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
                                        }
                                      }
                                    }
                                  }
                                }
                              }
                            ]
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val page = InnerTubeParser.parsePlaylistResponse(InnerTubeParser.parseJsonObject(raw), "MPSPPL123")
        assertEquals("Tech Show", page.title)
        assertEquals(1, page.tracks.size)
        val ep = page.tracks[0]
        assertEquals("epVideoId01", ep.videoId)
        assertEquals("Episode 1: Hello", ep.title)
        assertEquals("Host Name", ep.artistDisplay)
        assertEquals("42:15", ep.durationText)
        assertEquals("MUSIC_VIDEO_TYPE_PODCAST_EPISODE", ep.musicVideoType)
    }

    @Test
    fun searchFilters_includePodcastsAndEpisodesWithParams() {
        assertTrue(!YtMusicSearchFilter.PODCASTS.params.isNullOrBlank())
        assertTrue(!YtMusicSearchFilter.EPISODES.params.isNullOrBlank())
    }
}
