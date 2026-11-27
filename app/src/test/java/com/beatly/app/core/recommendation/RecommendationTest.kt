package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.*
import org.junit.Test

class RecommendationTest {
    private val day = 24L * 60 * 60 * 1000
    private val cumbia = Genre(197, "Latin")

    private fun track(id: Int, artist: String = "Artist $id", title: String = "Song $id") =
        Track("deezer:$id", title, artist, "", TrackSource.DEEZER)

    private fun candidate(id: Int, genre: Long, pool: Pool = Pool.RADIO, artist: String = "Artist $id") =
        Candidate(track(id, artist), pool, 0, setOf(genre))

    private fun rank(
        candidates: List<Candidate>,
        profile: TasteProfile = TasteProfile(),
        exclude: Set<String> = emptySet(),
        count: Int = 10,
    ) = RadioRanker.rank(candidates, setOf(197L), "Seed", profile, exclude, count, now = day)

    @Test fun sameGenreBeatsAStrongerSourceFromAnotherGenre() {
        val result = rank(listOf(candidate(1, 152, Pool.RADIO), candidate(2, 197, Pool.SIMILAR)))
        assertEquals(listOf("deezer:2", "deezer:1"), result.map { it.id })
    }

    @Test fun otherGenresOnlyFillTheGap() {
        val result = rank(listOf(candidate(1, 152), candidate(2, 197), candidate(3, 197)), count = 2)
        assertEquals(setOf("deezer:2", "deezer:3"), result.map { it.id }.toSet())
    }

    @Test fun heardAndRecentlySkippedSongsAreNotRepeated() {
        val profile = TasteProfile().record(track(2), listOf(cumbia), listened = 0.05, now = day)
        val result = rank(
            listOf(candidate(1, 197), candidate(2, 197), candidate(3, 197)),
            profile = profile,
            exclude = setOf(TasteProfile.songKey(track(1))),
        )
        assertEquals(listOf("deezer:3"), result.map { it.id })
    }

    @Test fun oneArtistCannotTakeOverTheRadio() {
        val candidates = (1..8).map { candidate(it, 197, artist = "Same") } +
            (9..12).map { candidate(it, 197, Pool.SIMILAR) }
        val result = rank(candidates)
        assertEquals(RadioRanker.MAX_PER_ARTIST, result.count { it.artist == "Same" })
        assertNotEquals(result[0].artist, result[1].artist)
    }

    @Test fun aSimilarArtistBeatsAnUnrelatedHit() {
        val hit = candidate(1, 197).let { it.copy(track = it.track.copy(popularity = 1_000_000)) }
        val alike = candidate(2, 152, Pool.SIMILAR).copy(similarity = 0.9)
        assertEquals(listOf("deezer:2", "deezer:1"), rank(listOf(hit, alike)).map { it.id })
    }

    @Test fun artistsReachedThroughSeveralNeighboursAreCloser() {
        val similar = ArtistGraph.similarities(
            direct = listOf(Neighbourhood("seed", 1.0, listOf("a", "b", "c"))),
            indirect = listOf(
                Neighbourhood("a", 1.0, listOf("c", "far")),
                Neighbourhood("b", 1.0, listOf("c")),
            ),
        )
        assertEquals(1.0, similar.getValue("seed"), 0.0001)
        assertTrue(similar.getValue("c") > similar.getValue("b"))
        assertTrue(similar.getValue("b") > similar.getValue("far"))
    }

    @Test fun finishingRaisesTasteSkippingLowersItAndTimeFadesIt() {
        val liked = TasteProfile().record(track(1), listOf(cumbia), listened = 1.0, now = 0)
        assertEquals(listOf(cumbia), liked.topGenres(0, 3))
        assertTrue(liked.artistAffinity("Artist 1", 0) > liked.artistAffinity("Artist 1", 60 * day))
        val skipped = TasteProfile().record(track(1), listOf(cumbia), listened = 0.0, now = 0)
        assertTrue(skipped.artistAffinity("Artist 1", 0) < 0)
        assertTrue(skipped.topGenres(0, 3).isEmpty())
    }
}
