package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.TrackNoise

/** Where a recommendation candidate came from; [weight] is its starting score. */
enum class Pool(val weight: Double) {
    /** Song-level radio from the audio service, retaining the provider's order. */
    SONG_RADIO(2.0),

    /** The catalogue's own radio for the artist being listened to. */
    RADIO(1.5),

    /** Hits of a similar artist. */
    SIMILAR(1.0),
    SAME_ARTIST(0.5),

    /** Genre chart: only used when nothing is known about who sounds alike. */
    GENRE(0.0),
}

data class Candidate(
    val track: Track,
    val pool: Pool,
    val position: Int,
    val genres: Set<Long> = emptySet(),
    /** How alike its artist is to what is playing, 0..1 (see [ArtistGraph]). */
    val similarity: Double = 0.0,
    /** Suggested by more than one independent source. */
    val confirmed: Boolean = false,
)

/** Pure scoring + diversity rules, so the "algorithm" is fully testable. */
object RadioRanker {

    fun score(
        candidate: Candidate,
        seedGenres: Set<Long>,
        profile: TasteProfile,
        now: Long,
    ): Double {
        // Sounding like what is playing matters more than anything else.
        var score = candidate.pool.weight + SIMILARITY * candidate.similarity
        if (candidate.confirmed) score += CONFIRMED
        if (seedGenres.isNotEmpty() && candidate.genres.isNotEmpty()) {
            score += if (candidate.genres.any { it in seedGenres }) SAME_GENRE else -SAME_GENRE
        }
        // The well known songs of each artist first.
        score += (1.0 - candidate.position / HIT_SPAN).coerceAtLeast(0.0)
        score += POPULARITY * ((candidate.track.popularity ?: 0L) / 1_000_000.0).coerceIn(0.0, 1.0)
        score += TASTE * profile.artistAffinity(candidate.track.artist, now)
        score += 0.5 * (candidate.genres.maxOfOrNull { profile.genreAffinity(it, now) } ?: 0.0)
        return score
    }

    /**
     * Best [count] songs: nothing already heard or queued, no recently skipped song, few songs per
     * artist ([stationArtists], the ones being listened to, even fewer), never the same artist
     * twice in a row when avoidable, and artists heard moments ago wait their turn.
     */
    fun rank(
        candidates: List<Candidate>,
        seedGenres: Set<Long>,
        previousArtist: String,
        profile: TasteProfile,
        exclude: Set<String>,
        count: Int,
        now: Long,
        recentArtists: List<String> = emptyList(),
        stationArtists: Set<String> = emptySet(),
        jitter: () -> Double = { 0.0 },
    ): List<Track> {
        val blocked = exclude + profile.recentlySkipped(now)
        val pool = candidates
            .filter { TasteProfile.songKey(it.track) !in blocked }
            // Karaoke, covers, sleep ambience, sped-up edits... never as "similar music".
            .filter { !TrackNoise.isJunk(it.track) }
            .map { it to score(it, seedGenres, profile, now) + jitter() }
            .sortedByDescending { it.second }
            .distinctBy { TrackMatcher.dedupeKey(it.first.track.title, it.first.track.artist) }

        // Another genre only enters from a really close artist, or when nothing else is left.
        val (fitting, others) = pool.partition { (candidate, _) ->
            candidate.similarity >= CLOSE || seedGenres.isEmpty() || candidate.genres.isEmpty() ||
                candidate.genres.any { it in seedGenres }
        }

        val result = ArrayList<Track>(count)
        val picked = HashMap<String, Int>()
        val heard = recentArtists.groupingBy { ArtistFilter.key(it) }.eachCount()
        val stations = stationArtists.map { ArtistFilter.key(it) }.toSet()
        var lastArtist = ArtistFilter.key(previousArtist)
        for (group in listOf(fitting, others)) {
            val remaining = group.map { Triple(it.first.track, ArtistFilter.key(it.first.track.artist), it.second) }
                .toMutableList()
            while (result.size < count) {
                val allowed = remaining.filter { (_, artist, _) ->
                    (picked[artist] ?: 0) < if (artist in stations) MAX_PER_STATION_ARTIST else MAX_PER_ARTIST
                }
                // Every repetition of an artist makes the next one less attractive.
                fun value(entry: Triple<Track, String, Double>): Double =
                    entry.third - REPEAT * ((picked[entry.second] ?: 0) + minOf(heard[entry.second] ?: 0, 2))
                val next = allowed.filter { it.second != lastArtist }.maxByOrNull(::value)
                    ?: allowed.maxByOrNull(::value) ?: break
                remaining.remove(next)
                lastArtist = next.second
                picked.merge(lastArtist, 1, Int::plus)
                result += next.first
            }
        }
        return result
    }

    const val MAX_PER_ARTIST = 3
    const val MAX_PER_STATION_ARTIST = 2
    const val CLOSE = 0.5
    private const val SIMILARITY = 6.0
    private const val CONFIRMED = 1.0
    private const val SAME_GENRE = 1.5
    private const val POPULARITY = 1.5
    private const val TASTE = 1.5
    private const val REPEAT = 1.2
    private const val HIT_SPAN = 10.0
}
