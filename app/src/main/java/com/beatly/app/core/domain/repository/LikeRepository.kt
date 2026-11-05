package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface LikeRepository {
    fun observeLiked(): Flow<List<Track>>
    fun observeLikedIds(): Flow<Set<String>>
    fun isLiked(trackId: String): Flow<Boolean>
    suspend fun toggleLike(track: Track)
}
