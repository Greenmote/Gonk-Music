package com.example.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import com.example.MainActivity
import androidx.media3.cast.CastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.data.local.CadencePreferences
import com.example.plex.PlexApiClient
import com.example.plex.PlexAuthManager
import com.example.plex.PlexStreamCacheManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Foreground Media3 MediaSessionService for local device audio and Plex Media Server streams
 * (both Direct Play and Universal Transcoder MP3 streams) with disk stream caching and
 * pre-buffered gapless transitions.
 */
@OptIn(UnstableApi::class)
class CadencePlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PlexStreamCacheManager.init(applicationContext)
        serviceScope.launch {
            val configuredBytes = runCatching {
                CadencePreferences(applicationContext).settingsFlow.first().plexStreamCacheLimit.maxBytes
            }.getOrDefault(250L * 1024L * 1024L)
            PlexStreamCacheManager.setMaxCacheBytes(applicationContext, configuredBytes)
        }

        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("GonkMusic/1.0 (Android)")
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "X-Plex-Platform" to "Generic",
                    "X-Plex-Product" to PlexAuthManager.PLEX_PRODUCT_NAME,
                    "X-Plex-Version" to PlexAuthManager.PLEX_VERSION,
                    "X-Plex-Device" to "Android"
                )
            )
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(45_000)

        val baseDataSourceFactory = DefaultDataSource.Factory(applicationContext, httpDataSourceFactory)
        val decisionClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
        val dataSourceFactory = PlexTranscodeDataSource.Factory(baseDataSourceFactory, decisionClient)

        val extractorsFactory = DefaultExtractorsFactory()
            .setMp3ExtractorFlags(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        // Larger audio buffer (~2 min ≈ 2-3 MB) lets Wi-Fi/cellular radios burst-buffer and sleep longer
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,
                120_000,
                1_500,
                3_000
            )
            .setBackBuffer(0, false)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(AudioSpectrumProcessor()))
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        fun applyOffloadPreference(preferOffload: Boolean) {
            val offloadPrefs = androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(
                    if (preferOffload) {
                        androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                    } else {
                        androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                    }
                )
                .setIsGaplessSupportRequired(true)
                .build()
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setAudioOffloadPreferences(offloadPrefs)
                .build()
        }

        applyOffloadPreference(AudioVisualizerBridge.shouldPreferAudioOffload)
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        AudioVisualizerBridge.onOffloadPreferenceChanged = { preferOffload ->
            mainHandler.post {
                if (mediaSession?.player === player) {
                    runCatching { applyOffloadPreference(preferOffload) }
                }
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val castPlayer = CastPlayer.Builder(this)
            .setLocalPlayer(player)
            .build()

        mediaSession = MediaSession.Builder(this, castPlayer)
            .setSessionActivity(sessionPendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPlaybackPositionAsync()
        mediaSession?.player?.let { player ->
            player.playWhenReady = false
            player.pause()
            player.stop()
            player.clearMediaItems()
        }
        AudioVisualizerBridge.clear()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistCurrentPlaybackPositionAsync()
        AudioVisualizerBridge.onOffloadPreferenceChanged = null
        AudioVisualizerBridge.clear()
        mediaSession?.run {
            runCatching {
                player.playWhenReady = false
                player.stop()
                player.release()
            }
            runCatching { release() }
            mediaSession = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun persistCurrentPlaybackPositionAsync() {
        val player = mediaSession?.player ?: return
        val mediaId = player.currentMediaItem?.mediaId ?: return
        val positionMs = player.currentPosition.coerceAtLeast(0L)
        val appCtx = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                CadencePreferences(appCtx).saveLastPlaybackPosition(mediaId, positionMs)
            }
        }
    }
}

/**
 * Media3 [DataSource] wrapper that:
 * 1. Serves cached/preloaded Plex audio streams instantaneously from [PlexStreamCacheManager].
 * 2. Initializes a fresh Plex Media Decision Engine session before opening Universal Transcoder streams.
 * 3. Transparently writes full sequential Plex stream reads into the LRU disk cache on completion.
 */
@OptIn(UnstableApi::class)
private class PlexTranscodeDataSource(
    private val delegate: DataSource,
    private val decisionClient: OkHttpClient
) : DataSource {

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val decisionClient: OkHttpClient
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource {
            return PlexTranscodeDataSource(upstreamFactory.createDataSource(), decisionClient)
        }
    }

    private val transferListeners = mutableListOf<TransferListener>()
    private var activeSource: DataSource = delegate
    private var cacheKeyBeingWritten: String? = null
    private var tempCacheFile: File? = null
    private var tempOutputStream: FileOutputStream? = null
    private var tempBytesWritten: Long = 0L
    private var cacheWriteReachedEof: Boolean = false

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        delegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        cleanupTempCacheWrite(commit = false)
        val rawUrl = dataSpec.uri.toString()
        val cacheKey = dataSpec.key?.takeIf { it.isNotBlank() }
        val isHttpStream = rawUrl.startsWith("http://", ignoreCase = true) ||
            rawUrl.startsWith("https://", ignoreCase = true)

        // 1. Check disk cache first for instant playback of preloaded or previously streamed Plex tracks
        if (isHttpStream && cacheKey != null && PlexStreamCacheManager.isEnabled()) {
            val cachedFile = PlexStreamCacheManager.getCachedFile(cacheKey)
            if (cachedFile != null) {
                val fileSource = FileDataSource().apply {
                    transferListeners.forEach { addTransferListener(it) }
                }
                val fileSpec = dataSpec.buildUpon()
                    .setUri(Uri.fromFile(cachedFile))
                    .build()
                activeSource = fileSource
                return fileSource.open(fileSpec)
            }
        }

        // 2. Network stream: route googlevideo.com through a chunked YouTube DataSource
        // (YouTube rejects open-ended requests with HTTP 403; bounded Range chunks succeed with 206)
        if (rawUrl.contains("googlevideo.com", ignoreCase = true)) {
            val ytSource = ChunkedYouTubeDataSource().apply {
                transferListeners.forEach { addTransferListener(it) }
            }
            activeSource = ytSource
            return ytSource.open(dataSpec)
        }

        // 3. Network stream: initialize Plex Universal Transcoder decision if needed
        activeSource = delegate
        val specToOpen = if (PlexApiClient.isPlexUniversalTranscodeUrl(rawUrl)) {
            val freshSessionId = "gonk-play-${UUID.randomUUID()}"
            val sessionUrls = PlexApiClient.buildTranscodeSessionUrls(rawUrl, freshSessionId)
            if (sessionUrls != null) {
                val (decisionUrl, startUrl) = sessionUrls
                runCatching {
                    val decisionReq = Request.Builder()
                        .url(decisionUrl)
                        .get()
                        .header("Accept", "application/json")
                        .header("X-Plex-Platform", "Generic")
                        .header("X-Plex-Client-Profile-Name", "Generic")
                        .header("X-Plex-Product", PlexAuthManager.PLEX_PRODUCT_NAME)
                        .header("X-Plex-Version", PlexAuthManager.PLEX_VERSION)
                        .header("X-Plex-Device", "Android")
                        .build()
                    decisionClient.newCall(decisionReq).execute().use { resp ->
                        resp.body?.close()
                    }
                }
                dataSpec.buildUpon().setUri(Uri.parse(startUrl)).build()
            } else {
                dataSpec
            }
        } else {
            dataSpec
        }

        val length = delegate.open(specToOpen)

        // 3. Tee sequential full-file reads (position == 0, unbounded length) into the stream cache
        if (isHttpStream &&
            cacheKey != null &&
            dataSpec.position == 0L &&
            dataSpec.length == C.LENGTH_UNSET.toLong() &&
            PlexStreamCacheManager.isEnabled()
        ) {
            val temp = PlexStreamCacheManager.createTempWriteFile(cacheKey)
            if (temp != null) {
                runCatching {
                    tempOutputStream = FileOutputStream(temp)
                    tempCacheFile = temp
                    cacheKeyBeingWritten = cacheKey
                    tempBytesWritten = 0L
                    cacheWriteReachedEof = false
                }.onFailure {
                    temp.delete()
                }
            }
        }

        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val bytesRead = activeSource.read(buffer, offset, length)
        val out = tempOutputStream
        if (out != null) {
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                cacheWriteReachedEof = true
            } else if (bytesRead > 0) {
                val limit = PlexStreamCacheManager.getMaxCacheBytes()
                if (limit > 0L && tempBytesWritten + bytesRead <= limit) {
                    runCatching {
                        out.write(buffer, offset, bytesRead)
                        tempBytesWritten += bytesRead
                    }.onFailure {
                        cleanupTempCacheWrite(commit = false)
                    }
                } else {
                    cleanupTempCacheWrite(commit = false)
                }
            }
        }
        return bytesRead
    }

    override fun getUri(): Uri? = activeSource.uri

    override fun getResponseHeaders(): MutableMap<String, MutableList<String>> {
        return activeSource.responseHeaders
    }

    override fun close() {
        cleanupTempCacheWrite(commit = cacheWriteReachedEof)
        try {
            activeSource.close()
        } finally {
            activeSource = delegate
        }
    }

    private fun cleanupTempCacheWrite(commit: Boolean) {
        val out = tempOutputStream
        val temp = tempCacheFile
        val key = cacheKeyBeingWritten
        tempOutputStream = null
        tempCacheFile = null
        cacheKeyBeingWritten = null
        cacheWriteReachedEof = false
        tempBytesWritten = 0L

        if (out != null) {
            runCatching {
                out.flush()
                out.close()
            }
        }
        if (temp != null) {
            if (commit && key != null) {
                PlexStreamCacheManager.commitTempWriteFile(key, temp)
            } else {
                temp.delete()
            }
        }
    }
}

/**
 * Fetches YouTube `googlevideo.com` adaptive audio streams in bounded 1 MB HTTP Range chunks.
 * YouTube's CDN rejects open-ended requests (no end byte or `Range: bytes=0-`) with HTTP 403,
 * while bounded `Range: bytes=start-end` requests succeed with HTTP 206.
 */
@OptIn(UnstableApi::class)
private class ChunkedYouTubeDataSource : DataSource {
    private val transferListeners = mutableListOf<TransferListener>()
    private var chunkSource: DefaultHttpDataSource? = null
    private var baseSpec: DataSpec? = null
    private var currentUri: Uri? = null
    private var readPosition: Long = 0L
    private var totalLength: Long = C.LENGTH_UNSET.toLong()
    private var currentChunkRemaining: Long = 0L
    private var requestedRemaining: Long = C.LENGTH_UNSET.toLong()

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        close()
        baseSpec = dataSpec
        currentUri = dataSpec.uri
        readPosition = dataSpec.position
        totalLength = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull() ?: C.LENGTH_UNSET.toLong()
        requestedRemaining = dataSpec.length

        openNextChunk()

        return if (requestedRemaining != C.LENGTH_UNSET.toLong()) {
            requestedRemaining
        } else if (totalLength != C.LENGTH_UNSET.toLong()) {
            (totalLength - readPosition).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
    }

    private fun openNextChunk() {
        val spec = baseSpec ?: throw java.io.IOException("YouTube DataSource not opened.")
        chunkSource?.let { runCatching { it.close() } }

        val chunkLen = when {
            totalLength != C.LENGTH_UNSET.toLong() -> {
                val leftInFile = (totalLength - readPosition).coerceAtLeast(0L)
                if (leftInFile <= 0L) {
                    currentChunkRemaining = 0L
                    return
                }
                minOf(CHUNK_SIZE_BYTES, leftInFile)
            }
            else -> CHUNK_SIZE_BYTES
        }

        val resolvedHeaders = com.example.ytmusic.InnerTubeXStreamResolver
            .headersForUrl(spec.uri.toString())
            .orEmpty()
        val ytUserAgent = resolvedHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?: when (spec.uri.getQueryParameter("c")?.uppercase()) {
                "IOS" -> "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
                "ANDROID" -> "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"
                "ANDROID_VR" -> "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
                "ANDROID_MUSIC" -> "com.google.android.apps.youtube.music/8.05.51 (Linux; U; Android 14; en_US; Pixel 8) gzip"
                else -> "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
            }
        val extraProps = buildMap {
            put("Accept", "*/*")
            resolvedHeaders.forEach { (k, v) ->
                if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Range", ignoreCase = true)) {
                    put(k, v)
                }
            }
        }

        val source = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent(ytUserAgent)
            .setDefaultRequestProperties(extraProps)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(45_000)
            .createDataSource()
            .apply {
                transferListeners.forEach { addTransferListener(it) }
            }

        val chunkSpec = spec.buildUpon()
            .setPosition(readPosition)
            .setLength(chunkLen)
            .build()

        val openedLen = source.open(chunkSpec)
        chunkSource = source

        val contentRange = source.responseHeaders.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value
            ?.firstOrNull()
        val parsedTotal = contentRange?.substringAfter('/')?.trim()?.toLongOrNull()
        if (parsedTotal != null && parsedTotal > 0L) {
            totalLength = parsedTotal
        }
        currentChunkRemaining = if (openedLen != C.LENGTH_UNSET.toLong()) openedLen else chunkLen
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (requestedRemaining == 0L) return C.RESULT_END_OF_INPUT

        val maxRead = if (requestedRemaining != C.LENGTH_UNSET.toLong()) {
            minOf(length.toLong(), requestedRemaining).toInt()
        } else {
            length
        }

        while (true) {
            if (currentChunkRemaining <= 0L) {
                if (totalLength != C.LENGTH_UNSET.toLong() && readPosition >= totalLength) {
                    return C.RESULT_END_OF_INPUT
                }
                openNextChunk()
                if (currentChunkRemaining <= 0L) {
                    return C.RESULT_END_OF_INPUT
                }
            }

            val source = chunkSource ?: return C.RESULT_END_OF_INPUT
            val bytesRead = source.read(buffer, offset, minOf(maxRead.toLong(), currentChunkRemaining).toInt())
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                currentChunkRemaining = 0L
                if (totalLength != C.LENGTH_UNSET.toLong() && readPosition >= totalLength) {
                    return C.RESULT_END_OF_INPUT
                }
                continue
            }
            readPosition += bytesRead
            currentChunkRemaining -= bytesRead
            if (requestedRemaining != C.LENGTH_UNSET.toLong()) {
                requestedRemaining -= bytesRead
            }
            return bytesRead
        }
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        chunkSource?.let { runCatching { it.close() } }
        chunkSource = null
        currentChunkRemaining = 0L
    }

    companion object {
        private const val CHUNK_SIZE_BYTES = 1_048_576L
    }
}



