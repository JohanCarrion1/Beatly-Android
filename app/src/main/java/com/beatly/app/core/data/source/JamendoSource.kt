package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.JamendoApi
import com.beatly.app.core.data.remote.dto.JamendoTrackDto
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

class JamendoSource(
    private val api: JamendoApi,
    private val clientIdProvider: suspend () -> String,
) : SearchSource {

    override val source = TrackSource.JAMENDO

    override suspend fun search(query: String, page: Int): List<Track> {
        val clientId = runCatching { clientIdProvider() }.getOrDefault("")
        if (clientId.isBlank()) return emptyList()

        val offset = (page.coerceAtLeast(1) - 1) * PAGE_SIZE
        val response = runCatching {
            api.tracks(
                clientId = clientId,
                format = FORMAT,
                limit = PAGE_SIZE,
                offset = offset.takeIf { it > 0 },
                search = query.trim().takeIf { it.isNotBlank() },
                order = DEFAULT_ORDER,
                audioFormat = AUDIO_FORMAT,
                imageSize = IMAGE_SIZE,
            )
        }.getOrNull() ?: return emptyList()

        return response.results.mapNotNull { it.toTrack() }
    }

    private fun JamendoTrackDto.toTrack(): Track? {
        val url = audiodownload?.takeIf { audioDownloadAllowed == true && it.startsWith("https://") }
            ?: return null
        val identifier = id?.takeIf { it.isNotBlank() } ?: url.hashCode().toString()
        return Track(
            id = "jamendo:$identifier",
            title = name?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = artistName?.takeIf { it.isNotBlank() }.orEmpty(),
            audioUrl = url,
            source = TrackSource.JAMENDO,
            artworkUrl = (albumImage ?: image)?.takeIf { it.isNotBlank() },
            durationSeconds = duration,
        )
    }

    private companion object {
        const val PAGE_SIZE = 20
        const val DEFAULT_TITLE = "Pista"
        const val DEFAULT_ORDER = "popularity_total"
        const val FORMAT = "json"
        const val AUDIO_FORMAT = "mp32"
        const val IMAGE_SIZE = 300
    }
}
