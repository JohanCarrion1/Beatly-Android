package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Download
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    fun observeDownloads(): Flow<List<Track>>
    fun observeDownload(trackId: String): Flow<Download?>
    fun isDownloaded(trackId: String): Flow<Boolean>
    suspend fun saveDownload(
        track: Track,
        type: DownloadType,
        filePath: String,
        localUri: String?,
    )

    suspend fun removeDownload(trackId: String)
}
