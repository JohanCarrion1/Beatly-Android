package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.*
import org.junit.Test

class ArtistFilterTest {
    private fun track(artist: String, title: String = "Song", artistId: String? = null) =
        Track("x:$artist$title", title, artist, "", TrackSource.DEEZER, artistId = artistId)

    @Test fun onlySongsPerformedByTheArtistBelong() {
        assertTrue(ArtistFilter.belongsTo(track("Corazón Serrano"), "corazon serrano"))
        assertTrue(ArtistFilter.belongsTo(track("CorazonSerranoVEVO"), "Corazón Serrano"))
        assertTrue(ArtistFilter.belongsTo(track("Bad Bunny - Topic"), "Bad Bunny"))
        assertTrue(ArtistFilter.belongsTo(track("Jhayco, Bad Bunny"), "Bad Bunny"))
        assertTrue(ArtistFilter.belongsTo(track("Drake", "Mia (feat. Bad Bunny)"), "Bad Bunny"))
        assertTrue(ArtistFilter.belongsTo(track("Some Label", "Bad Bunny - Dákiti"), "Bad Bunny"))
        assertTrue(ArtistFilter.belongsTo(track("Simon & Garfunkel"), "Simon & Garfunkel"))
    }

    @Test fun mentionsAndLookalikesDoNotBelong() {
        assertFalse(ArtistFilter.belongsTo(track("DJ Mix", "Tributo a Bad Bunny"), "Bad Bunny"))
        assertFalse(ArtistFilter.belongsTo(track("Nirvana"), "Ana"))
        assertFalse(ArtistFilter.belongsTo(track("Bad Bunny Karaoke Band"), "Bad Bunny"))
        assertFalse(ArtistFilter.belongsTo(track("Porta", "Bad Bunny type beat"), "Bad Bunny"))
    }

    @Test fun queryNamingAnArtistSelectsTheMostFollowedOne() {
        val artists = listOf(Artist("1", "Grupo 5", fanCount = 50), Artist("2", "Grupo 5", fanCount = 90_000))
        assertEquals("2", ArtistFilter.artistForQuery("grupo 5", artists, emptyList())?.id)
        assertEquals("2", ArtistFilter.artistForQuery("canciones de Grupo 5", artists, emptyList())?.id)
    }

    @Test fun songSearchesAreNotTurnedIntoArtistPages() {
        val famous = listOf(Artist("1", "Luis Fonsi", fanCount = 3_000_000))
        assertNull(ArtistFilter.artistForQuery("despacito luis fonsi", famous, emptyList()))
        val tiny = listOf(Artist("2", "Despacito", fanCount = 3))
        assertNull(ArtistFilter.artistForQuery("despacito", tiny, listOf(track("Luis Fonsi", "Despacito"))))
    }

    @Test fun partiallyTypedPopularNameIsRecognised() {
        val artists = listOf(Artist("1", "Corazón Serrano", fanCount = 80_000))
        assertEquals("1", ArtistFilter.artistForQuery("corazon serr", artists, emptyList())?.id)
        assertNull(ArtistFilter.artistForQuery("cora", artists, emptyList()))
    }
}
