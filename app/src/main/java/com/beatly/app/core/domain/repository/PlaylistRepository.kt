package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>>
    fun observeTrackCount(playlistId: Long): Flow<Int>
    suspend fun createPlaylist(name: String): Long
    suspend fun importPlaylist(name: String, tracks: List<Track>): Long
    suspend fun importPlaylists(playlists: List<Pair<String, List<Track>>>): List<Long>
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addTrack(playlistId: Long, track: Track)
    suspend fun removeTrack(playlistId: Long, trackId: String)
}
