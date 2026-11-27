package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.serialization.Serializable
import kotlin.math.pow

/** How much the listener likes something; old signals fade away. */
@Serializable
data class Affinity(val name: String, val score: Double, val updatedAt: Long) {
    fun valueAt(now: Long): Double {
        val age = (now - updatedAt).coerceAtLeast(0L).toDouble()
        return score * 0.5.pow(age / HALF_LIFE_MS)
    }
}

private const val HALF_LIFE_MS = 14.0 * 24 * 60 * 60 * 1000

/** On-device listening taste. Nothing here ever leaves the phone. */
@Serializable
data class TasteProfile(
    val genres: Map<Long, Affinity> = emptyMap(),
    val artists: Map<String, Affinity> = emptyMap(),
    /** Song key -> when it was skipped. */
    val skipped: Map<String, Long> = emptyMap(),
) {
    /**
     * Learns from one play. [listened] is the fraction of the song that was heard: finishing it
     * is a strong "more like this", skipping it right away is a "not now".
     */
    fun record(track: Track, trackGenres: List<Genre>, listened: Double, now: Long): TasteProfile {
        val delta = when {
            listened >= 0.8 -> 1.0
            listened >= 0.5 -> 0.6
            listened >= SKIP_BELOW -> 0.1
            else -> -0.5
        }
        val newGenres = genres.toMutableMap()
        for (genre in trackGenres) {
            // One skip says little about a whole genre.
            val weight = if (delta < 0) delta * 0.4 else delta
            val old = newGenres[genre.id]
            val name = genre.name.ifBlank { old?.name.orEmpty() }
            newGenres[genre.id] = Affinity(name, bounded((old?.valueAt(now) ?: 0.0) + weight), now)
        }
        val newArtists = artists.toMutableMap()
        val artistKey = ArtistFilter.key(track.artist)
        if (artistKey.isNotEmpty()) {
            val old = newArtists[artistKey]
            newArtists[artistKey] = Affinity(track.artist, bounded((old?.valueAt(now) ?: 0.0) + delta), now)
        }
        val song = songKey(track)
        val newSkipped = if (delta < 0) skipped + (song to now) else skipped - song
        return TasteProfile(
            genres = newGenres.strongest(MAX_GENRES, now),
            artists = newArtists.strongest(MAX_ARTISTS, now),
            skipped = newSkipped.entries.sortedByDescending { it.value }.take(MAX_SKIPPED)
                .associate { it.key to it.value },
        )
    }

    /** -1 (disliked) .. 1 (favourite). */
    fun artistAffinity(artist: String, now: Long): Double {
        val value = artists[ArtistFilter.key(artist)]?.valueAt(now) ?: return 0.0
        return (value / FULL_AFFINITY).coerceIn(-1.0, 1.0)
    }

    fun genreAffinity(id: Long, now: Long): Double {
        val value = genres[id]?.valueAt(now) ?: return 0.0
        return (value / FULL_AFFINITY).coerceIn(-1.0, 1.0)
    }

    fun topGenres(now: Long, count: Int): List<Genre> = genres.entries
        .filter { it.value.valueAt(now) > 0.5 }
        .sortedByDescending { it.value.valueAt(now) }
        .take(count)
        .map { Genre(it.key, it.value.name) }

    fun topArtists(now: Long, count: Int): List<String> = artists.values
        .filter { it.valueAt(now) > 0.5 }
        .sortedByDescending { it.valueAt(now) }
        .take(count)
        .map { it.name }

    fun recentlySkipped(now: Long): Set<String> =
        skipped.filterValues { now - it < SKIP_MEMORY_MS }.keys

    private fun bounded(value: Double) = value.coerceIn(-MAX_SCORE, MAX_SCORE)

    private fun <K> Map<K, Affinity>.strongest(count: Int, now: Long): Map<K, Affinity> =
        if (size <= count) this else entries
            .sortedByDescending { kotlin.math.abs(it.value.valueAt(now)) }
            .take(count)
            .associate { it.key to it.value }

    companion object {
        const val SKIP_BELOW = 0.3
        private const val FULL_AFFINITY = 5.0
        private const val MAX_SCORE = 20.0
        private const val MAX_GENRES = 30
        private const val MAX_ARTISTS = 150
        private const val MAX_SKIPPED = 200
        private const val SKIP_MEMORY_MS = 7L * 24 * 60 * 60 * 1000

        fun songKey(track: Track): String = TrackMatcher.dedupeKey(track.title, track.artist)
    }
}
