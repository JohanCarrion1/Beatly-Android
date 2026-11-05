package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.local.entity.DownloadedTrackRow
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Upsert
    suspend fun upsert(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE trackId = :trackId")
    suspend fun delete(trackId: String)

    @Query("SELECT * FROM downloads WHERE trackId = :trackId")
    suspend fun getDownload(trackId: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE trackId = :trackId")
    fun observeDownload(trackId: String): Flow<DownloadEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM downloads WHERE trackId = :trackId)")
    fun isDownloaded(trackId: String): Flow<Boolean>

    @Transaction
    @Query(
        "SELECT t.*, d.localUri AS localUri, d.filePath AS filePath, " +
            "d.type AS type, d.downloadedAt AS downloadedAt " +
            "FROM tracks t " +
            "INNER JOIN downloads d ON t.id = d.trackId " +
            "ORDER BY d.downloadedAt DESC",
    )
    fun observeDownloadedTracks(): Flow<List<DownloadedTrackRow>>
}
