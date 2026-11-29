package com.beatly.app.core.data.repository

import com.beatly.app.core.data.download.CoverStore
import com.beatly.app.core.data.local.dao.DownloadDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.mapper.toDomain
import com.beatly.app.core.data.mapper.toEntity
import com.beatly.app.core.domain.model.Download
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

class DownloadRepositoryImpl(
    private val trackDao: TrackDao,
    private val downloadDao: DownloadDao,
    private val covers: CoverStore,
) : DownloadRepository {

    // La portada guardada en el teléfono sustituye a la de internet, para que se vea sin conexión.
    override fun observeDownloads(): Flow<List<Track>> =
        combine(downloadDao.observeDownloadedTracks(), covers.changes) { rows, _ ->
            rows.map { row ->
                val track = row.toDomain()
                covers.uriFor(track.id)?.let { track.copy(artworkUrl = it) } ?: track
            }
        }.flowOn(Dispatchers.IO)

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
