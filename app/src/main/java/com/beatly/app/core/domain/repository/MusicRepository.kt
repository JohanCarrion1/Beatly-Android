package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Track

interface MusicRepository {
    suspend fun search(query: String, page: Int = 1): List<Track>

    /**
     * Upgrades a metadata-only [Track] (e.g. Deezer) to a full-length stream via Audius/Invidious.
     * Returns the original track when no upgrade is available.
     */
    suspend fun resolvePlayable(track: Track): Track
}
