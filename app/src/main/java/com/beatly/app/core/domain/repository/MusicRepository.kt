package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Track

interface MusicRepository {
    suspend fun search(query: String, page: Int = 1): List<Track>

    suspend fun resolveDownload(
        track: Track,
        forceRefresh: Boolean = false,
        excludedAudioUrls: Set<String> = emptySet(),
    ): Track = resolvePlayable(track, forceRefresh, excludedAudioUrls)

    /**
     * Resolve full audio for this recording, retaining its catalogue identity.
     * forceRefresh discards an expired/failed stream. An unavailable track has an empty audioUrl.
     */
    suspend fun resolvePlayable(
        track: Track,
        forceRefresh: Boolean = false,
        excludedAudioUrls: Set<String> = emptySet(),
    ): Track
}
