package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.CatalogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class RecommendationEngineTest {
    private fun song(id: Int, artist: String) = Track(
        "deezer:$id", "Song $id", artist, "", TrackSource.DEEZER,
        popularity = 500_000, artistId = artist, albumId = "album",
    )

    private val related = mapOf(
        "Morat" to listOf("Reik", "Leo Rizzi"),
        "Reik" to listOf("Leo Rizzi", "Morat"),
        "Leo Rizzi" to listOf("Reik"),
    )

    private fun catalog(neighbours: Map<String, List<String>>) = Proxy.newProxyInstance(
        CatalogRepository::class.java.classLoader, arrayOf(CatalogRepository::class.java),
    ) { _, method, args ->
        val first = args?.firstOrNull()
        when (method.name) {
            "searchTracks" -> emptyList<Track>()
            "searchArtists" -> if (first == "Morat") listOf(Artist("Morat", "Morat", fanCount = 9)) else emptyList()
            "artistRelated" -> neighbours[first].orEmpty().map { Artist(it, it) }
            "artistRadio" -> if (first == "Morat") listOf(song(10, "Reik")) else emptyList<Track>()
            "artistTopTracks" -> (1..4).map { song(first.toString().length * 100 + it, first.toString()) }
            "albumGenres" -> listOf(Genre(197, "Latin"))
            "genreChart" -> listOf(song(999, "Unrelated Star"))
            else -> error(method.name)
        }
    } as CatalogRepository

    private fun engine(neighbours: Map<String, List<String>>, profile: TasteProfile = TasteProfile()): RecommendationEngine {
        val state = MutableStateFlow(profile)
        val store = object : TasteStore {
            override val profile = state
            override suspend fun update(change: (TasteProfile) -> TasteProfile) { state.value = change(state.value) }
        }
        return RecommendationEngine(catalog(neighbours), store, clock = { 1_000L })
    }

    @Test fun afterASongOnlySimilarArtistsFollow() = runBlocking {
        // Even a favourite artist from the history stays out when it sounds nothing alike.
        val taste = TasteProfile().record(song(1, "Metal Band"), emptyList(), 1.0, now = 1_000L)
        val fromYouTube = Track("invidious:x", "Besos", "MoratVEVO", "", TrackSource.INVIDIOUS)
        val result = engine(related, taste).recommend(listOf(fromYouTube), emptyList(), count = 8)
        assertTrue(result.isNotEmpty())
        assertTrue(result.all { it.artist in setOf("Morat", "Reik", "Leo Rizzi") })
        assertNotEquals("Morat", result.first().artist)
        assertTrue(result.count { it.artist == "Morat" } <= RadioRanker.MAX_PER_STATION_ARTIST)
    }

    @Test fun theGenreChartIsOnlyTheLastResort() = runBlocking {
        val result = engine(emptyMap()).recommend(listOf(song(50, "Nobody")), emptyList(), count = 8)
        assertTrue(result.any { it.artist == "Unrelated Star" })
    }
}
