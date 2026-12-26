package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlin.math.abs

object CatalogArtwork {
    fun enrich(tracks: List<Track>): List<Track> {
        val catalog = tracks.filter { it.source == TrackSource.DEEZER && !it.artworkUrl.isNullOrBlank() }
        if (catalog.isEmpty()) return tracks
        return tracks.map { track ->
            if (track.source != TrackSource.INVIDIOUS) return@map track
            val match = catalog.filter { candidate -> sameRecording(track, candidate) }
                .distinctBy { it.albumId ?: it.artworkUrl }
                .singleOrNull() ?: return@map track
            track.copy(artworkUrl = match.artworkUrl)
        }
    }

    private fun sameRecording(upload: Track, catalog: Track): Boolean {
        if (!TrackMatcher.isOfficialUpload(catalog.artist, upload.artist)) return false
        val uploadTitle = upload.title.split(" - ", limit = 2).let { parts ->
            if (parts.size == 2 && ArtistFilter.key(parts[0]) == ArtistFilter.key(catalog.artist)) parts[1]
            else upload.title
        }
        if (TrackMatcher.dedupeKey(uploadTitle, "") != TrackMatcher.dedupeKey(catalog.title, "")) return false
        if (!TrackMatcher.isMatch(catalog.title, uploadTitle, catalog.artist, upload.artist)) return false

        val actual = upload.durationSeconds?.takeIf { it > 0 } ?: return false
        val expected = catalog.durationSeconds?.takeIf { it > 0 } ?: return false
        if (abs(actual - expected) > 8) return false

        if (upload.albumId != null) return upload.albumId == catalog.albumId
        return upload.album.isNullOrBlank() || ArtistFilter.key(upload.album) == ArtistFilter.key(catalog.album.orEmpty())
    }
}
