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

enum class AutomaticDownload(val type: DownloadType?, val label: String) {
    OFF(null, "Desactivada"),
    INTERNAL(DownloadType.INTERNAL, "En Beatly"),
    LOCAL(DownloadType.LOCAL, "MP3 en Música"),
}

data class Download(
    val trackId: String,
    val type: DownloadType,
    val filePath: String,
    val localUri: String?,
    val downloadedAt: Long,
)
