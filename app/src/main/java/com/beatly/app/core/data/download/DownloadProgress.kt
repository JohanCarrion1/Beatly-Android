package com.beatly.app.core.data.download

enum class DownloadState {
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED,
}

data class DownloadProgress(
    val trackId: String,
    val state: DownloadState,
    val progress: Float = 0f,
    val error: String? = null,
)

sealed interface TrackDownloadUi {
    data object None : TrackDownloadUi

    data class Downloading(val progress: Float) : TrackDownloadUi

    data object Downloaded : TrackDownloadUi

    data class Failed(val message: String?) : TrackDownloadUi
}
