package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.AudiusApi
import com.beatly.app.core.data.remote.dto.AudiusTrackDto
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Audius: free, no API key, full-length audio + cover art. Stream URLs are stable endpoints that
 * redirect to a CDN, so no per-track resolution is needed.
 *
 * Note: the working search endpoint is `/v1/tracks/search`; `/v1/search?type=tracks` returns 404.
 * `offset` is paginated manually because Audius caps an individual page at 100 items.
 */
class AudiusSource(
    private val api: AudiusApi,
) : SearchSource {

    override val source = TrackSource.AUDIUS

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        val offset = (page.coerceAtLeast(1) - 1) * PAGE_SIZE
        val response = runCatching {
            api.search(query.trim(), PAGE_SIZE, offset.takeIf { it > 0 }, APP_NAME)
        }.getOrNull() ?: return emptyList()

        return response.data.mapNotNull { it.toTrack() }
    }

    private fun AudiusTrackDto.toTrack(): Track? {
        val trackId = id ?: return null
        if (isStreamable == false) return null
        return Track(
            id = "audius:$trackId",
            title = title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = user?.name.orEmpty(),
            audioUrl = "$STREAM_BASE/$trackId/stream?app_name=$APP_NAME",
            source = TrackSource.AUDIUS,
            artworkUrl = artworkUrl?.takeIf { it.isNotBlank() } ?: pickArtwork(),
            durationSeconds = duration,
            popularity = playCount,
        )
    }

    private fun AudiusTrackDto.pickArtwork(): String? =
        ART_KEYS.firstNotNullOfOrNull { key ->
            (artwork?.get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }

    companion object {
        const val APP_NAME = "Beatly"
        private const val STREAM_BASE = "https://api.audius.co/v1/tracks"
        private const val PAGE_SIZE = 30
        private const val DEFAULT_TITLE = "Pista"
        private val ART_KEYS = listOf("500x500", "1000x1000", "480x480", "150x150")
    }
}
