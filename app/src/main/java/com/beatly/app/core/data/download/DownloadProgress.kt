package com.beatly.app.core.data.download

enum class DownloadPhase(val label: String) {
    PREPARING("Preparando"),
    TRANSFERRING("Descargando audio"),
    COVER("Buscando portada"),
    CONVERTING("Convirtiendo a MP3"),
    SAVING("Guardando"),
}

sealed interface TrackDownloadUi {
    data object None : TrackDownloadUi

    data class Downloading(val phase: DownloadPhase, val percent: Int? = null) : TrackDownloadUi {
        val label: String get() = percent?.let { "${phase.label} · $it %" } ?: phase.label
    }

    data object Downloaded : TrackDownloadUi

    data class Failed(val message: String?) : TrackDownloadUi
}

internal data class FavoritesDownloadProgress(
    val total: Int,
    val saved: Int = 0,
    val alreadySaved: Int = 0,
    val unavailable: Int = 0,
    val failed: Int = 0,
    val running: Boolean = true,
) {
    val processed: Int get() = saved + alreadySaved + unavailable + failed
}

/** Accept only device files and authorized content URIs for favorites batches. */
internal fun String?.isLocalAudioLocation(): Boolean = this != null &&
    (startsWith('/') || startsWith("file:/") || startsWith("content://"))
