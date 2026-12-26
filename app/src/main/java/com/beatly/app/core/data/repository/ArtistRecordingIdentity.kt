package com.beatly.app.core.data.repository

import com.beatly.app.core.data.remote.api.AppleRecording
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import kotlin.math.abs

/** A second catalogue can flag a namesake, but absence there cannot discredit a release. */
internal class ArtistRecordingIdentity private constructor(
    private val selectedArtist: Long,
    private val recordingsByTitle: Map<String, List<AppleRecording>>,
) {
    fun conflictsWith(track: Track): Boolean {
        val profiles = matchingProfiles(track, recordingsByTitle)
        return profiles.isNotEmpty() && selectedArtist !in profiles
    }

    companion object {
        fun match(artist: Artist, reference: List<Track>, candidates: List<AppleRecording>): ArtistRecordingIdentity? {
            val key = ArtistFilter.key(artist.name)
            if (key.isEmpty()) return null
            val byTitle = candidates.filter {
                it.artistId != null && !it.trackName.isNullOrBlank() &&
                    (it.artistName?.let { name -> ArtistFilter.key(TrackMatcher.primaryArtist(name)) } == key ||
                        it.artistName?.let(ArtistFilter::key) == key)
            }.groupBy { recordingKey(it.trackName.orEmpty()) }
            val votes = reference.asSequence().filter { it.artistId == artist.id }
                .distinctBy { recordingKey(it.title) }
                .mapNotNull { matchingProfiles(it, byTitle).singleOrNull() }
                .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
            val first = votes.firstOrNull() ?: return null
            if (first.value < 2 || first.value <= (votes.getOrNull(1)?.value ?: 0)) return null
            return ArtistRecordingIdentity(first.key, byTitle)
        }

        private fun matchingProfiles(track: Track, byTitle: Map<String, List<AppleRecording>>): Set<Long> {
            val duration = track.durationSeconds?.takeIf { it > 0 } ?: return emptySet()
            return byTitle[recordingKey(track.title)].orEmpty().mapNotNullTo(mutableSetOf()) { candidate ->
                val seconds = candidate.trackTimeMillis?.takeIf { it > 0 }?.div(1_000f) ?: return@mapNotNullTo null
                candidate.artistId?.takeIf { abs(seconds - duration) <= 6f }
            }
        }

        private fun recordingKey(title: String) = TrackMatcher.dedupeKey(title, "")
    }
}
