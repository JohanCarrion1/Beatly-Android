package com.beatly.app.core.data.source

import android.net.Uri
import com.beatly.app.core.data.remote.api.ArchiveApi
import com.beatly.app.core.data.remote.dto.ArchiveDoc
import com.beatly.app.core.data.remote.dto.ArchiveFile
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

/**
 * Internet Archive (`archive.org`): a huge, free, no-API-key public library with full-length audio.
 *
 * Like Invidious, search is lazy: it returns item metadata (identifier/title/creator + cover) and
 * the actual MP3 is resolved from `/metadata/{identifier}` on play.
 */
class ArchiveSource(
    private val api: ArchiveApi,
) : SearchSource {

    override val source = TrackSource.ARCHIVE

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        val response = runCatching {
            api.search(
                query = "$query AND $MUSIC_FILTER",
                fields = FIELD_LIST,
                rows = PAGE_SIZE,
                page = page.coerceAtLeast(1),
            )
        }.getOrNull() ?: return emptyList()

        return response.response.docs.mapNotNull { it.toTrack() }
    }

    /** Resolves an archive.org item to a concrete MP3 stream. */
    suspend fun resolveById(identifier: String): Track? {
        if (identifier.isBlank()) return null
        val response = runCatching { api.metadata(identifier) }.getOrNull() ?: return null
        val file = response.files.bestAudio() ?: return null
        val name = file.name ?: return null
        val url = "https://archive.org/download/$identifier/${Uri.encode(name)}"
        return Track(
            id = "archive:$identifier",
            title = response.metadata?.title?.takeIf { it.isNotBlank() } ?: identifier,
            artist = response.metadata?.creatorName.orEmpty(),
            audioUrl = url,
            source = TrackSource.ARCHIVE,
            artworkUrl = "https://archive.org/services/img/$identifier",
        )
    }

    private fun ArchiveDoc.toTrack(): Track? {
        val itemId = identifier ?: return null
        return Track(
            id = "archive:$itemId",
            title = title?.takeIf { it.isNotBlank() } ?: itemId,
            artist = creatorName.orEmpty(),
            audioUrl = "",
            source = TrackSource.ARCHIVE,
            artworkUrl = "https://archive.org/services/img/$itemId",
        )
    }

    private fun List<ArchiveFile>.bestAudio(): ArchiveFile? =
        firstOrNull { it.format == VBR_MP3 && !it.name.isNullOrBlank() }
            ?: firstOrNull { it.name?.endsWith(".mp3", ignoreCase = true) == true }

    private companion object {
        val FIELD_LIST = listOf("identifier", "title", "creator")

        /** Keeps results within archive.org's music/live-audio collections. */
        const val MUSIC_FILTER =
            "mediatype:(audio) AND (collection:(audio_music) OR collection:(opensource_audio) " +
                "OR collection:(etree) OR collection:(78rpm))"

        const val PAGE_SIZE = 20
        const val VBR_MP3 = "VBR MP3"
    }
}
