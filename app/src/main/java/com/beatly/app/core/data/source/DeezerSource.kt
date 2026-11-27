package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.DeezerApi
import com.beatly.app.core.data.remote.dto.DeezerTrackDto
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

/**
 * Deezer's public search endpoint (no API key). Used as the metadata/cover-art backbone: title,
 * artist, duration and `album.cover_xl`. The 30s preview is kept as a last-resort audio URL so a
 * track always has *something* to play, but it is flagged [Track.previewOnly] and upgraded to
 * full-length audio via Audius/Invidious when the user presses play.
 */
class DeezerSource(
    private val api: DeezerApi,
) : SearchSource {

    override val source = TrackSource.DEEZER

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        val offset = (page.coerceAtLeast(1) - 1) * PAGE_SIZE
        val response = runCatching {
            api.search(query.trim(), PAGE_SIZE, offset.takeIf { it > 0 })
        }.getOrNull() ?: return emptyList()

        return response.data.mapNotNull { it.toTrack() }
    }

    private fun DeezerTrackDto.toTrack(): Track? {
        val trackId = id ?: return null
        return Track(
            id = "deezer:$trackId",
            title = title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = artist?.name.orEmpty(),
            audioUrl = preview?.takeIf { it.isNotBlank() }.orEmpty(),
            source = TrackSource.DEEZER,
            artworkUrl = album?.coverXl ?: album?.coverBig,
            durationSeconds = duration,
            album = album?.title,
            popularity = rank,
            previewOnly = true,
            artistId = artist?.id?.toString(),
            albumId = album?.id?.toString(),
        )
    }

    private companion object {
        const val PAGE_SIZE = 25
        const val DEFAULT_TITLE = "Pista"
    }
}
