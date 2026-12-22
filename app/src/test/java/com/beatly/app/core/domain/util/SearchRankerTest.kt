package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchRankerTest {
    private fun t(title: String, artist: String, pop: Long = 0, source: TrackSource = TrackSource.DEEZER, id: String? = null) =
        Track(id ?: "$source:$title$artist", title, artist, "", source, popularity = pop)

    @Test fun theExactSongComesFirstAndUnrelatedTitlesAreDropped() {
        val results = listOf(
            t("Una Noche en Medellín", "Cris MJ", 900_000),
            t("una noche", "alleh"),
            t("Un Año Más", "Carlos Rivera"),
            t("Un Año", "Sebastian Yatra", 500_000),
            t("Una Noche Más", "Kevin Roldan"),
            t("Un Año (En Vivo)", "Sebastian Yatra"),
            t("Un Año Sin Lluvia", "Selena Gomez"),
            t("Un Año Mas", "Mecano"),
        )
        val ranked = SearchRanker.rank("un año", results).map { it.title }
        assertEquals("Un Año", ranked.first())
        assertFalse("Una Noche en Medellín" in ranked)
        assertFalse("una noche" in ranked)
    }

    @Test fun artistPlusSongFindsTheRightRecording() {
        val results = listOf(
            t("Duele", "Otro Artista"),
            t("Duele", "Reik", 300_000),
            t("Reik - Duele (Video Oficial)", "ReikVEVO", source = TrackSource.INVIDIOUS),
            t("Cuando Duele", "Reik"),
            t("Peligro", "Reik"),
        )
        val ranked = SearchRanker.rank("duele reik", results)
        assertEquals("Duele", ranked.first().title)
        assertEquals("Reik", ranked.first().artist)
    }

    @Test fun covers_karaoke_and_remixes_go_after_the_original() {
        val results = listOf(
            t("Despacito (Karaoke Version)", "Karaoke Hits", 800_000),
            t("Despacito (Remix)", "Luis Fonsi", 700_000),
            t("Despacito", "Luis Fonsi", 600_000),
            t("Despacito Cover", "Ana", 1),
        )
        val ranked = SearchRanker.rank("despacito", results).map { it.title }
        assertEquals("Despacito", ranked.first())
        assertEquals("Despacito (Remix)", ranked[1])
    }

    @Test fun typosAndHalfTypedWordsStillMatch() {
        val results = listOf(t("Bohemian Rhapsody", "Queen"), t("Another One Bites the Dust", "Queen"), t("Radio Ga Ga", "Queen"), t("Under Pressure", "Queen"), t("Killer Queen", "Queen"))
        assertEquals("Bohemian Rhapsody", SearchRanker.rank("bohemian rapsody", results).first().title)
        assertEquals("Under Pressure", SearchRanker.rank("under pres", results).first().title)
    }

    @Test fun unrelatedResultsAreRejectedEvenWhenThereAreOnlyAFew() {
        val results = listOf(t("Meant to Burn", "Alguien"), t("Meant to Fly", "Alguien"))
        assertTrue(SearchRanker.rank("meant to be", results).isEmpty())
    }

    @Test fun theSongMeantToBeTakesPrecedenceOverAnArtistWithTheSameName() {
        val artist = Artist("250", "Meant to Be", null, 250, 1)
        val song = t("Meant to Be (feat. Florida Georgia Line)", "Bebe Rexha")
        assertNull(ArtistFilter.artistForQuery("meant to be", listOf(artist), listOf(song)))
        assertNull(ArtistFilter.artistForQuery("meant to be", listOf(artist), emptyList()))
        assertEquals(listOf(song), SearchRanker.rank("meant to be", listOf(t("Meant to Fly", "Otra banda"), song)))
        assertEquals("250", ArtistFilter.artistForQuery("canciones de Meant to Be", listOf(artist), emptyList())?.id)
    }

    @Test fun anArtistAndTitleQueryRequiresBothParts() {
        val wanted = t("París", "Morat & Duki")
        val wrongArtist = t("París", "Sebastián Yatra")
        val wrongTitle = t("Salir Con Vida", "Morat")
        assertEquals(listOf(wanted), SearchRanker.rank("morat parís", listOf(wrongArtist, wanted, wrongTitle)))
    }

    @Test fun junkIsRecognisedOnlyWhenNotRequested() {
        assertTrue(TrackNoise.isJunk(t("Hit (Karaoke Version)", "Karaoke Hits")))
        assertFalse(TrackNoise.isJunk(t("Hit (Karaoke Version)", "Karaoke Hits"), "hit karaoke"))
        assertTrue(TrackNoise.isJunk(t("Endel Sleep Soundscape", "Endel")))
        assertFalse(TrackNoise.isJunk(t("Recover", "Chvrches")))
    }

    @Test fun aSongTitleThatIsAlsoAnArtistNameIsASongSearch() {
        val artist = Artist("7", "Un Año", null, 40_000, 1)
        val songs = listOf(t("Un Año", "Sebastian Yatra"), t("Un Año", "Reik"), t("Un Año Más", "Carlos Rivera"))
        assertNull(ArtistFilter.artistForQuery("un año", listOf(artist), songs))
        val star = Artist("8", "Un Año", null, 5_000_000, 1)
        assertNull(ArtistFilter.artistForQuery("un año", listOf(star), songs))
        assertEquals("8", ArtistFilter.artistForQuery("canciones de un año", listOf(star), songs)?.id)
    }

    @Test fun typingTheStartOfASongIsNotAnArtistSearch() {
        val artist = Artist("9", "Bailando Sola Band", null, 80_000, 3)
        val songs = listOf(t("Bailando Sola", "Rosana"), t("Bailando", "Enrique Iglesias"))
        assertNull(ArtistFilter.artistForQuery("bailando sol", listOf(artist), songs))
    }

    @Test fun fanUploadsOfACatalogueSongAreDropped_butVersionsStay() {
        val studio = t("Someone I Used to Know", "Morat, James TW", 400_000)
        val upload = t("Someone I Used to know - Morat ft. James TW (Inglés/Español)", "Moratlandia", source = TrackSource.INVIDIOUS)
        val official = t("Morat, James TW - Someone I Used to Know (Official Video)", "MoratVEVO", source = TrackSource.INVIDIOUS)
        val live = t("Someone I Used to Know (Live)", "Morat", source = TrackSource.INVIDIOUS)
        val other = t("Someone I Used to Know", "Gotye", 900_000)
        val kept = SearchRanker.dropShadowedUploads(listOf(studio, upload, official, live, other))
        assertEquals(listOf(studio, live, other), kept)
    }
}
