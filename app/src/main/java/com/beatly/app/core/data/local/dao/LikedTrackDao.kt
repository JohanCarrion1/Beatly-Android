package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LikedTrackDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(like: LikedTrackEntity)

    @Query("DELETE FROM liked_tracks WHERE trackId = :trackId")
    suspend fun delete(trackId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM liked_tracks WHERE trackId = :trackId)")
    suspend fun isLikedOnce(trackId: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM liked_tracks WHERE trackId = :trackId)")
    fun isLiked(trackId: String): Flow<Boolean>

    @Query("SELECT * FROM liked_tracks")
    suspend fun all(): List<LikedTrackEntity>

    @Query("SELECT * FROM liked_tracks ORDER BY trackId")
    fun observeEntries(): Flow<List<LikedTrackEntity>>

    @Query("SELECT * FROM liked_tracks WHERE trackId = :trackId")
    suspend fun find(trackId: String): LikedTrackEntity?

    @Query("SELECT trackId FROM liked_tracks")
    fun observeLikedIds(): Flow<List<String>>

    @Transaction
    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN liked_tracks l ON t.id = l.trackId " +
            "ORDER BY l.likedAt DESC",
    )
    fun observeLiked(): Flow<List<TrackEntity>>
}
