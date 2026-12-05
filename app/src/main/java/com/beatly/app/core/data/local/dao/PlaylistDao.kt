package com.beatly.app.core.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Insert
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId, position")
    suspend fun allEntries(): List<PlaylistTrackEntity>

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearTracks(playlistId: Long)

    /** Cambia cuando se crea, renombra o se modifica el contenido de una lista. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM playlists) || ':' || (SELECT COALESCE(SUM(LENGTH(name)), 0) FROM playlists) || ':' || " +
            "(SELECT COUNT(*) FROM playlist_tracks) || ':' || (SELECT COALESCE(SUM(position + LENGTH(trackId)), 0) FROM playlist_tracks)",
    )
    fun observeStamp(): Flow<String>

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(entry: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: Long, trackId: String)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = :playlistId")
    fun observeTrackCount(playlistId: Long): Flow<Int>

    @Transaction
    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN playlist_tracks pt ON t.id = pt.trackId " +
            "WHERE pt.playlistId = :playlistId " +
            "ORDER BY pt.position ASC",
    )
    fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>>
}
