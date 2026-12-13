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
