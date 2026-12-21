package com.example.plex

import android.content.Context
import com.example.plex.PlexAuthManager.Companion.applyPlexHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Thread-safe disk-backed LRU streaming cache for Plex audio streams (Direct Play & Transcoded MP3).
 *
 * - Strictly confined inside `cacheDir/plex_stream_cache` using SHA-256 cache filenames.
 * - Enforces user-configured byte limits via least-recently-used eviction.
 * - Supports proactive queue preloading (next 1–3 songs) and transparent playback cache writes.
 */
object PlexStreamCacheManager {
    private const val CACHE_DIR_NAME = "plex_stream_cache"
    private const val DEFAULT_LIMIT_BYTES = 250L * 1024L * 1024L

    private val lock = Any()
    private val inFlightKeys = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var cacheDir: File? = null

    @Volatile
    private var maxCacheBytes: Long = DEFAULT_LIMIT_BYTES

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun init(context: Context, maxBytes: Long = maxCacheBytes) {
        synchronized(lock) {
            val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            cacheDir = dir
            maxCacheBytes = maxBytes.coerceAtLeast(0L)
        }
        evictToLimitLockedSafe()
    }

    fun setMaxCacheBytes(context: Context, maxBytes: Long) {
        init(context, maxBytes)
    }

    fun getMaxCacheBytes(): Long = maxCacheBytes

    fun isEnabled(): Boolean = maxCacheBytes > 0L

    fun buildCacheKey(trackFileId: String, streamUrl: String): String {
        val qualityMarker = if (PlexApiClient.isPlexUniversalTranscodeUrl(streamUrl)) {
            val bitrate = Regex("maxAudioBitrate=(\\d+)").find(streamUrl)?.groupValues?.getOrNull(1) ?: "mp3"
            "transcode_$bitrate"
        } else {
            "original"
        }
        return sha256Hex("$trackFileId::$qualityMarker")
    }

    fun getCachedFile(cacheKey: String): File? {
        if (!isEnabled() || cacheKey.isBlank()) return null
        val dir = cacheDir ?: return null
        val safeName = sanitizeKeyToFileName(cacheKey)
        val file = runCatching { PlexDownloadManager.resolveConfinedFile(dir, safeName) }.getOrNull()
            ?: return null
        if (file.exists() && file.length() > 0L) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            return file
        }
        return null
    }

    fun hasCachedFile(cacheKey: String): Boolean = getCachedFile(cacheKey) != null

    fun createTempWriteFile(cacheKey: String): File? {
        if (!isEnabled() || cacheKey.isBlank()) return null
        val dir = cacheDir ?: return null
        if (!dir.exists()) dir.mkdirs()
        val tempName = "${sanitizeKeyToFileName(cacheKey)}.${UUID.randomUUID().toString().take(8)}.part"
        return runCatching { PlexDownloadManager.resolveConfinedFile(dir, tempName) }.getOrNull()
    }

    fun commitTempWriteFile(cacheKey: String, tempFile: File): Boolean {
        if (!isEnabled() || cacheKey.isBlank() || !tempFile.exists() || tempFile.length() <= 0L) {
            tempFile.delete()
            return false
        }
        val dir = cacheDir ?: run {
            tempFile.delete()
            return false
        }
        val finalFile = runCatching {
            PlexDownloadManager.resolveConfinedFile(dir, sanitizeKeyToFileName(cacheKey))
        }.getOrNull() ?: run {
            tempFile.delete()
            return false
        }
        synchronized(lock) {
            if (tempFile.length() > maxCacheBytes && maxCacheBytes > 0L) {
                tempFile.delete()
                return false
            }
            if (finalFile.exists()) finalFile.delete()
            val moved = tempFile.renameTo(finalFile) || run {
                runCatching { tempFile.copyTo(finalFile, overwrite = true) }.isSuccess.also {
                    tempFile.delete()
                }
            }
            if (moved) {
                runCatching { finalFile.setLastModified(System.currentTimeMillis()) }
                evictToLimitLocked()
            }
            return moved
        }
    }

    fun getTotalCachedBytes(context: Context? = null): Long {
        if (context != null && cacheDir == null) init(context)
        val dir = cacheDir ?: return 0L
        synchronized(lock) {
            return dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".cache") }
                ?.sumOf { it.length() }
                ?: 0L
        }
    }

    fun getCachedFileCount(context: Context? = null): Int {
        if (context != null && cacheDir == null) init(context)
        val dir = cacheDir ?: return 0L.toInt()
        synchronized(lock) {
            return dir.listFiles()?.count { it.isFile && it.name.endsWith(".cache") } ?: 0
        }
    }

    fun clearCache(context: Context? = null) {
        if (context != null && cacheDir == null) init(context)
        val dir = cacheDir ?: return
        synchronized(lock) {
            dir.listFiles()?.forEach { file ->
                runCatching { if (file.isFile) file.delete() }
            }
        }
    }

    /**
     * Proactively downloads a Plex audio stream into the disk cache for upcoming queue preloading.
     * Transparently executes Plex Universal Transcoder `/decision` pre-flight when needed.
     */
    suspend fun prefetchStream(
        context: Context,
        streamUrl: String,
        cacheKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (cacheDir == null) init(context)
        if (!isEnabled() || cacheKey.isBlank() || streamUrl.isBlank()) return@withContext false
        if (streamUrl.startsWith("file://") || streamUrl.startsWith("content://")) return@withContext false
        if (hasCachedFile(cacheKey)) return@withContext true
        if (!inFlightKeys.add(cacheKey)) return@withContext false

        val tempFile = createTempWriteFile(cacheKey) ?: run {
            inFlightKeys.remove(cacheKey)
            return@withContext false
        }
        try {
            val safeBase = PlexAuthManager.validateServerUrl(streamUrl.substringBefore('?'))
            if (safeBase == null) {
                tempFile.delete()
                return@withContext false
            }

            val effectiveUrl = if (PlexApiClient.isPlexUniversalTranscodeUrl(streamUrl)) {
                val freshSessionId = "gonk-pre-${UUID.randomUUID()}"
                val pair = PlexApiClient.buildTranscodeSessionUrls(streamUrl, freshSessionId)
                if (pair != null) {
                    val (decisionUrl, startUrl) = pair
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
                        httpClient.newCall(decisionReq).execute().use { it.body?.close() }
                    }
                    startUrl
                } else {
                    streamUrl
                }
            } else {
                streamUrl
            }

            val req = Request.Builder()
                .url(effectiveUrl)
                .get()
                .header("Accept", "*/*")
                .header("X-Plex-Platform", "Generic")
                .header("X-Plex-Client-Profile-Name", "Generic")
                .header("X-Plex-Product", PlexAuthManager.PLEX_PRODUCT_NAME)
                .header("X-Plex-Version", PlexAuthManager.PLEX_VERSION)
                .header("X-Plex-Device", "Android")
                .build()

            var bytesWritten = 0L
            val limit = maxCacheBytes
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    tempFile.delete()
                    return@withContext false
                }
                val body = resp.body ?: run {
                    tempFile.delete()
                    return@withContext false
                }
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            bytesWritten += read
                            if (limit > 0L && bytesWritten > limit) {
                                // Track exceeds total cache limit; abort cleanly
                                output.close()
                                tempFile.delete()
                                return@withContext false
                            }
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
            }
            commitTempWriteFile(cacheKey, tempFile)
        } catch (_: Throwable) {
            tempFile.delete()
            false
        } finally {
            inFlightKeys.remove(cacheKey)
        }
    }

    private fun evictToLimitLockedSafe() {
        synchronized(lock) {
            evictToLimitLocked()
        }
    }

    private fun evictToLimitLocked() {
        val dir = cacheDir ?: return
        val files = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".cache") }
            ?.sortedBy { it.lastModified() }
            ?: return

        if (maxCacheBytes <= 0L) {
            files.forEach { runCatching { it.delete() } }
            return
        }

        var total = files.sumOf { it.length() }
        for (file in files) {
            if (total <= maxCacheBytes) break
            val len = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                total -= len
            }
        }
    }

    private fun sanitizeKeyToFileName(cacheKey: String): String {
        val clean = cacheKey.lowercase(Locale.US).replace(Regex("[^a-f0-9]"), "").take(64)
            .ifBlank { sha256Hex(cacheKey) }
        return "$clean.cache"
    }

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { b -> "%02x".format(Locale.US, b) }
    }
}
