package com.beatly.app.core.domain.model

data class Playlist(
    val id: Long,
    val name: String,
    val createdAt: Long,
)

enum class DownloadType {
    INTERNAL,
    LOCAL,
}

data class Download(
    val trackId: String,
    val type: DownloadType,
    val filePath: String,
    val localUri: String?,
    val downloadedAt: Long,
)
