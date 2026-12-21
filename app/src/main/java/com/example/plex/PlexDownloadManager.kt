package com.example.plex

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.data.local.AudioHeaderTagParser
import com.example.data.local.PlexAudioQuality
import com.example.data.local.PlexDownloadFormat
import com.example.plex.PlexAuthManager.Companion.applyPlexHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Manages offline Plex audio downloads either inside app-private storage (`filesDir/plex_downloads`)
 * or in shared device Music storage (`Music/Gonk Music/<Artist>/<Album>/...` via zero-permission
 * MediaStore Scoped Storage on Android 10+ so other apps can access downloaded audio files).
 * Enforces canonical path confinement, filename sanitization, quality selection, and atomic writes.
 */
class PlexDownloadManager(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    private val appContext = context.applicationContext

    private data class DownloadedEntry(
        val fileName: String,
        val quality: PlexAudioQuality,
        val downloadFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
        val localUri: String = "",
        val isSharedStorage: Boolean = false,
        val fileSizeBytes: Long = 0L,
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val durationMs: Long = 0L,
        val formatLabel: String = "",
        val customFolderLabel: String = ""
    )

    private val downloadsDir: File = File(appContext.filesDir, DOWNLOADS_DIR_NAME).apply { mkdirs() }
    private val legacyExternalMusicDir: File? by lazy {
        appContext.getExternalFilesDir(Environment.DIRECTORY_MUSIC)?.let { base ->
            File(base, SHARED_MUSIC_FOLDER_NAME).apply { mkdirs() }
        }
    }
    private val indexFile: File = File(appContext.filesDir, INDEX_FILE_NAME)

    private val lock = Any()
    private val downloadedEntries = linkedMapOf<String, DownloadedEntry>()
    private val artworkCacheLock = Any()
    private val artworkCache = object : LinkedHashMap<String, Pair<ByteArray, String>>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<ByteArray, String>>?): Boolean {
            return size > MAX_CACHED_ARTWORKS
        }
    }

    init {
        loadIndexLocked()
    }

    data class DownloadedFileDetail(
        val trackFileId: String,
        val fileName: String,
        val localUri: String,
        val quality: PlexAudioQuality,
        val downloadFormat: PlexDownloadFormat = PlexDownloadFormat.MP3,
        val fileSizeBytes: Long,
        val isSharedStorage: Boolean,
        val storageLabel: String,
        val fallbackTitle: String,
        val fallbackArtist: String,
        val fallbackAlbum: String,
        val fallbackDurationMs: Long,
        val fallbackFormatLabel: String
    )

    fun getDownloadedTrackIds(): Set<String> = synchronized(lock) {
        pruneMissingFilesLocked()
        downloadedEntries.keys.toSet()
    }

    fun getDownloadedQuality(trackFileId: String): PlexAudioQuality? = synchronized(lock) {
        downloadedEntries[trackFileId]?.quality
    }

    fun getDownloadedFormat(trackFileId: String): PlexDownloadFormat? = synchronized(lock) {
        downloadedEntries[trackFileId]?.downloadFormat
    }

    fun isTrackInSharedStorage(trackFileId: String): Boolean = synchronized(lock) {
        downloadedEntries[trackFileId]?.isSharedStorage == true
    }

    fun getDownloadedFileDetails(): List<DownloadedFileDetail> = synchronized(lock) {
        pruneMissingFilesLocked()
        downloadedEntries.mapNotNull { (trackId, entry) ->
            val resolved = resolveEntrySizeAndUriLocked(entry) ?: return@mapNotNull null
            val (uriStr, sizeBytes) = resolved
            if (sizeBytes <= 0L) return@mapNotNull null
            DownloadedFileDetail(
                trackFileId = trackId,
                fileName = entry.fileName,
                localUri = uriStr,
                quality = entry.quality,
                downloadFormat = entry.downloadFormat,
                fileSizeBytes = sizeBytes,
                isSharedStorage = entry.isSharedStorage,
                storageLabel = if (entry.isSharedStorage) {
                    when {
                        entry.customFolderLabel.isNotBlank() ->
                            "Files on phone (${entry.customFolderLabel})"
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                            "Files on phone (Music/$SHARED_MUSIC_FOLDER_NAME)"
                        else ->
                            "Files on phone"
                    }
                } else {
                    "Saved in app"
                },
                fallbackTitle = entry.title,
                fallbackArtist = entry.artist,
                fallbackAlbum = entry.album,
                fallbackDurationMs = entry.durationMs,
                fallbackFormatLabel = entry.formatLabel
            )
        }
    }

    fun getLocalFileUri(trackFileId: String): String? = synchronized(lock) {
        val entry = downloadedEntries[trackFileId] ?: return null
        val resolved = resolveEntrySizeAndUriLocked(entry)
        if (resolved == null || resolved.second <= 0L) {
            downloadedEntries.remove(trackFileId)
            saveIndexLocked()
            return null
        }
        resolved.first
    }

    fun getTotalDownloadedBytes(): Long = synchronized(lock) {
        pruneMissingFilesLocked()
        downloadedEntries.values.sumOf { entry ->
            resolveEntrySizeAndUriLocked(entry)?.second ?: 0L
        }
    }

    suspend fun downloadTrack(
        track: PlexTrackMetadata,
        session: PlexSession,
        quality: PlexAudioQuality = PlexAudioQuality.ORIGINAL,
        format: PlexDownloadFormat = PlexDownloadFormat.MP3,
        saveToSharedStorage: Boolean = false,
        customFolderTreeUri: String? = null,
        totalAlbumTracks: Int? = null,
        onProgress: (Float?) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            downloadsDir.mkdirs()
            val freshSessionId = "kern-dl-${UUID.randomUUID()}"
            val downloadUrl = PlexApiClient.buildDownloadUrl(
                track = track,
                session = session,
                quality = quality,
                format = format,
                sessionIdOverride = freshSessionId
            )
            val safeUrl = PlexAuthManager.validateServerUrl(downloadUrl.substringBefore('?'))
            if (downloadUrl.isBlank() || safeUrl == null) {
                throw IllegalStateException("Cannot build a valid download URL for ${track.title}.")
            }

            // Initialize Plex Universal Transcoder decision when downloading a transcoded bitrate
            val effectiveDownloadUrl = if (PlexApiClient.isPlexUniversalTranscodeUrl(downloadUrl)) {
                val pair = PlexApiClient.buildTranscodeSessionUrls(downloadUrl, freshSessionId)
                if (pair != null) {
                    val (decisionUrl, startUrl) = pair
                    runCatching {
                        val decisionReq = Request.Builder()
                            .url(decisionUrl)
                            .get()
                            .applyPlexHeaders(session.clientId, session.effectiveServerToken)
                            .header("X-Plex-Platform", "Generic")
                            .header("X-Plex-Client-Profile-Name", "Generic")
                            .build()
                        httpClient.newCall(decisionReq).execute().use { resp ->
                            resp.body?.close()
                        }
                    }
                    startUrl
                } else {
                    downloadUrl
                }
            } else {
                downloadUrl
            }

            val isTranscoded = quality != PlexAudioQuality.ORIGINAL ||
                PlexApiClient.isPlexUniversalTranscodeUrl(effectiveDownloadUrl)
            var ext = if (!isTranscoded) {
                sanitizeExtension(track.container.ifBlank { track.audioCodec })
            } else {
                format.fileExtension
            }
            val tempFile = resolveConfinedFile(
                downloadsDir,
                "${buildSafeFileName(track.ratingKey, ext)}_${UUID.randomUUID()}.part"
            )

            val req = Request.Builder()
                .url(effectiveDownloadUrl)
                .get()
                .applyPlexHeaders(session.clientId, session.effectiveServerToken)
                .header("Accept", "*/*")
                .header("X-Plex-Platform", "Generic")
                .header("X-Plex-Client-Profile-Name", "Generic")
                .build()

            try {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Plex server returned HTTP ${resp.code} while downloading ${track.title}.")
                    }
                    val body = resp.body
                        ?: throw IllegalStateException("Empty audio response for ${track.title}.")
                    val contentLength = body.contentLength()
                    val expectedBytes = when {
                        contentLength > 0L -> contentLength
                        quality == PlexAudioQuality.ORIGINAL && track.sizeBytes > 0L -> track.sizeBytes
                        else -> -1L
                    }
                    if (expectedBytes > 0L) onProgress(0f) else onProgress(null)

                    var totalBytesRead = 0L
                    var lastEmittedPct = -1
                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                totalBytesRead += read
                                if (expectedBytes > 0L) {
                                    val fraction = (totalBytesRead.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f)
                                    val pct = (fraction * 100f).toInt()
                                    if (pct != lastEmittedPct) {
                                        lastEmittedPct = pct
                                        onProgress(fraction)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                    if (expectedBytes > 0L) onProgress(1f)
                }
                if (tempFile.length() <= 0L) {
                    tempFile.delete()
                    throw IllegalStateException("Downloaded file for ${track.title} was empty.")
                }

                // Plex Universal Transcoder strips original tags and cover art when transcoding.
                // Re-embed complete metadata and front-cover artwork for MP3, AAC/M4A, Opus, and OGG.
                if (isTranscoded) {
                    runCatching {
                        val artwork = fetchNormalizedArtwork(track, session)
                        val tagMetadata = Mp3TagMetadata(
                            title = track.title,
                            artist = track.artist,
                            albumArtist = track.albumArtist.ifBlank { track.artist },
                            album = track.album,
                            genre = track.genre,
                            year = track.year,
                            trackNumber = track.trackNumber,
                            totalTracks = totalAlbumTracks,
                            discNumber = track.discNumber,
                            durationMs = track.durationMs.takeIf { it > 0L },
                            artworkBytes = artwork?.first,
                            artworkMimeType = artwork?.second ?: "image/jpeg"
                        )
                        when (format) {
                            PlexDownloadFormat.MP3 -> {
                                Mp3Id3TagWriter.writeTags(tempFile, tagMetadata)
                            }
                            PlexDownloadFormat.AAC -> {
                                ext = AudioContainerTagWriter.remuxAndTagAacToM4a(tempFile, tagMetadata)
                            }
                            PlexDownloadFormat.OPUS,
                            PlexDownloadFormat.OGG_VORBIS -> {
                                AudioContainerTagWriter.writeOggTags(tempFile, tagMetadata)
                            }
                        }
                    }
                }

                val internalName = buildSafeFileName(track.ratingKey, ext)
                val downloadedSize = tempFile.length()
                val formatLabel = if (isTranscoded) {
                    format.shortLabel
                } else {
                    track.formatLabel
                }

                val customFolderLabel = if (saveToSharedStorage && !customFolderTreeUri.isNullOrBlank()) {
                    describeFolderUri(customFolderTreeUri)
                } else {
                    ""
                }

                val (storedFileName, storedUri, storedInShared) = if (saveToSharedStorage) {
                    val exported = if (!customFolderTreeUri.isNullOrBlank()) {
                        saveTempFileToSafTree(
                            treeUri = Uri.parse(customFolderTreeUri),
                            sourceFile = tempFile,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            trackNumber = track.trackNumber,
                            extension = ext
                        )
                    } else {
                        saveTempFileToSharedMusic(
                            sourceFile = tempFile,
                            title = track.title,
                            artist = track.artist,
                            albumArtist = track.albumArtist,
                            album = track.album,
                            genre = track.genre,
                            year = track.year,
                            trackNumber = track.trackNumber,
                            discNumber = track.discNumber,
                            durationMs = track.durationMs,
                            extension = ext
                        )
                    }
                    tempFile.delete()
                    Triple(exported.first, exported.second, true)
                } else {
                    val finalFile = resolveConfinedFile(downloadsDir, internalName)
                    if (finalFile.exists()) {
                        finalFile.delete()
                    }
                    if (!tempFile.renameTo(finalFile)) {
                        tempFile.copyTo(finalFile, overwrite = true)
                        tempFile.delete()
                    }
                    Triple(finalFile.name, Uri.fromFile(finalFile).toString(), false)
                }

                synchronized(lock) {
                    // Clean up previous download if path/URI changed (e.g. quality, format, or storage mode changed)
                    val previous = downloadedEntries[track.fileId]
                    if (previous != null && previous.localUri != storedUri && previous.fileName != storedFileName) {
                        deleteBackingFileLocked(previous)
                    } else if (previous != null && previous.isSharedStorage != storedInShared) {
                        deleteBackingFileLocked(previous)
                    }
                    downloadedEntries[track.fileId] = DownloadedEntry(
                        fileName = storedFileName,
                        quality = quality,
                        downloadFormat = format,
                        localUri = storedUri,
                        isSharedStorage = storedInShared,
                        fileSizeBytes = downloadedSize,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        durationMs = track.durationMs,
                        formatLabel = formatLabel,
                        customFolderLabel = customFolderLabel
                    )
                    saveIndexLocked()
                }
                storedUri
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }
    }

    /**
     * Migrates any existing app-private offline Plex downloads into shared device Music storage
     * (`Music/Gonk Music/<Artist>/<Album>/...`) so other apps can immediately discover and play them.
     * Returns the number of tracks migrated.
     */
    suspend fun migrateAppPrivateToSharedStorage(
        metaById: Map<String, PlexTrackMetadata>,
        customFolderTreeUri: String? = null,
        session: PlexSession? = null
    ): Int = withContext(Dispatchers.IO) {
        val candidates = synchronized(lock) {
            pruneMissingFilesLocked()
            downloadedEntries.entries
                .filter { !it.value.isSharedStorage }
                .map { it.key to it.value }
        }
        if (candidates.isEmpty()) return@withContext 0

        val folderLabel = if (!customFolderTreeUri.isNullOrBlank()) describeFolderUri(customFolderTreeUri) else ""
        var migratedCount = 0
        for ((trackId, entry) in candidates) {
            val sourceFile = runCatching {
                resolveConfinedFile(downloadsDir, File(entry.fileName).name)
            }.getOrNull() ?: continue
            if (!sourceFile.exists() || sourceFile.length() <= 0L) continue

            val meta = metaById[trackId]
            val title = meta?.title ?: entry.title.ifBlank { sourceFile.nameWithoutExtension }
            val artist = meta?.artist ?: entry.artist.ifBlank { "Unknown Artist" }
            val album = meta?.album ?: entry.album.ifBlank { "Offline Media" }
            val ext = sanitizeExtension(sourceFile.extension.ifBlank { "mp3" })

            // Ensure older lower-quality MP3 downloads also carry full ID3v2.3 tags & cover art when exported
            if (meta != null && entry.quality != PlexAudioQuality.ORIGINAL && ext.equals("mp3", ignoreCase = true)) {
                runCatching {
                    val headerSample = ByteArray(minOf(sourceFile.length(), 256L * 1024L).toInt())
                    FileInputStream(sourceFile).use { input ->
                        var pos = 0
                        while (pos < headerSample.size) {
                            val r = input.read(headerSample, pos, headerSample.size - pos)
                            if (r <= 0) break
                            pos += r
                        }
                    }
                    val parsed = AudioHeaderTagParser.parseHeaderBytes(headerSample, "MP3", sourceFile.length())
                    if (parsed.embeddedArtworkBytes == null || parsed.artist.isNullOrBlank()) {
                        val artwork = session?.takeIf { it.isConnected }?.let { fetchNormalizedArtwork(meta, it) }
                        Mp3Id3TagWriter.writeTags(
                            mp3File = sourceFile,
                            metadata = Mp3TagMetadata(
                                title = meta.title,
                                artist = meta.artist,
                                albumArtist = meta.albumArtist.ifBlank { meta.artist },
                                album = meta.album,
                                genre = meta.genre,
                                year = meta.year,
                                trackNumber = meta.trackNumber,
                                discNumber = meta.discNumber,
                                durationMs = meta.durationMs.takeIf { it > 0L },
                                artworkBytes = artwork?.first ?: parsed.embeddedArtworkBytes,
                                artworkMimeType = artwork?.second ?: "image/jpeg"
                            )
                        )
                    }
                }
            }

            val sizeBytes = sourceFile.length()

            val exported = runCatching {
                if (!customFolderTreeUri.isNullOrBlank()) {
                    saveTempFileToSafTree(
                        treeUri = Uri.parse(customFolderTreeUri),
                        sourceFile = sourceFile,
                        title = title,
                        artist = artist,
                        album = album,
                        trackNumber = meta?.trackNumber,
                        extension = ext
                    )
                } else {
                    saveTempFileToSharedMusic(
                        sourceFile = sourceFile,
                        title = title,
                        artist = artist,
                        albumArtist = meta?.albumArtist.orEmpty(),
                        album = album,
                        genre = meta?.genre.orEmpty(),
                        year = meta?.year,
                        trackNumber = meta?.trackNumber,
                        discNumber = meta?.discNumber,
                        durationMs = meta?.durationMs ?: entry.durationMs,
                        extension = ext
                    )
                }
            }.getOrNull() ?: continue

            synchronized(lock) {
                val current = downloadedEntries[trackId]
                if (current != null && !current.isSharedStorage) {
                    downloadedEntries[trackId] = current.copy(
                        fileName = exported.first,
                        localUri = exported.second,
                        isSharedStorage = true,
                        fileSizeBytes = sizeBytes,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = meta?.durationMs ?: current.durationMs,
                        customFolderLabel = folderLabel
                    )
                    saveIndexLocked()
                    runCatching { sourceFile.delete() }
                    migratedCount++
                }
            }
        }
        migratedCount
    }

    suspend fun removeTrackDownload(trackFileId: String): Boolean = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val entry = downloadedEntries.remove(trackFileId) ?: return@withContext false
            deleteBackingFileLocked(entry)
            saveIndexLocked()
            true
        }
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            downloadedEntries.values.forEach { entry ->
                deleteBackingFileLocked(entry)
            }
            downloadedEntries.clear()
            saveIndexLocked()
        }
    }

    private fun fetchNormalizedArtwork(
        track: PlexTrackMetadata,
        session: PlexSession
    ): Pair<ByteArray, String>? {
        val artworkUrl = PlexApiClient.buildArtworkUrl(
            thumbPath = track.thumbPath ?: track.albumThumbPath,
            session = session
        ) ?: return null

        synchronized(artworkCacheLock) {
            artworkCache[artworkUrl]?.let { return it }
        }

        return runCatching {
            val req = Request.Builder()
                .url(artworkUrl)
                .get()
                .applyPlexHeaders(session.clientId, session.effectiveServerToken)
                .header("Accept", "image/jpeg, image/png, image/*;q=0.8")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body ?: return@use null
                val rawBytes = body.byteStream().use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_ARTWORK_DOWNLOAD_BYTES) return@use null
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                } ?: return@use null
                val normalized = Mp3Id3TagWriter.normalizeArtworkForApic(rawBytes) ?: return@use null
                synchronized(artworkCacheLock) {
                    artworkCache[artworkUrl] = normalized
                }
                normalized
            }
        }.getOrNull()
    }

    private fun saveTempFileToSharedMusic(
        sourceFile: File,
        title: String,
        artist: String,
        albumArtist: String = "",
        album: String,
        genre: String = "",
        year: Int? = null,
        trackNumber: Int? = null,
        discNumber: Int? = null,
        durationMs: Long = 0L,
        extension: String
    ): Pair<String, String> {
        val cleanExt = sanitizeExtension(extension)
        val mimeType = mimeTypeForExtension(cleanExt)
        val safeArtist = sanitizeFolderSegment(artist, "Unknown Artist")
        val safeAlbum = sanitizeFolderSegment(album, "Offline Media")
        val trackPrefix = trackNumber?.takeIf { it in 1..999 }
            ?.let { String.format(Locale.US, "%02d - ", it) }
            .orEmpty()
        val safeTitle = sanitizeFolderSegment(title, "Track")
        val displayName = "${trackPrefix}${safeTitle}.$cleanExt"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativePath = "${Environment.DIRECTORY_MUSIC}/$SHARED_MUSIC_FOLDER_NAME/$safeArtist/$safeAlbum"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.TITLE, title.ifBlank { safeTitle })
                put(MediaStore.Audio.Media.ARTIST, artist.ifBlank { "Unknown Artist" })
                put(MediaStore.Audio.Media.ALBUM, album.ifBlank { "Offline Media" })
                if (year != null && year in 1000..9999) {
                    put(MediaStore.Audio.Media.YEAR, year)
                }
                if (trackNumber != null && trackNumber > 0) {
                    val mediaStoreTrack = if (discNumber != null && discNumber > 0) {
                        (discNumber * 1000) + trackNumber
                    } else {
                        trackNumber
                    }
                    put(MediaStore.Audio.Media.TRACK, mediaStoreTrack)
                }
                if (durationMs > 0L) {
                    put(MediaStore.Audio.Media.DURATION, durationMs)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val effectiveAlbumArtist = albumArtist.ifBlank { artist }.trim()
                    if (effectiveAlbumArtist.isNotEmpty()) {
                        put(MediaStore.Audio.Media.ALBUM_ARTIST, effectiveAlbumArtist)
                    }
                    if (genre.isNotBlank()) {
                        put(MediaStore.Audio.Media.GENRE, genre.trim())
                    }
                    if (discNumber != null && discNumber > 0) {
                        put(MediaStore.Audio.Media.DISC_NUMBER, discNumber.toString())
                    }
                }
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }

            val insertedUri = resolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create shared audio file in Music/$SHARED_MUSIC_FOLDER_NAME.")

            try {
                resolver.openOutputStream(insertedUri, "w")?.use { output ->
                    FileInputStream(sourceFile).use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                } ?: throw IllegalStateException("Could not open shared audio output stream.")

                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, finalizeValues, null, null)
                return displayName to insertedUri.toString()
            } catch (t: Throwable) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw t
            }
        } else {
            // Android 7-9 zero-permission external app Music directory (discoverable by file managers & players)
            val rootDir = legacyExternalMusicDir
                ?: throw IllegalStateException("External shared storage is not available on this device.")
            val artistDir = resolveConfinedSubdir(rootDir, safeArtist)
            val albumDir = resolveConfinedSubdir(artistDir, safeAlbum)
            val targetFile = resolveConfinedFile(albumDir, displayName)
            sourceFile.copyTo(targetFile, overwrite = true)
            runCatching {
                MediaScannerConnection.scanFile(
                    appContext,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(mimeType),
                    null
                )
            }
            return displayName to Uri.fromFile(targetFile).toString()
        }
    }

    private fun saveTempFileToSafTree(
        treeUri: Uri,
        sourceFile: File,
        title: String,
        artist: String,
        album: String,
        trackNumber: Int?,
        extension: String
    ): Pair<String, String> {
        val resolver = appContext.contentResolver
        val cleanExt = sanitizeExtension(extension)
        val mimeType = mimeTypeForExtension(cleanExt)
        val safeArtist = sanitizeFolderSegment(artist, "Unknown Artist")
        val safeAlbum = sanitizeFolderSegment(album, "Offline Media")
        val trackPrefix = trackNumber?.takeIf { it in 1..999 }
            ?.let { String.format(Locale.US, "%02d - ", it) }
            .orEmpty()
        val safeTitle = sanitizeFolderSegment(title, "Track")
        val displayName = "${trackPrefix}${safeTitle}.$cleanExt"

        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val artistDocId = findOrCreateSafSubdir(treeUri, rootDocId, safeArtist)
        val albumDocId = findOrCreateSafSubdir(treeUri, artistDocId, safeAlbum)
        val albumDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, albumDocId)

        // Remove any prior copy with the exact same name so we don't accumulate "(1)" duplicates
        findChildDocumentId(treeUri, albumDocId, displayName, wantDirectory = false)?.let { existingId ->
            val existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingId)
            runCatching { DocumentsContract.deleteDocument(resolver, existingUri) }
        }

        val createdUri = DocumentsContract.createDocument(resolver, albumDocUri, mimeType, displayName)
            ?: throw IllegalStateException("Could not create \"$displayName\" in the selected download folder. Please pick the folder again.")

        try {
            resolver.openOutputStream(createdUri, "w")?.use { output ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("Could not write to the selected download folder.")
            return displayName to createdUri.toString()
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            throw t
        }
    }

    private fun findOrCreateSafSubdir(treeUri: Uri, parentDocId: String, folderName: String): String {
        findChildDocumentId(treeUri, parentDocId, folderName, wantDirectory = true)?.let { return it }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val created = DocumentsContract.createDocument(
            appContext.contentResolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName
        ) ?: return parentDocId
        return DocumentsContract.getDocumentId(created)
    }

    private fun findChildDocumentId(
        treeUri: Uri,
        parentDocId: String,
        targetName: String,
        wantDirectory: Boolean
    ): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return runCatching {
            appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    if (isDir == wantDirectory && name.equals(targetName, ignoreCase = true) && idIdx >= 0) {
                        return@use cursor.getString(idIdx)
                    }
                }
                null
            }
        }.getOrNull()
    }

    private fun deleteBackingFileLocked(entry: DownloadedEntry) {
        runCatching {
            val uriStr = entry.localUri
            if (uriStr.startsWith("content://", ignoreCase = true)) {
                val uri = Uri.parse(uriStr)
                val deleted = if (DocumentsContract.isDocumentUri(appContext, uri)) {
                    runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, uri) }.getOrDefault(false)
                } else {
                    false
                }
                if (!deleted) {
                    appContext.contentResolver.delete(uri, null, null)
                }
                return
            }
            if (uriStr.startsWith("file://", ignoreCase = true)) {
                val path = Uri.parse(uriStr).path
                if (!path.isNullOrBlank()) {
                    val candidate = File(path).canonicalFile
                    if (isWithinAllowedRoots(candidate) && candidate.exists()) {
                        candidate.delete()
                    }
                    return
                }
            }
            val file = resolveConfinedFile(downloadsDir, File(entry.fileName).name)
            if (file.exists()) file.delete()
        }
    }

    private fun resolveEntrySizeAndUriLocked(entry: DownloadedEntry): Pair<String, Long>? {
        val uriStr = entry.localUri
        if (uriStr.startsWith("content://", ignoreCase = true)) {
            val uri = Uri.parse(uriStr)
            val size = queryContentUriSize(uri)
            return if (size > 0L) uriStr to size else null
        }
        if (uriStr.startsWith("file://", ignoreCase = true)) {
            val path = Uri.parse(uriStr).path
            if (!path.isNullOrBlank()) {
                val candidate = runCatching { File(path).canonicalFile }.getOrNull()
                if (candidate != null && isWithinAllowedRoots(candidate) && candidate.exists() && candidate.length() > 0L) {
                    return Uri.fromFile(candidate).toString() to candidate.length()
                }
                return null
            }
        }
        val file = runCatching { resolveConfinedFile(downloadsDir, File(entry.fileName).name) }.getOrNull()
            ?: return null
        if (!file.exists() || file.length() <= 0L) return null
        return Uri.fromFile(file).toString() to file.length()
    }

    private fun queryContentUriSize(uri: Uri): Long {
        return runCatching {
            val resolver = appContext.contentResolver
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val queried = cursor.getLong(idx)
                        if (queried > 0L) return@runCatching queried
                    }
                }
            }
            resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it > 0L } ?: 1L
            } ?: 0L
        }.getOrDefault(0L)
    }

    private fun isWithinAllowedRoots(candidate: File): Boolean {
        val canonicalCandidate = runCatching { candidate.canonicalFile.path }.getOrNull() ?: return false
        val privatePrefix = downloadsDir.canonicalFile.path + File.separator
        if (canonicalCandidate.startsWith(privatePrefix)) return true
        val externalRoot = legacyExternalMusicDir?.canonicalFile?.path
        if (!externalRoot.isNullOrBlank() && canonicalCandidate.startsWith(externalRoot + File.separator)) {
            return true
        }
        return false
    }

    private fun loadIndexLocked() {
        downloadedEntries.clear()
        if (!indexFile.exists()) return
        runCatching {
            val json = JSONObject(indexFile.readText())
            val keys = json.keys()
            while (keys.hasNext()) {
                val trackId = keys.next()
                val rawValue = json.opt(trackId)
                val parsedEntry: DownloadedEntry? = when (rawValue) {
                    is JSONObject -> {
                        val fName = rawValue.optString("file", "").trim()
                        val qualityName = rawValue.optString("quality", PlexAudioQuality.ORIGINAL.name)
                        val quality = PlexAudioQuality.entries.firstOrNull { it.name == qualityName }
                            ?: PlexAudioQuality.ORIGINAL
                        val downloadFormatName = rawValue.optString("downloadFormat", "").trim()
                        val downloadFormat = if (downloadFormatName.isNotBlank()) {
                            PlexDownloadFormat.fromName(downloadFormatName)
                        } else {
                            when (fName.substringAfterLast('.', "").lowercase(Locale.US)) {
                                "m4a", "aac" -> PlexDownloadFormat.AAC
                                "opus" -> PlexDownloadFormat.OPUS
                                "ogg" -> PlexDownloadFormat.OGG_VORBIS
                                else -> PlexDownloadFormat.MP3
                            }
                        }
                        val localUri = rawValue.optString("uri", "").trim()
                        val isShared = rawValue.optBoolean("shared", false)
                        val sizeBytes = rawValue.optLong("size", 0L).coerceAtLeast(0L)
                        val title = rawValue.optString("title", "").trim()
                        val artist = rawValue.optString("artist", "").trim()
                        val album = rawValue.optString("album", "").trim()
                        val durationMs = rawValue.optLong("durationMs", 0L).coerceAtLeast(0L)
                        val formatLabel = rawValue.optString("format", "").trim()
                        val customFolderLabel = rawValue.optString("folderLabel", "").trim()
                        if (fName.isNotBlank() || localUri.isNotBlank()) {
                            DownloadedEntry(
                                fileName = fName.ifBlank { "track.audio" },
                                quality = quality,
                                downloadFormat = downloadFormat,
                                localUri = localUri,
                                isSharedStorage = isShared,
                                fileSizeBytes = sizeBytes,
                                title = title,
                                artist = artist,
                                album = album,
                                durationMs = durationMs,
                                formatLabel = formatLabel,
                                customFolderLabel = customFolderLabel
                            )
                        } else {
                            null
                        }
                    }
                    is String -> {
                        val fName = rawValue.trim()
                        if (fName.isNotBlank()) DownloadedEntry(fName, PlexAudioQuality.ORIGINAL) else null
                    }
                    else -> null
                }
                if (trackId.isNotBlank() && parsedEntry != null) {
                    val resolved = resolveEntrySizeAndUriLocked(parsedEntry)
                    if (resolved != null && resolved.second > 0L) {
                        downloadedEntries[trackId] = parsedEntry.copy(
                            localUri = resolved.first,
                            fileSizeBytes = resolved.second
                        )
                    }
                }
            }
        }
    }

    private fun pruneMissingFilesLocked() {
        val iterator = downloadedEntries.entries.iterator()
        var changed = false
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val resolved = resolveEntrySizeAndUriLocked(entry.value)
            if (resolved == null || resolved.second <= 0L) {
                iterator.remove()
                changed = true
            }
        }
        if (changed) saveIndexLocked()
    }

    private fun saveIndexLocked() {
        runCatching {
            val obj = JSONObject()
            downloadedEntries.forEach { (trackId, entry) ->
                val itemObj = JSONObject().apply {
                    put("file", entry.fileName)
                    put("quality", entry.quality.name)
                    put("downloadFormat", entry.downloadFormat.name)
                    if (entry.localUri.isNotBlank()) put("uri", entry.localUri)
                    put("shared", entry.isSharedStorage)
                    if (entry.fileSizeBytes > 0L) put("size", entry.fileSizeBytes)
                    if (entry.title.isNotBlank()) put("title", entry.title)
                    if (entry.artist.isNotBlank()) put("artist", entry.artist)
                    if (entry.album.isNotBlank()) put("album", entry.album)
                    if (entry.durationMs > 0L) put("durationMs", entry.durationMs)
                    if (entry.formatLabel.isNotBlank()) put("format", entry.formatLabel)
                    if (entry.customFolderLabel.isNotBlank()) put("folderLabel", entry.customFolderLabel)
                }
                obj.put(trackId, itemObj)
            }
            indexFile.writeText(obj.toString())
        }
    }

    companion object {
        private const val DOWNLOADS_DIR_NAME = "plex_downloads"
        private const val INDEX_FILE_NAME = "plex_downloads_index_v1.json"
        private const val MAX_CACHED_ARTWORKS = 8
        private const val MAX_ARTWORK_DOWNLOAD_BYTES = 5 * 1024 * 1024
        const val SHARED_MUSIC_FOLDER_NAME = "Gonk Music"

        fun describeFolderUri(treeUriString: String?): String {
            if (treeUriString.isNullOrBlank()) return "Music/$SHARED_MUSIC_FOLDER_NAME"
            return runCatching {
                val uri = Uri.parse(treeUriString)
                val treeId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
                    ?: Uri.decode(uri.lastPathSegment.orEmpty())
                val cleaned = treeId.trim()
                when {
                    cleaned.startsWith("primary:", ignoreCase = true) -> {
                        val rel = cleaned.substringAfter(':').trim('/')
                        if (rel.isBlank()) "Internal Storage" else rel
                    }
                    cleaned.contains(':') -> {
                        val volume = cleaned.substringBefore(':')
                        val rel = cleaned.substringAfter(':').trim('/')
                        val prefix = if (volume.equals("home", ignoreCase = true)) "Documents" else "Storage ($volume)"
                        if (rel.isBlank()) prefix else "$prefix/$rel"
                    }
                    cleaned.isNotBlank() -> cleaned
                    else -> "Selected folder"
                }
            }.getOrDefault("Selected folder")
        }

        private val SAFE_KEY_REGEX = Regex("[^A-Za-z0-9_-]")
        private val SAFE_EXT_REGEX = Regex("[^a-z0-9]")
        private val ILLEGAL_FS_CHARS_REGEX = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        fun sanitizeExtension(rawContainer: String): String {
            val clean = SAFE_EXT_REGEX.replace(rawContainer.lowercase(Locale.US), "")
            return when (clean) {
                "mp3", "flac", "m4a", "mp4", "aac", "ogg", "opus", "wav", "alac", "aiff", "wma" -> clean
                else -> "audio"
            }
        }

        fun sanitizeFolderSegment(raw: String, fallback: String): String {
            val cleaned = ILLEGAL_FS_CHARS_REGEX.replace(raw.trim(), "_")
                .replace("..", "_")
                .trim('.', ' ', '_')
                .take(72)
            return cleaned.ifBlank { fallback }
        }

        fun mimeTypeForExtension(ext: String): String = when (ext.lowercase(Locale.US)) {
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "mp4", "aac", "alac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "opus" -> "audio/opus"
            "wav" -> "audio/wav"
            "aiff" -> "audio/aiff"
            "wma" -> "audio/x-ms-wma"
            else -> "audio/mpeg"
        }

        fun buildSafeFileName(ratingKey: String, extension: String): String {
            val cleanKey = SAFE_KEY_REGEX.replace(ratingKey.trim(), "").take(64).ifBlank { "track" }
            val cleanExt = sanitizeExtension(extension)
            return "plex_${cleanKey}.$cleanExt"
        }

        private fun resolveConfinedSubdir(parentDir: File, segment: String): File {
            val safe = sanitizeFolderSegment(segment, "Media")
            val dir = resolveConfinedFile(parentDir, safe)
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

        /**
         * Enforces strict canonical path confinement inside [baseDir] to prevent path traversal.
         */
        fun resolveConfinedFile(baseDir: File, fileName: String): File {
            if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) {
                throw SecurityException("Invalid download file name.")
            }
            val canonicalBase = baseDir.canonicalFile
            val candidate = File(canonicalBase, fileName).canonicalFile
            val expectedPrefix = canonicalBase.path + File.separator
            if (!candidate.path.startsWith(expectedPrefix)) {
                throw SecurityException("Download path escapes confined storage directory.")
            }
            return candidate
        }
    }
}
