package com.example.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.data.repository.ScanMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Full-featured local device music scanner & metadata engine.
 *
 * Combines:
 * 1. Android MediaStore Audio (on API 33+ when READ_MEDIA_AUDIO is granted) for instant device-wide
 *    audio indexing and folder discovery.
 * 2. Storage Access Framework (SAF / OpenDocumentTree) recursive folder scanning with zero storage
 *    permissions required across all Android versions, including nested subfolders and folder cover art.
 * 3. Parallel Phase 2 metadata enrichment via MediaMetadataRetriever + binary AudioHeaderTagParser
 *    extracting exact duration, tags, audio specs (bit-depth/kbps), and embedded album artwork.
 */
class LocalMusicScanner(
    private val appContext: Context,
    private val dao: CadenceDao
) {
    companion object {
        private const val HEADER_READ_BYTES = 262_144
        private val SUPPORTED_AUDIO_EXTENSIONS = setOf(
            "flac", "mp3", "m4a", "mp4", "aac", "wav", "ogg", "opus", "alac", "aiff", "aif"
        )
        private val SUPPORTED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        private val PREFERRED_COVER_KEYWORDS = listOf("cover", "folder", "front", "album", "art", "booklet")

        fun hasAudioLibraryPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
        }
    }

    private data class DiscoveredLocalAudio(
        val id: String,
        val mediaUri: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val modifiedTime: String,
        val folderId: String,
        val folderPath: String,
        val ancestorFolderIds: Set<String>,
        val initialTitle: String?,
        val initialArtist: String?,
        val initialAlbumArtist: String?,
        val initialAlbum: String?,
        val initialGenre: String?,
        val initialYear: Int?,
        val initialTrackNumber: Int?,
        val initialDiscNumber: Int? = null,
        val initialDurationMs: Long,
        val initialArtworkUrl: String?
    )

    private data class DiscoveredLocalFolder(
        val folderId: String,
        val name: String,
        val displayPath: String,
        val parentId: String?,
        val isTreeRoot: Boolean = false
    )

    suspend fun refreshLocalFolders(treeUris: Set<String>): List<LocalFolderEntity> = withContext(Dispatchers.IO) {
        val (foldersMap, audioFiles) = discoverFoldersAndAudio(treeUris)
        persistFolders(foldersMap, audioFiles, emptySet())
    }

    suspend fun scanLocalLibrary(
        scanMode: ScanMode,
        selectedFolderIds: Set<String>,
        treeUris: Set<String>,
        onProgress: (ScanProgressUpdate) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        onProgress(ScanProgressUpdate("Scanning local storage…", 0, 0))

        val (foldersMap, audioFiles) = discoverFoldersAndAudio(treeUris)
        val updatedFolders = persistFolders(foldersMap, audioFiles, selectedFolderIds)

        val activeSelection = selectedFolderIds.ifEmpty {
            updatedFolders.filter { it.isSelected }.map { it.folderId }.toSet()
        }

        val matchingFiles = if (scanMode == ScanMode.SELECTED_FOLDERS && activeSelection.isNotEmpty()) {
            audioFiles.filter { file ->
                file.folderId in activeSelection || file.ancestorFolderIds.any { it in activeSelection }
            }
        } else {
            audioFiles
        }

        onProgress(ScanProgressUpdate("Indexing ${matchingFiles.size} local tracks…", 0, matchingFiles.size))

        val existingTracks = dao.getTracksSnapshot()
            .associateBy { it.fileId }

        val indexedTracks = matchingFiles.map { file ->
            val prev = existingTracks[file.id]
            val prevArtValid = isValidArtworkUri(prev?.artworkUrl)
            val isFreshEnriched = prev != null &&
                prev.modifiedTime == file.modifiedTime &&
                prev.tagsEnriched &&
                prev.metadataVersion >= TrackEntity.CURRENT_METADATA_VERSION &&
                prevArtValid

            if (isFreshEnriched) {
                prev.copy(
                    folderId = file.folderId,
                    folderPath = file.folderPath,
                    mediaUri = file.mediaUri,
                    artworkUrl = prev.artworkUrl ?: file.initialArtworkUrl
                )
            } else {
                val ext = file.fileName.substringAfterLast('.', "").lowercase()
                val heuristic = AudioHeaderTagParser.parseFromPathAndName(
                    fileName = file.fileName,
                    folderPath = file.folderPath,
                    mimeType = file.mimeType,
                    fileExtension = ext
                )
                val resolvedArtist = file.initialArtist
                    ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                    ?: heuristic.artist
                val resolvedAlbumArtist = file.initialAlbumArtist
                    ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                    ?: resolvedArtist
                val resolvedAlbum = file.initialAlbum
                    ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                    ?: heuristic.album
                val resolvedTitle = file.initialTitle
                    ?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
                    ?: heuristic.title

                TrackEntity(
                    fileId = file.id,
                    fileName = file.fileName,
                    title = resolvedTitle,
                    artist = resolvedArtist,
                    albumArtist = resolvedAlbumArtist,
                    album = resolvedAlbum,
                    genre = file.initialGenre?.takeIf { it.isNotBlank() } ?: "Local Audio",
                    year = file.initialYear ?: heuristic.year,
                    trackNumber = file.initialTrackNumber ?: heuristic.trackNumber,
                    discNumber = file.initialDiscNumber ?: heuristic.discNumber,
                    durationMs = file.initialDurationMs.takeIf { it > 0L } ?: (prev?.durationMs ?: 0L),
                    sizeBytes = file.sizeBytes,
                    mimeType = file.mimeType.ifBlank { "audio/*" },
                    formatLabel = heuristic.formatLabel,
                    audioSpecLabel = heuristic.audioSpecLabel,
                    folderId = file.folderId,
                    folderPath = file.folderPath,
                    artworkUrl = file.initialArtworkUrl ?: prev?.artworkUrl?.takeIf { isValidArtworkUri(it) },
                    modifiedTime = file.modifiedTime,
                    tagsEnriched = false,
                    isFavorite = prev?.isFavorite ?: false,
                    metadataVersion = 0,
                    sourceType = TrackEntity.SOURCE_LOCAL,
                    mediaUri = file.mediaUri
                )
            }
        }

        if (indexedTracks.isEmpty()) {
            dao.clearTracks()
        } else {
            dao.upsertTracks(indexedTracks)
            dao.deleteTracksNotIn(indexedTracks.map { it.fileId })
        }

        onProgress(ScanProgressUpdate("Indexed ${indexedTracks.size} local tracks", indexedTracks.size, indexedTracks.size))
        indexedTracks.size
    }

    suspend fun enrichPendingLocalTracks(
        onProgress: (ScanProgressUpdate) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val pending = dao.getTracksNeedingMetadataSync(
            targetVersion = TrackEntity.CURRENT_METADATA_VERSION
        )
        if (pending.isEmpty()) return@withContext 0

        val semaphore = Semaphore(6)
        val total = pending.size
        var completed = 0
        val lock = Any()
        val albumArtByAlbumKey = ConcurrentHashMap<String, String>()

        dao.getTracksSnapshot().forEach { t ->
            val art = t.artworkUrl
            if (isHighQualityLocalArtwork(art) && !t.album.equals("Unknown Album", ignoreCase = true)) {
                albumArtByAlbumKey.putIfAbsent(albumLookupKey(t.albumArtist, t.album), art!!)
            }
        }

        coroutineScope {
            pending.chunked(12).forEach { batch ->
                val enrichedBatch = batch.map { track ->
                    async {
                        semaphore.withPermit {
                            val updated = extractFullLocalMetadata(track, albumArtByAlbumKey)
                            val countNow = synchronized(lock) {
                                completed += 1
                                completed
                            }
                            onProgress(
                                ScanProgressUpdate(
                                    phaseLabel = "Reading local metadata & art ($countNow/$total)",
                                    processed = countNow,
                                    total = total,
                                    isEnrichingHeaders = true
                                )
                            )
                            updated
                        }
                    }
                }.awaitAll()

                dao.upsertTracks(enrichedBatch)

                enrichedBatch.forEach { t ->
                    val art = t.artworkUrl
                    if (isHighQualityLocalArtwork(art) && !t.album.equals("Unknown Album", ignoreCase = true)) {
                        dao.propagateArtworkToAlbum(
                            album = t.album,
                            albumArtist = t.albumArtist,
                            artworkUrl = art!!
                        )
                    }
                }
            }
        }
        total
    }

    private fun discoverFoldersAndAudio(
        treeUris: Set<String>
    ): Pair<Map<String, DiscoveredLocalFolder>, List<DiscoveredLocalAudio>> {
        val folders = LinkedHashMap<String, DiscoveredLocalFolder>()
        val audioByDedupKey = LinkedHashMap<String, DiscoveredLocalAudio>()

        // 1. Scan persisted SAF folders recursively (always preferred when explicitly added by user)
        treeUris.forEach { rawTreeUri ->
            runCatching {
                val treeUri = Uri.parse(rawTreeUri)
                scanSafTreeRecursive(treeUri, folders, audioByDedupKey)
            }
        }

        // 2. Scan Android MediaStore audio library when READ_MEDIA_AUDIO is granted
        if (hasAudioLibraryPermission(appContext)) {
            runCatching {
                scanMediaStoreAudio(folders, audioByDedupKey)
            }
        }

        return folders to audioByDedupKey.values.toList()
    }

    private fun scanSafTreeRecursive(
        treeUri: Uri,
        foldersOut: MutableMap<String, DiscoveredLocalFolder>,
        audioOut: MutableMap<String, DiscoveredLocalAudio>
    ) {
        val resolver = appContext.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val rootName = formatTreeRootName(rootDocId)
        val rootFolderId = "saf_tree::$treeUri"
        val rootDisplayPath = "Device / $rootName"

        foldersOut[rootFolderId] = DiscoveredLocalFolder(
            folderId = rootFolderId,
            name = rootName,
            displayPath = rootDisplayPath,
            parentId = null,
            isTreeRoot = true
        )

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        data class QueueDir(
            val docId: String,
            val folderId: String,
            val folderName: String,
            val displayPath: String,
            val ancestors: Set<String>
        )

        val queue = ArrayDeque<QueueDir>()
        queue.add(
            QueueDir(
                docId = rootDocId,
                folderId = rootFolderId,
                folderName = rootName,
                displayPath = rootDisplayPath,
                ancestors = setOf(rootFolderId)
            )
        )
        val visited = mutableSetOf<String>()

        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!visited.add(current.docId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, current.docId)
            val dirAudioEntries = mutableListOf<DiscoveredLocalAudio>()
            var bestCoverPriority = 0
            var bestCoverUri: String? = null

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        val childDocId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                        val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                        if (name.startsWith(".")) continue
                        val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            val subFolderId = "saf_dir::$treeUri::$childDocId"
                            val subPath = "${current.displayPath} / $name"
                            foldersOut[subFolderId] = DiscoveredLocalFolder(
                                folderId = subFolderId,
                                name = name,
                                displayPath = subPath,
                                parentId = current.folderId
                            )
                            queue.add(
                                QueueDir(
                                    docId = childDocId,
                                    folderId = subFolderId,
                                    folderName = name,
                                    displayPath = subPath,
                                    ancestors = current.ancestors + subFolderId
                                )
                            )
                        } else if (isSupportedAudio(name, mime)) {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                            val trackId = "local_saf_${sha256ShortHex(docUri.toString().toByteArray())}"
                            dirAudioEntries.add(
                                DiscoveredLocalAudio(
                                    id = trackId,
                                    mediaUri = docUri.toString(),
                                    fileName = name,
                                    mimeType = mime.ifBlank { guessMimeType(name) },
                                    sizeBytes = size,
                                    modifiedTime = modified.toString(),
                                    folderId = current.folderId,
                                    folderPath = current.displayPath,
                                    ancestorFolderIds = current.ancestors,
                                    initialTitle = null,
                                    initialArtist = null,
                                    initialAlbumArtist = null,
                                    initialAlbum = null,
                                    initialGenre = null,
                                    initialYear = null,
                                    initialTrackNumber = null,
                                    initialDiscNumber = null,
                                    initialDurationMs = 0L,
                                    initialArtworkUrl = null
                                )
                            )
                        } else if (isSupportedImage(name, mime) && !AudioHeaderTagParser.isGenericMusicFolder(current.folderName)) {
                            val lower = name.lowercase()
                            val priority = when {
                                lower.startsWith("cover") || lower.startsWith("folder") || lower.startsWith("front") -> 3
                                PREFERRED_COVER_KEYWORDS.any { lower.contains(it) } -> 2
                                else -> 1
                            }
                            if (priority > bestCoverPriority) {
                                bestCoverPriority = priority
                                bestCoverUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId).toString()
                            }
                        }
                    }
                }
            }

            dirAudioEntries.forEach { audio ->
                val withCover = if (bestCoverUri != null) audio.copy(initialArtworkUrl = bestCoverUri) else audio
                val dedupKey = "${withCover.fileName.lowercase()}::${withCover.sizeBytes}"
                audioOut[dedupKey] = withCover
            }
        }
    }

    private fun scanMediaStoreAudio(
        foldersOut: MutableMap<String, DiscoveredLocalFolder>,
        audioOut: MutableMap<String, DiscoveredLocalAudio>
    ) {
        val resolver = appContext.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.IS_MUSIC
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
            projectionList.add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Audio.Media.ALBUM_ARTIST)
            projectionList.add(MediaStore.Audio.Media.GENRE)
            projectionList.add(MediaStore.Audio.Media.DISC_NUMBER)
        }

        val selection = "${MediaStore.Audio.Media.SIZE} > 0"
        resolver.query(
            collection,
            projectionList.toTypedArray(),
            selection,
            null,
            "${MediaStore.Audio.Media.ALBUM} ASC, ${MediaStore.Audio.Media.TRACK} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val artistIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdIdx = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val trackIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val yearIdx = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val durIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val mimeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val modIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val isMusicIdx = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)
            val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1
            val bucketIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
            } else -1
            val albumArtistIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            } else -1
            val genreIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            } else -1
            val discIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Audio.Media.DISC_NUMBER)
            } else -1

            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx).orEmpty()
                if (name.isBlank() || name.startsWith(".")) continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                val isMusic = if (isMusicIdx >= 0) cursor.getInt(isMusicIdx) != 0 else true
                if (!isMusic && !isSupportedAudio(name, mime)) continue
                if (!isSupportedAudio(name, mime)) continue

                val id = cursor.getLong(idIdx)
                val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                val dedupKey = "${name.lowercase()}::$size"
                // Skip if already discovered via an explicit SAF folder tree
                if (audioOut.containsKey(dedupKey)) continue

                val contentUri = ContentUris.withAppendedId(collection, id)
                val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx).orEmpty() else ""
                val bucketName = if (bucketIdx >= 0) cursor.getString(bucketIdx).orEmpty() else ""
                val segments = relPath.split("/")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .ifEmpty { if (bucketName.isNotBlank()) listOf(bucketName) else listOf("Music") }

                val ancestorIds = mutableSetOf<String>()
                var parentFolderId: String? = null
                val pathBuilder = mutableListOf("Device")
                segments.forEach { seg ->
                    pathBuilder.add(seg)
                    val displayPath = pathBuilder.joinToString(" / ")
                    val fid = "ms_dir::${displayPath.lowercase()}"
                    if (!foldersOut.containsKey(fid)) {
                        foldersOut[fid] = DiscoveredLocalFolder(
                            folderId = fid,
                            name = seg,
                            displayPath = displayPath,
                            parentId = parentFolderId
                        )
                    }
                    ancestorIds.add(fid)
                    parentFolderId = fid
                }

                val leafFolderId = parentFolderId ?: "ms_dir::device"
                val leafDisplayPath = pathBuilder.joinToString(" / ")

                val rawTrackNum = if (trackIdx >= 0 && !cursor.isNull(trackIdx)) cursor.getInt(trackIdx) else 0
                val trackNum = (rawTrackNum % 1000).takeIf { it > 0 }
                val mediaStoreDisc = if (discIdx >= 0 && !cursor.isNull(discIdx)) {
                    AudioHeaderTagParser.parseDiscNumber(cursor.getString(discIdx))
                } else null
                val discNum = mediaStoreDisc ?: (rawTrackNum / 1000).takeIf { it > 0 }
                val year = if (yearIdx >= 0 && !cursor.isNull(yearIdx)) cursor.getInt(yearIdx).takeIf { it in 1900..2100 } else null
                val durationMs = if (durIdx >= 0 && !cursor.isNull(durIdx)) cursor.getLong(durIdx) else 0L
                val modified = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx).toString() else ""
                val albumId = if (albumIdIdx >= 0 && !cursor.isNull(albumIdIdx)) cursor.getLong(albumIdIdx) else -1L
                val albumArtUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId).toString()
                } else null

                audioOut[dedupKey] = DiscoveredLocalAudio(
                    id = "local_ms_$id",
                    mediaUri = contentUri.toString(),
                    fileName = name,
                    mimeType = mime.ifBlank { guessMimeType(name) },
                    sizeBytes = size,
                    modifiedTime = modified,
                    folderId = leafFolderId,
                    folderPath = leafDisplayPath,
                    ancestorFolderIds = ancestorIds,
                    initialTitle = if (titleIdx >= 0) cursor.getString(titleIdx) else null,
                    initialArtist = if (artistIdx >= 0) cursor.getString(artistIdx) else null,
                    initialAlbumArtist = if (albumArtistIdx >= 0) cursor.getString(albumArtistIdx) else null,
                    initialAlbum = if (albumIdx >= 0) cursor.getString(albumIdx) else null,
                    initialGenre = if (genreIdx >= 0) AudioHeaderTagParser.cleanId3Genre(cursor.getString(genreIdx)) else null,
                    initialYear = year,
                    initialTrackNumber = trackNum,
                    initialDiscNumber = discNum,
                    initialDurationMs = durationMs,
                    initialArtworkUrl = albumArtUri
                )
            }
        }
    }

    private suspend fun persistFolders(
        foldersMap: Map<String, DiscoveredLocalFolder>,
        audioFiles: List<DiscoveredLocalAudio>,
        selectedFolderIds: Set<String>
    ): List<LocalFolderEntity> {
        val existingFolders = dao.getFoldersSnapshot()
            .associateBy { it.folderId }

        val folderCounts = mutableMapOf<String, Int>()
        val folderSizes = mutableMapOf<String, Long>()
        audioFiles.forEach { file ->
            file.ancestorFolderIds.forEach { fid ->
                folderCounts[fid] = (folderCounts[fid] ?: 0) + 1
                folderSizes[fid] = (folderSizes[fid] ?: 0L) + file.sizeBytes
            }
        }

        val updatedFolders = foldersMap.values.map { folder ->
            val prev = existingFolders[folder.folderId]
            LocalFolderEntity(
                folderId = folder.folderId,
                name = folder.name,
                displayPath = folder.displayPath,
                parentId = folder.parentId,
                isShared = folder.isTreeRoot,
                isSelected = prev?.isSelected ?: (folder.folderId in selectedFolderIds),
                trackCount = folderCounts[folder.folderId] ?: 0,
                totalSizeBytes = folderSizes[folder.folderId] ?: 0L,
                sourceType = TrackEntity.SOURCE_LOCAL
            )
        }.sortedWith(
            compareByDescending<LocalFolderEntity> { it.trackCount > 0 }
                .thenBy { it.displayPath.lowercase() }
        )

        dao.clearFolders()
        if (updatedFolders.isNotEmpty()) {
            dao.upsertFolders(updatedFolders)
        }
        return updatedFolders
    }

    private fun extractFullLocalMetadata(
        track: TrackEntity,
        albumArtByAlbumKey: ConcurrentHashMap<String, String>
    ): TrackEntity {
        val ext = track.fileName.substringAfterLast('.', "").lowercase()
        val heuristic = AudioHeaderTagParser.parseFromPathAndName(
            fileName = track.fileName,
            folderPath = track.folderPath,
            mimeType = track.mimeType,
            fileExtension = ext
        )

        var title: String? = null
        var artist: String? = null
        var albumArtist: String? = null
        var album: String? = null
        var genre: String? = null
        var year: Int? = null
        var trackNumber: Int? = null
        var discNumber: Int? = null
        var durationMs: Long? = null
        var audioSpecLabel: String? = null
        var embeddedArtBytes: ByteArray? = null

        val uri = runCatching { Uri.parse(track.mediaUri) }.getOrNull()
        if (uri != null) {
            val retrieverParsed = extractViaLocalMediaMetadataRetriever(track, uri)
            if (retrieverParsed != null) {
                title = retrieverParsed.title
                artist = retrieverParsed.artist
                albumArtist = retrieverParsed.albumArtist
                album = retrieverParsed.album
                genre = retrieverParsed.genre
                year = retrieverParsed.year
                trackNumber = retrieverParsed.trackNumber
                discNumber = retrieverParsed.discNumber
                durationMs = retrieverParsed.durationMs
                audioSpecLabel = retrieverParsed.audioSpecLabel
                embeddedArtBytes = retrieverParsed.embeddedArtworkBytes
            }

            // Binary header supplement (catches FLAC bit depth, ID3/Vorbis/MP4 disc & track tags & art)
            val needsHeaderFallback = title.isNullOrBlank() ||
                artist.isNullOrBlank() ||
                discNumber == null ||
                (durationMs == null || durationMs <= 0L) ||
                embeddedArtBytes == null ||
                track.formatLabel == "FLAC"

            if (needsHeaderFallback) {
                val headBytes = readLocalHeaderBytes(uri)
                if (headBytes != null && headBytes.isNotEmpty()) {
                    val parsed = AudioHeaderTagParser.parseHeaderBytes(
                        bytes = headBytes,
                        formatLabel = track.formatLabel,
                        totalFileSize = track.sizeBytes
                    )
                    if (title.isNullOrBlank()) title = parsed.title
                    if (artist.isNullOrBlank()) artist = parsed.artist
                    if (albumArtist.isNullOrBlank()) albumArtist = parsed.albumArtist
                    if (album.isNullOrBlank()) album = parsed.album
                    if (genre.isNullOrBlank()) genre = parsed.genre
                    if (year == null) year = parsed.year
                    if (trackNumber == null) trackNumber = parsed.trackNumber
                    if (discNumber == null) discNumber = parsed.discNumber
                    if (durationMs == null || durationMs <= 0L) durationMs = parsed.durationMs
                    if (audioSpecLabel.isNullOrBlank() || (track.formatLabel == "FLAC" && parsed.audioSpecLabel?.contains("bit") == true)) {
                        audioSpecLabel = parsed.audioSpecLabel ?: audioSpecLabel
                    }
                    if (embeddedArtBytes == null) embeddedArtBytes = parsed.embeddedArtworkBytes
                }
            }
        }

        val resolvedArtist = artist?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            ?: track.artist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            ?: heuristic.artist
        val resolvedAlbumArtist = albumArtist?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            ?: resolvedArtist
        val resolvedAlbum = album?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            ?: track.album.takeIf { it.isNotBlank() && !it.equals("Unknown Album", ignoreCase = true) }
            ?: heuristic.album
        val resolvedTitle = title?.takeIf { it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true) }
            ?: track.title.takeIf { it.isNotBlank() }
            ?: heuristic.title
        val resolvedGenre = genre?.takeIf { it.isNotBlank() }
            ?: track.genre.takeIf { it.isNotBlank() }
            ?: "Local Audio"
        val resolvedYear = year ?: track.year ?: heuristic.year
        val resolvedTrackNumber = trackNumber ?: track.trackNumber ?: heuristic.trackNumber
        val resolvedDiscNumber = discNumber ?: track.discNumber ?: heuristic.discNumber
        val resolvedDurationMs = durationMs?.takeIf { it > 0L } ?: track.durationMs
        val resolvedSpec = audioSpecLabel?.takeIf { it.isNotBlank() } ?: heuristic.audioSpecLabel

        val cachedEmbeddedArtUri = embeddedArtBytes?.let { saveEmbeddedArtworkToCache(it) }
        val albumKey = albumLookupKey(resolvedAlbumArtist, resolvedAlbum)
        if (cachedEmbeddedArtUri != null && !resolvedAlbum.equals("Unknown Album", ignoreCase = true)) {
            albumArtByAlbumKey.putIfAbsent(albumKey, cachedEmbeddedArtUri)
        }
        val existingValidArt = track.artworkUrl?.takeIf { isValidArtworkUri(it) }
        val resolvedArtworkUrl = cachedEmbeddedArtUri
            ?: existingValidArt?.takeIf { isHighQualityLocalArtwork(it) }
            ?: albumArtByAlbumKey[albumKey]
            ?: existingValidArt

        return track.copy(
            title = resolvedTitle,
            artist = resolvedArtist,
            albumArtist = resolvedAlbumArtist,
            album = resolvedAlbum,
            genre = resolvedGenre,
            year = resolvedYear,
            trackNumber = resolvedTrackNumber,
            discNumber = resolvedDiscNumber,
            durationMs = resolvedDurationMs,
            audioSpecLabel = resolvedSpec,
            artworkUrl = resolvedArtworkUrl,
            tagsEnriched = true,
            metadataVersion = TrackEntity.CURRENT_METADATA_VERSION
        )
    }

    private fun extractViaLocalMediaMetadataRetriever(
        track: TrackEntity,
        uri: Uri
    ): ParsedAudioMetadata? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.takeIf { it.isNotEmpty() }
            val albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)?.trim()?.takeIf { it.isNotEmpty() }
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() }
            val genre = AudioHeaderTagParser.cleanId3Genre(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
            )
            val year = AudioHeaderTagParser.parseYear(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            )
            val trackNumber = AudioHeaderTagParser.parseTrackNumber(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
            )
            val discNumber = AudioHeaderTagParser.parseDiscNumber(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)
            )
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
            val bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
            val sampleRateHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()
            } else null
            val bitsPerSample = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
            } else null

            val spec = when (track.formatLabel) {
                "FLAC", "WAV" -> when {
                    bitsPerSample != null && bitsPerSample > 0 -> "${track.formatLabel} • ${bitsPerSample}-bit"
                    sampleRateHz != null && sampleRateHz > 0 -> "${track.formatLabel} • ${sampleRateHz / 1000} kHz"
                    else -> track.formatLabel
                }
                else -> when {
                    bitrateBps != null && bitrateBps >= 8_000L -> "${track.formatLabel} • ${bitrateBps / 1000L} kbps"
                    sampleRateHz != null && sampleRateHz > 0 -> "${track.formatLabel} • ${sampleRateHz / 1000} kHz"
                    else -> track.formatLabel
                }
            }
            val embeddedArt = runCatching { retriever.embeddedPicture }.getOrNull()?.takeIf { it.size >= 128 }

            ParsedAudioMetadata(
                title = title,
                artist = artist,
                albumArtist = albumArtist,
                album = album,
                genre = genre,
                year = year,
                trackNumber = trackNumber,
                discNumber = discNumber,
                durationMs = durationMs,
                audioSpecLabel = spec,
                embeddedArtworkBytes = embeddedArt
            )
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readLocalHeaderBytes(uri: Uri): ByteArray? {
        return try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(HEADER_READ_BYTES)
                var totalRead = 0
                while (totalRead < buffer.size) {
                    val read = stream.read(buffer, totalRead, buffer.size - totalRead)
                    if (read <= 0) break
                    totalRead += read
                }
                if (totalRead > 0) buffer.copyOf(totalRead) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun saveEmbeddedArtworkToCache(bytes: ByteArray): String? {
        if (bytes.size < 128) return null
        return try {
            val artDir = File(appContext.cacheDir, "album_art").apply { mkdirs() }
            val hash = sha256ShortHex(bytes)
            val ext = detectImageExtension(bytes)
            val target = File(artDir, "art_$hash.$ext")
            if (!target.exists() || target.length() == 0L) {
                val tmp = File(artDir, "tmp_$hash.$ext")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(target)) {
                    target.writeBytes(bytes)
                    tmp.delete()
                }
            }
            Uri.fromFile(target).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun detectImageExtension(bytes: ByteArray): String {
        if (bytes.size >= 4 &&
            (bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1].toInt().toChar() == 'P' &&
            bytes[2].toInt().toChar() == 'N' &&
            bytes[3].toInt().toChar() == 'G'
        ) {
            return "png"
        }
        if (bytes.size >= 12 &&
            bytes[0].toInt().toChar() == 'R' &&
            bytes[1].toInt().toChar() == 'I' &&
            bytes[8].toInt().toChar() == 'W' &&
            bytes[9].toInt().toChar() == 'E'
        ) {
            return "webp"
        }
        return "jpg"
    }

    private fun formatTreeRootName(docId: String): String {
        val afterColon = docId.substringAfter(':', docId).trim('/')
        return afterColon.ifBlank { "Internal Storage" }
    }

    private fun isSupportedAudio(name: String, mime: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_AUDIO_EXTENSIONS || mime.startsWith("audio/", ignoreCase = true)
    }

    private fun isSupportedImage(name: String, mime: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in SUPPORTED_IMAGE_EXTENSIONS || mime.startsWith("image/", ignoreCase = true)
    }

    private fun guessMimeType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "flac" -> "audio/flac"
        "mp3" -> "audio/mpeg"
        "m4a", "mp4", "aac" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "opus" -> "audio/opus"
        else -> "audio/*"
    }

    private fun isValidArtworkUri(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (url.startsWith("file://")) {
            val path = Uri.parse(url).path ?: return false
            return File(path).exists()
        }
        return true
    }

    private fun isHighQualityLocalArtwork(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        if (url.startsWith("file://")) return isValidArtworkUri(url)
        return url.startsWith("content://")
    }

    private fun albumLookupKey(albumArtist: String, album: String): String =
        "${albumArtist.trim().lowercase()}::${album.trim().lowercase()}"

    private fun sha256ShortHex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(24)
        for (i in 0 until 12) {
            sb.append(String.format("%02x", digest[i]))
        }
        return sb.toString()
    }
}
