package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track

/** Counts actual playing time once per visit to a queue item, including automatic repeats. */
internal class ListeningProgress {
    private var track: Track? = null
    private var startedAt: Long? = null
    private var playedMs = 0L
    private var recorded = false

    fun update(current: Track?, isPlaying: Boolean, nowMs: Long, transitioned: Boolean = false): Track? {
        val previous = track
        startedAt?.let { playedMs += nowMs - it }
        val listen = previous?.takeIf { !recorded && playedMs >= minimumListenTime(it) }
        if (transitioned || previous?.id != current?.id) {
            playedMs = 0L
            recorded = false
        } else if (listen != null) {
            recorded = true
        }
        track = current
        startedAt = nowMs.takeIf { current != null && isPlaying && !recorded }
        return listen
    }

    private fun minimumListenTime(track: Track): Long {
        val duration = track.durationSeconds?.takeIf { it > 0 } ?: return MIN_LISTEN_MS
        return (duration * 500L).coerceIn(500L, MIN_LISTEN_MS)
    }

    private companion object {
        const val MIN_LISTEN_MS = 10_000L
    }
}
