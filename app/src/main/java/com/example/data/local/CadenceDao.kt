package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CadenceDao {
    @Query("SELECT * FROM tracks ORDER BY album COLLATE NOCASE ASC, COALESCE(discNumber, 1) ASC, COALESCE(trackNumber, 9999) ASC, title COLLATE NOCASE ASC")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks")
    suspend fun getTracksSnapshot(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE tagsEnriched = 0 OR metadataVersion < :targetVersion ORDER BY album COLLATE NOCASE ASC, COALESCE(discNumber, 1) ASC, COALESCE(trackNumber, 9999) ASC")
    suspend fun getTracksNeedingMetadataSync(
        targetVersion: Int = TrackEntity.CURRENT_METADATA_VERSION
    ): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE fileId = :fileId LIMIT 1")
    suspend fun getTrackById(fileId: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<TrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrack(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE fileId NOT IN (:activeFileIds)")
    suspend fun deleteTracksNotIn(activeFileIds: List<String>)

    @Query("DELETE FROM tracks")
    suspend fun clearTracks()

    @Query("UPDATE tracks SET isFavorite = :isFavorite WHERE fileId = :fileId")
    suspend fun setTrackFavorite(fileId: String, isFavorite: Boolean)

    @Query("UPDATE tracks SET durationMs = :durationMs WHERE fileId = :fileId AND durationMs <= 0")
    suspend fun updateTrackDurationIfMissing(fileId: String, durationMs: Long)

    @Query(
        """
        UPDATE tracks
        SET artworkUrl = :artworkUrl
        WHERE album = :album COLLATE NOCASE
          AND albumArtist = :albumArtist COLLATE NOCASE
          AND (artworkUrl IS NULL OR artworkUrl = '')
        """
    )
    suspend fun propagateArtworkToAlbum(
        album: String,
        albumArtist: String,
        artworkUrl: String
    )

    @Query("SELECT * FROM drive_folders ORDER BY isShared DESC, displayPath COLLATE NOCASE ASC")
    fun observeFolders(): Flow<List<LocalFolderEntity>>

    @Query("SELECT * FROM drive_folders")
    suspend fun getFoldersSnapshot(): List<LocalFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolders(folders: List<LocalFolderEntity>)

    @Query("UPDATE drive_folders SET isSelected = :isSelected WHERE folderId = :folderId")
    suspend fun setFolderSelected(folderId: String, isSelected: Boolean)

    @Query("DELETE FROM drive_folders")
    suspend fun clearFolders()
}
