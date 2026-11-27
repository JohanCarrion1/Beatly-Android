package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher

/** Where a recommendation candidate came from; [weight] is its starting score. */
enum class Pool(val weight: Double) {
    RADIO(3.0),
    RELATED(2.4),
    GENRE(2.0),
    SAME_ARTIST(1.8),
    TASTE(1.2),
}

data class Candidate(
    val track: Track,
    val pool: Pool,
    val position: Int,
    val genres: Set<Long> = emptySet(),
)

/** Pure scoring + diversity rules, so the "algorithm" is fully testable. */
object RadioRanker {

    fun score(
        candidate: Candidate,
        seedGenres: Set<Long>,
        profile: TasteProfile,
        now: Long,
    ): Double {
        var score = candidate.pool.weight
        if (seedGenres.isNotEmpty() && candidate.genres.isNotEmpty()) {
            // Staying in the genre being listened to matters more than anything else.
            score += if (candidate.genres.any { it in seedGenres }) SAME_GENRE else OTHER_GENRE
        }
        score += 1.5 * profile.artistAffinity(candidate.track.artist, now)
        score += candidate.genres.maxOfOrNull { profile.genreAffinity(it, now) } ?: 0.0
        score += ((candidate.track.popularity ?: 0L) / 1_000_000.0).coerceIn(0.0, 1.0)
        score -= candidate.position * 0.02
        return score
    }

    /**
     * Best [count] songs: nothing already heard or queued, no recently skipped song, at most
     * [MAX_PER_ARTIST] per artist and never the same artist twice in a row when avoidable.
     */
    fun rank(
        candidates: List<Candidate>,
        seedGenres: Set<Long>,
        previousArtist: String,
        profile: TasteProfile,
        exclude: Set<String>,
        count: Int,
        now: Long,
        jitter: () -> Double = { 0.0 },
    ): List<Track> {
        val blocked = exclude + profile.recentlySkipped(now)
        val pool = candidates
            .filter { TasteProfile.songKey(it.track) !in blocked }
            .map { it to score(it, seedGenres, profile, now) + jitter() }
            .sortedByDescending { it.second }
            .distinctBy { TrackMatcher.dedupeKey(it.first.track.title, it.first.track.artist) }
            .map { it.first }

        // Songs from another genre only enter when the genre itself cannot fill the list.
        val (inGenre, offGenre) = pool.partition {
            seedGenres.isEmpty() || it.genres.isEmpty() || it.genres.any { genre -> genre in seedGenres }
        }

        val result = ArrayList<Track>(count)
        val perArtist = HashMap<String, Int>()
        var lastArtist = ArtistFilter.key(previousArtist)
        for (group in listOf(inGenre, offGenre)) {
            val remaining = group.toMutableList()
            while (result.size < count) {
                val allowed = remaining.filter {
                    (perArtist[ArtistFilter.key(it.track.artist)] ?: 0) < MAX_PER_ARTIST
                }
                val next = allowed.firstOrNull { ArtistFilter.key(it.track.artist) != lastArtist }
                    ?: allowed.firstOrNull() ?: break
                remaining.remove(next)
                lastArtist = ArtistFilter.key(next.track.artist)
                perArtist.merge(lastArtist, 1, Int::plus)
                result += next.track
            }
        }
        return result
    }

    const val MAX_PER_ARTIST = 3
    private const val SAME_GENRE = 4.0
    private const val OTHER_GENRE = -3.0
}
