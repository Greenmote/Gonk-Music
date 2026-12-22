package com.example.ytmusic

import android.content.Context
import android.net.Uri
import com.example.data.local.TrackEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Manages offline YouTube Music audio downloads inside app-private storage
 * (`filesDir/ytmusic_downloads`) with a persistent JSON index and atomic `.tmp` writes.
 *
 * Uses bounded 1 MB HTTP Range requests with the client profile's matching User-Agent
 * because YouTube's `googlevideo.com` CDN rejects open-ended requests with HTTP 403.
 */
class YtMusicDownloadManager(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val appContext = context.applicationContext
    private val downloadsDir: File = File(appContext.filesDir, DOWNLOADS_DIR_NAME).apply { mkdirs() }
    private val indexFile: File = File(appContext.filesDir, INDEX_FILE_NAME)

    private data class DownloadedEntry(
        val trackFileId: String,
        val videoId: String,
        val fileName: String,
        val mimeType: String,
        val fileSizeBytes: Long,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val artworkUrl: String
    )

    private val lock = Any()
    private val entries = linkedMapOf<String, DownloadedEntry>()

    init {
        loadIndexLocked()
    }

    fun getDownloadedTrackIds(): Set<String> = synchronized(lock) {
        pruneMissingFilesLocked()
        entries.keys.toSet()
    }

    fun getLocalFileUri(trackFileId: String): String? = synchronized(lock) {
        val entry = entries[trackFileId] ?: return null
        val file = resolveSafeFile(entry.fileName)
        if (file == null || !file.exists() || file.length() <= 0L) {
            entries.remove(trackFileId)
            saveIndexLocked()
            return null
        }
        Uri.fromFile(file).toString()
    }

    fun getDownloadedTrackEntities(): List<TrackEntity> = synchronized(lock) {
        pruneMissingFilesLocked()
        entries.values.mapNotNull { entry ->
            val file = resolveSafeFile(entry.fileName) ?: return@mapNotNull null
            if (!file.exists() || file.length() <= 0L) return@mapNotNull null
            val formatLabel = when {
                entry.mimeType.contains("webm", ignoreCase = true) ||
                    entry.mimeType.contains("opus", ignoreCase = true) -> "OPUS"
                else -> "M4A"
            }
            TrackEntity(
                fileId = entry.trackFileId,
                fileName = entry.fileName,
                title = entry.title.ifBlank { entry.videoId },
                artist = entry.artist.ifBlank { "Unknown Artist" },
                albumArtist = entry.artist.ifBlank { "Unknown Artist" },
                album = entry.album,
                genre = "",
                year = null,
                trackNumber = null,
                durationMs = entry.durationMs,
                sizeBytes = entry.fileSizeBytes,
                mimeType = entry.mimeType.ifBlank { "audio/mp4" },
                formatLabel = formatLabel,
                audioSpecLabel = "Offline",
                folderId = TrackEntity.YTMUSIC_FOLDER_LIBRARY,
                folderPath = "",
                artworkUrl = entry.artworkUrl.takeIf { it.isNotBlank() },
                modifiedTime = "",
                tagsEnriched = true,
                isFavorite = false,
                metadataVersion = TrackEntity.CURRENT_METADATA_VERSION,
                sourceType = TrackEntity.SOURCE_YTMUSIC,
                mediaUri = Uri.fromFile(file).toString()
            )
        }
    }

    suspend fun downloadTrack(
        track: TrackEntity,
        stream: YtMusicStreamInfo
    ): Result<String> = withContext(Dispatchers.IO) {
        if (stream.isPartialFallback || stream.url.isBlank()) {
            return@withContext Result.failure(
                YtMusicException.Unplayable(
                    "YouTube blocked a full direct download for \"${track.title}\" (PO-token limit)."
                )
            )
        }
        val videoId = track.ytMusicVideoId ?: YtMusicTrackItem.videoIdFromFileId(track.fileId)
        val ext = when {
            stream.mimeType.contains("webm", ignoreCase = true) ||
                stream.mimeType.contains("opus", ignoreCase = true) -> "webm"
            else -> "m4a"
        }
        val safeName = "${videoId.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.$ext"
        val targetFile = resolveSafeFile(safeName)
            ?: return@withContext Result.failure(YtMusicException.Unplayable("Invalid download path."))
        val tempFile = resolveSafeFile("$safeName.tmp")
            ?: return@withContext Result.failure(YtMusicException.Unplayable("Invalid temp download path."))

        val resolvedHeaders = InnerTubeXStreamResolver.headersForUrl(stream.url).orEmpty()
        val ua = resolvedHeaders.entries
            .firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.value
            ?: stream.userAgent?.takeIf { it.isNotBlank() }
            ?: "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

        try {
            var totalLength = stream.contentLength ?: -1L
            var position = 0L
            var reachedEof = false
            FileOutputStream(tempFile).use { out ->
                while (!reachedEof) {
                    currentCoroutineContext().ensureActive()
                    val endByte = if (totalLength > 0L) {
                        minOf(position + CHUNK_SIZE_BYTES - 1L, totalLength - 1L)
                    } else {
                        position + CHUNK_SIZE_BYTES - 1L
                    }
                    if (totalLength > 0L && position >= totalLength) break

                    val reqBuilder = Request.Builder()
                        .url(stream.url)
                        .get()
                        .header("User-Agent", ua)
                        .header("Range", "bytes=$position-$endByte")
                        .header("Accept", "*/*")
                    resolvedHeaders.forEach { (k, v) ->
                        if (!k.equals("User-Agent", ignoreCase = true) && !k.equals("Range", ignoreCase = true)) {
                            reqBuilder.header(k, v)
                        }
                    }
                    val req = reqBuilder.build()

                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.code == 416) {
                            reachedEof = true
                            return@use
                        }
                        if (!resp.isSuccessful && resp.code != 206) {
                            throw YtMusicException.Unplayable(
                                if (resp.code == 403 && position > 0L) {
                                    "YouTube cut off the offline download mid-stream (HTTP 403)."
                                } else {
                                    "Offline download failed (HTTP ${resp.code})."
                                }
                            )
                        }
                        if (totalLength <= 0L) {
                            val cr = resp.header("Content-Range")
                            val parsedTotal = cr?.substringAfter('/')?.trim()?.toLongOrNull()
                            if (parsedTotal != null && parsedTotal > 0L) {
                                totalLength = parsedTotal
                            }
                        }
                        val body = resp.body ?: throw YtMusicException.Network("Empty audio response.")
                        var chunkBytes = 0L
                        val buf = ByteArray(16 * 1024)
                        body.byteStream().use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                chunkBytes += read
                            }
                        }
                        if (chunkBytes == 0L) {
                            reachedEof = true
                            return@use
                        }
                        position += chunkBytes
                        if (totalLength > 0L && position >= totalLength) {
                            reachedEof = true
                        }
                    }
                }
            }

            if (position <= 0L) {
                tempFile.delete()
                throw YtMusicException.Network("Downloaded file was empty.")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            val finalUri = Uri.fromFile(targetFile).toString()
            synchronized(lock) {
                entries[track.fileId] = DownloadedEntry(
                    trackFileId = track.fileId,
                    videoId = videoId,
                    fileName = safeName,
                    mimeType = stream.mimeType.ifBlank { "audio/mp4" },
                    fileSizeBytes = targetFile.length(),
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationMs = track.durationMs,
                    artworkUrl = track.artworkUrl.orEmpty()
                )
                saveIndexLocked()
            }
            Result.success(finalUri)
        } catch (ce: CancellationException) {
            runCatching { tempFile.delete() }
            throw ce
        } catch (err: Throwable) {
            runCatching { tempFile.delete() }
            Result.failure(err)
        }
    }

    fun removeDownload(trackFileId: String): Boolean = synchronized(lock) {
        val removed = entries.remove(trackFileId) ?: return false
        resolveSafeFile(removed.fileName)?.delete()
        saveIndexLocked()
        true
    }

    private fun resolveSafeFile(fileName: String): File? {
        if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
            return null
        }
        val baseCanonical = downloadsDir.canonicalPath
        val candidate = File(downloadsDir, fileName)
        return if (candidate.canonicalPath.startsWith(baseCanonical + File.separator)) candidate else null
    }

    private fun pruneMissingFilesLocked() {
        val iter = entries.entries.iterator()
        var dirty = false
        while (iter.hasNext()) {
            val entry = iter.next().value
            val file = resolveSafeFile(entry.fileName)
            if (file == null || !file.exists() || file.length() <= 0L) {
                iter.remove()
                dirty = true
            }
        }
        if (dirty) saveIndexLocked()
    }

    private fun loadIndexLocked() {
        entries.clear()
        if (!indexFile.exists()) return
        runCatching {
            val root = JSONObject(indexFile.readText())
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val fileName = obj.optString("fileName")
                if (fileName.isBlank()) continue
                entries[key] = DownloadedEntry(
                    trackFileId = key,
                    videoId = obj.optString("videoId"),
                    fileName = fileName,
                    mimeType = obj.optString("mimeType", "audio/mp4"),
                    fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                    title = obj.optString("title"),
                    artist = obj.optString("artist"),
                    album = obj.optString("album"),
                    durationMs = obj.optLong("durationMs", 0L),
                    artworkUrl = obj.optString("artworkUrl")
                )
            }
        }
        pruneMissingFilesLocked()
    }

    private fun saveIndexLocked() {
        runCatching {
            val root = JSONObject()
            entries.forEach { (key, entry) ->
                root.put(
                    key,
                    JSONObject()
                        .put("videoId", entry.videoId)
                        .put("fileName", entry.fileName)
                        .put("mimeType", entry.mimeType)
                        .put("fileSizeBytes", entry.fileSizeBytes)
                        .put("title", entry.title)
                        .put("artist", entry.artist)
                        .put("album", entry.album)
                        .put("durationMs", entry.durationMs)
                        .put("artworkUrl", entry.artworkUrl)
                )
            }
            val tmp = File(appContext.filesDir, "$INDEX_FILE_NAME.tmp")
            tmp.writeText(root.toString())
            if (indexFile.exists()) indexFile.delete()
            if (!tmp.renameTo(indexFile)) {
                tmp.copyTo(indexFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val DOWNLOADS_DIR_NAME = "ytmusic_downloads"
        private const val INDEX_FILE_NAME = "ytmusic_downloads_index.json"
        private const val CHUNK_SIZE_BYTES = 1_048_576L
    }
}
