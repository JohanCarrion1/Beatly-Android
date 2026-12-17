package com.beatly.app.core.data.repository

import com.beatly.app.core.data.local.dao.PlaylistDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PlaylistRepositoryImpl(
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().map { entities -> entities.map { it.toDomain() } }

    override fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observePlaylistTracks(playlistId).map { entities -> entities.map { it.toDomain() } }

    override fun observeTrackCount(playlistId: Long): Flow<Int> =
        playlistDao.observeTrackCount(playlistId)

    override suspend fun createPlaylist(name: String): Long =
        playlistDao.createPlaylist(name.trim())

    override suspend fun importPlaylist(name: String, tracks: List<Track>): Long =
        importPlaylists(listOf(name to tracks)).single()

    override suspend fun importPlaylists(playlists: List<Pair<String, List<Track>>>): List<Long> =
        playlistDao.importPlaylists(playlists.map { (name, tracks) ->
            name.trim() to tracks.distinctBy(Track::id).map { it.toEntity() }
        })

    override suspend fun deletePlaylist(playlistId: Long) =
        playlistDao.deletePlaylist(playlistId)

    override suspend fun addTrack(playlistId: Long, track: Track) {
        trackDao.upsert(track.toEntity())
        val nextPosition = playlistDao.maxPosition(playlistId) + 1
        playlistDao.insertPlaylistTrack(
            PlaylistTrackEntity(playlistId = playlistId, trackId = track.id, position = nextPosition),
        )
    }

    override suspend fun removeTrack(playlistId: Long, trackId: String) =
        playlistDao.removeTrack(playlistId, trackId)
}
