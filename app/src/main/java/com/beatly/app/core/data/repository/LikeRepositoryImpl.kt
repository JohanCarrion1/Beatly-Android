package com.beatly.app.core.data.repository

import com.beatly.app.core.data.local.dao.LikedTrackDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class LikeRepositoryImpl(
    private val trackDao: TrackDao,
    private val likedTrackDao: LikedTrackDao,
) : LikeRepository {

    override fun observeLiked(): Flow<List<Track>> =
        likedTrackDao.observeLiked().map { entities -> entities.map { it.toDomain() } }

    override fun observeLikedIds(): Flow<Set<String>> =
        likedTrackDao.observeLikedIds().map { ids -> ids.toSet() }

    override fun isLiked(trackId: String): Flow<Boolean> =
        likedTrackDao.isLiked(trackId)

    override suspend fun toggleLike(track: Track) {
        if (likedTrackDao.isLikedOnce(track.id)) {
            likedTrackDao.delete(track.id)
        } else {
            trackDao.upsert(track.toEntity())
            likedTrackDao.insert(LikedTrackEntity(trackId = track.id, likedAt = System.currentTimeMillis()))
        }
    }
}
