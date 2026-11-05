package com.beatly.app.core.data.repository

import com.beatly.app.core.data.local.dao.DownloadDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Download
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DownloadRepositoryImpl(
    private val trackDao: TrackDao,
    private val downloadDao: DownloadDao,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<Track>> =
        downloadDao.observeDownloadedTracks().map { rows -> rows.map { it.toDomain() } }

    override fun observeDownload(trackId: String): Flow<Download?> =
        downloadDao.observeDownload(trackId).map { it?.toDomain() }

    override fun isDownloaded(trackId: String): Flow<Boolean> =
        downloadDao.isDownloaded(trackId)

    override suspend fun saveDownload(
        track: Track,
        type: DownloadType,
        filePath: String,
        localUri: String?,
    ) {
        trackDao.upsert(track.toEntity())
        downloadDao.upsert(
            DownloadEntity(
                trackId = track.id,
                type = type,
                filePath = filePath,
                localUri = localUri,
                downloadedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun removeDownload(trackId: String) =
        downloadDao.delete(trackId)
}
