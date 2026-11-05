package com.beatly.app.core.data.local.entity

import androidx.room.Embedded
import com.beatly.app.core.domain.model.DownloadType

data class DownloadedTrackRow(
    @Embedded val track: TrackEntity,
    val localUri: String?,
    val filePath: String,
    val type: DownloadType,
    val downloadedAt: Long,
)
