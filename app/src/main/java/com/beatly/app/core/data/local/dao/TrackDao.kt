package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.beatly.app.core.data.local.entity.TrackEntity

@Dao
interface TrackDao {

    @Transaction
    suspend fun upsert(track: TrackEntity) {
        val saved = getById(track.id)
        upsertRow(
            track.copy(
                album = track.album ?: saved?.album,
                artistId = track.artistId ?: saved?.artistId,
                albumId = track.albumId ?: saved?.albumId,
            ),
        )
    }

    @Upsert
    suspend fun upsertRow(track: TrackEntity)

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getById(id: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<TrackEntity>

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: String)
}
