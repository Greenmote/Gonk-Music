package com.example.ytmusic

import android.util.Log
import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/**
 * Resolves full-length, seekable YouTube Music audio streams via `MetrolistGroup/innertubex`
 * (using QuackJS cipher deobfuscation and automatic client/PO-token fallback) so playback
 * runs natively through Media3/ExoPlayer instead of the hidden YouTube IFrame WebView.
 */
class InnerTubeXStreamResolver(
    private val authManager: YtMusicAuthManager
) {
    private val httpClient: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                config {
                    connectTimeout(10, TimeUnit.SECONDS)
                    readTimeout(15, TimeUnit.SECONDS)
                    followRedirects(true)
                    followSslRedirects(true)
                }
            }
        }
    }

    private val logger = InnerTubeLogger { event ->
        Log.d(TAG, "ITX: ${event.toString().take(240)}")
    }

    private val innerTube: InnerTube by lazy {
        InnerTube(httpClient = httpClient, logger = logger)
    }

    private val extractor: InnerTubeExtractor by lazy {
        val configStore = RemotePlayerConfigStore(
            httpClient = innerTube.httpClient,
            repository = PlayerConfigRepository.disabled(),
            logger = logger
        )
        val cipher = YouTubeCipherService(innerTube.httpClient, configStore, logger = logger)
        val configParser = YtConfigParserImpl(
            httpClient = innerTube.httpClient,
            innerTube = innerTube,
            remotePlayerConfigStore = configStore,
            logger = logger,
            cipherService = cipher
        )
        InnerTubeExtractor(
            configParser = configParser,
            cipherService = cipher,
            innerTube = innerTube,
            logger = logger
        )
    }

    private val random = SecureRandom()

    @Volatile
    private var consecutiveFailures: Int = 0

    @Volatile
    private var backoffUntilMs: Long = 0L

    fun isBackedOff(): Boolean = System.currentTimeMillis() < backoffUntilMs

    fun resetBackoff() {
        consecutiveFailures = 0
        backoffUntilMs = 0L
    }

    suspend fun resolveStream(videoId: String): Result<YtMusicStreamInfo> = withContext(Dispatchers.IO) {
        if (isBackedOff()) {
            return@withContext Result.failure(
                YtMusicException.Network("InnerTubeX temporarily backed off after repeated failures.")
            )
        }
        try {
            Log.i(TAG, "Starting InnerTubeX extraction for $videoId")
            val rawCookie = authManager.currentSession().rawCookie.trim()
            innerTube.cookie = rawCookie.takeIf { it.isNotBlank() }

            val extracted = withTimeoutOrNull(EXTRACTION_TIMEOUT) {
                extractor.extract(
                    videoId = videoId,
                    hints = ContentHints(wantVideo = false),
                    excludedClients = emptySet(),
                    audioQuality = AudioQuality.HIGH,
                    clientPlaybackNonce = generateCpn()
                )
            } ?: throw YtMusicException.Network("InnerTubeX timed out or returned null for $videoId.")

            if (extracted.audioUrl.isBlank()) {
                throw YtMusicException.Unplayable("InnerTubeX returned an empty audio URL for $videoId.")
            }

            if (extracted.headers.isNotEmpty()) {
                putHeaders(extracted.audioUrl, extracted.headers)
            }

            val expiresAtMs = extracted.expiresAt?.toEpochMilliseconds()
                ?: (System.currentTimeMillis() + 5L * 60L * 60L * 1000L)

            consecutiveFailures = 0
            backoffUntilMs = 0L

            Log.i(
                TAG,
                "Resolved $videoId via InnerTubeX client=${extracted.clientName} profile=${extracted.profileId} " +
                    "itag=${extracted.itag} mime=${extracted.mimeType} bitrate=${extracted.bitrate} " +
                    "range=${extracted.requireBoundedRange}/${extracted.rangeChunkSizeBytes}"
            )

            Result.success(
                YtMusicStreamInfo(
                    videoId = extracted.videoId,
                    url = extracted.audioUrl,
                    mimeType = extracted.mimeType ?: "audio/mp4",
                    bitrate = extracted.bitrate ?: 128_000,
                    contentLength = extracted.contentLengthBytes,
                    expiresAtMs = expiresAtMs,
                    userAgent = extracted.headers["User-Agent"],
                    isPartialFallback = false
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (sre: StreamResolveException) {
            val fails = ++consecutiveFailures
            if (fails >= FAILURE_THRESHOLD_FOR_BACKOFF) {
                backoffUntilMs = System.currentTimeMillis() + FAILURE_BACKOFF_MS
            }
            Log.e(
                TAG,
                "InnerTubeX failed for $videoId: reason=${sre.reason} msg=${sre.message} diagnostics=${sre.diagnostics}"
            )
            Result.failure(sre)
        } catch (err: Throwable) {
            val fails = ++consecutiveFailures
            if (fails >= FAILURE_THRESHOLD_FOR_BACKOFF) {
                backoffUntilMs = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                Log.w(TAG, "InnerTubeX hit $fails consecutive failures; backing off for ${FAILURE_BACKOFF_MS / 1000}s")
            }
            Log.e(TAG, "InnerTubeX extraction failed for $videoId: ${err::class.java.simpleName}: ${err.message}", err)
            Result.failure(err)
        }
    }

    fun close() {
        runCatching { innerTube.close() }
        runCatching { httpClient.close() }
    }

    private fun generateCpn(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        return buildString(16) {
            repeat(16) { append(chars[random.nextInt(chars.length)]) }
        }
    }

    companion object {
        private const val TAG = "InnerTubeXResolver"
        private val EXTRACTION_TIMEOUT = 10.seconds
        private const val FAILURE_THRESHOLD_FOR_BACKOFF = 1
        private const val FAILURE_BACKOFF_MS = 5L * 60L * 1000L
        private const val MAX_HEADER_CACHE_ENTRIES = 64

        private val headersLock = Any()
        private val headersByUrl = object : LinkedHashMap<String, Map<String, String>>(MAX_HEADER_CACHE_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
                return size > MAX_HEADER_CACHE_ENTRIES
            }
        }

        private fun putHeaders(url: String, headers: Map<String, String>) = synchronized(headersLock) {
            headersByUrl[url] = headers
        }

        fun headersForUrl(url: String): Map<String, String>? = synchronized(headersLock) {
            headersByUrl[url]
        }
    }
}
