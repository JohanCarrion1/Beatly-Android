package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Track

/** Server-ranked neighbours of a recording; audio is still resolved only when played. */
fun interface SongRadioSource {
    suspend fun recommendations(seed: Track, excludedIds: Set<String>): List<Track>
}
