package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

data class QueueItem(
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val artworkUrl: String? = null,
)

/** De dónde viene lo que suena, p. ej. «"someone" en Buscar» (como el "Reproduciendo desde" de Spotify). */
data class PlaySource(val kind: String, val name: String)

data class PlayerUiState(
    val mediaId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val currentTrack: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isRecovering: Boolean = false,
    val playWhenReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queue: List<QueueItem> = emptyList(),
    val currentIndex: Int = 0,
    val errorMessage: String? = null,
    val autoplayEnabled: Boolean = true,
    val source: PlaySource? = null,
) {
    val hasCurrent: Boolean get() = title != null
}
