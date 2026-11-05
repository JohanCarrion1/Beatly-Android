package com.beatly.app.core.domain.source

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource

interface SearchSource {
    val source: TrackSource

    suspend fun search(query: String, page: Int = 1): List<Track>
}
