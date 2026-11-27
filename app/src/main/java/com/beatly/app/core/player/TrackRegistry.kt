package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import java.util.concurrent.ConcurrentHashMap

/** Full [Track] data of everything queued, shared by the UI connection and the playback service. */
class TrackRegistry {
    private val tracks = ConcurrentHashMap<String, Track>()

    operator fun get(id: String): Track? = tracks[id]

    fun register(items: List<Track>) {
        items.forEach { tracks[it.id] = it }
    }
}
