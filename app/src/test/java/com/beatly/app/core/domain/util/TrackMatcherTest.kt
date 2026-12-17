package com.beatly.app.core.domain.util

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class TrackMatcherTest {
    @org.junit.Test fun officialMusicVideoLabelDoesNotHideTheRecording() {
        org.junit.Assert.assertTrue(TrackMatcher.isMatch("Hello", "Adele - Hello (Official Music Video)", "Adele", "AdeleVEVO"))
        org.junit.Assert.assertTrue(TrackMatcher.isMatch("Music", "Madonna - Music (Official Music Video)", "Madonna", "Madonna"))
        org.junit.Assert.assertFalse(TrackMatcher.isMatch("Hello", "Adele - Hello (Cover Music Video)", "Adele", "Adele"))
    }

    @Test fun sameTitleFromAnotherArtistIsNotTheSameSong() {
        assertFalse(TrackMatcher.isMatch("Hello", "Hello", "Adele", "Lionel Richie"))
        assertFalse(TrackMatcher.isMatch("La Bella y la Bestia", "La Bella y la Bestia", "Porta", "Disney"))
        assertFalse(TrackMatcher.isMatch("Love", "Love", "Love", "Another Artist"))
    }

    @Test fun officialArtistAndDecoratedTitleMatch() {
        assertTrue(TrackMatcher.isMatch(
            "Propuesta Indecente", "Romeo Santos - Propuesta Indecente (Official Video)",
            "Romeo Santos", "RomeoSantosVEVO",
        ))
        assertTrue(TrackMatcher.isMatch("Corazón", "Corazon (Official Audio)", "Maluma", "Maluma - Topic"))
        assertTrue(TrackMatcher.isMatch("Love Story", "Love Story", "Love", "Love"))
        assertTrue(TrackMatcher.isMatch("Rojo", "Rojo (Official Video)", "J Balvin", "JBalvinVEVO"))
        assertTrue(TrackMatcher.isMatch("Rojo", "JBalvin - Rojo", "J Balvin", "JBalvinVEVO"))
    }

    @Test fun differentRecordingsAreRejected() {
        for (version in listOf("Cover", "Remix", "Live", "Instrumental", "Karaoke", "Acústico", "Slowed")) {
            assertFalse(version, TrackMatcher.isMatch("Hello", "Hello (" + version + ")", "Adele", "Adele"))
        }
        assertFalse(TrackMatcher.isMatch("Hello", "Hello en vivo", "Adele", "Adele"))
        assertTrue(TrackMatcher.isMatch("Hello (Live)", "Hello [Live]", "Adele", "Adele"))
    }

    @Test fun partialWordsAndLongerTitlesDoNotMasqueradeAsMatches() {
        assertFalse(TrackMatcher.isMatch("Hello", "Hello Stranger", "Adele", "Adele"))
        assertEquals(0.0, TrackMatcher.tokenContainment("Ana", "Nirvana"), 0.0)
        assertFalse(TrackMatcher.isMatch("Love", "Lovely", "Artist", "Artist"))
    }

    @Test fun durationRejectsAnUnrelatedRecordingButAllowsShortVideoIntros() {
        assertFalse(TrackMatcher.durationMatches(240, 30))
        assertTrue(TrackMatcher.durationMatches(240, 250))
        assertTrue(TrackMatcher.durationMatches(null, 250))
    }

    @Test fun unicodeAndDeviceLocaleDoNotBreakIdentity() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr"))
            assertTrue(TrackMatcher.isMatch("I Will", "I Will (Official Audio)", "Artist", "Artist"))
            assertTrue(TrackMatcher.isMatch("Любовь", "Любовь", "Артист", "Артист"))
        } finally { Locale.setDefault(before) }
    }

    @Test fun dedupeKeepsCoversSeparate() {
        assertEquals(TrackMatcher.dedupeKey("Hello", "Adele"), TrackMatcher.dedupeKey("Hello (Official Video)", "Adele"))
        assertNotEquals(TrackMatcher.dedupeKey("Hello", "Adele"), TrackMatcher.dedupeKey("Hello (Cover)", "Adele"))
    }
}

class TrackMatcherDecorationTest {
    @Test fun featuringAndRemasterLabelsDoNotMakeASongUnavailable() {
        assertTrue(TrackMatcher.isMatch("Despacito (feat. Daddy Yankee)", "Despacito", "Luis Fonsi", "Luis Fonsi"))
        assertTrue(TrackMatcher.isMatch("Despacito", "Luis Fonsi - Despacito ft. Daddy Yankee", "Luis Fonsi", "LuisFonsiVEVO"))
        assertTrue(TrackMatcher.isMatch("Africa - Remastered 2018", "Africa", "Toto", "Toto"))
        assertTrue(TrackMatcher.isMatch("Dákiti", "Bad Bunny, Jhayco - Dákiti (Video Oficial)", "Bad Bunny", "Bad Bunny"))
        assertTrue(TrackMatcher.isMatch("Efecto", "Bad Bunny - Efecto (360° Visualizer) | Un Verano Sin Ti", "Bad Bunny", "Bad Bunny"))
    }

    @Test fun aCollaboratorCreditMatchesThePrimaryArtistsOfficialRelease() {
        assertTrue(TrackMatcher.isMatch(
            "París", "Morat - París (Video oficial)", "Morat & Duki", "Morat - Topic",
        ))
        assertTrue(TrackMatcher.acceptsDuration(182, 212, "Morat & Duki", "Morat - Topic"))
        assertFalse(TrackMatcher.isMatch(
            "París", "París", "Morat & Duki", "Sebastián Yatra & Gus",
        ))
        assertFalse(TrackMatcher.isMatch(
            "París", "Morat - París en vivo", "Morat & Duki", "Morat",
        ))
    }

    @Test fun decorationCleanupStillRejectsOtherRecordings() {
        assertFalse(TrackMatcher.isMatch("Despacito", "Despacito (Remix) (feat. Justin Bieber)", "Luis Fonsi", "Luis Fonsi"))
        assertFalse(TrackMatcher.isMatch("Hello", "Adele - Hello | En Vivo", "Adele", "Adele"))
        assertFalse(TrackMatcher.isMatch("Africa", "Africa - Live", "Toto", "Toto"))
        assertFalse(TrackMatcher.isMatch("Song (Part 2)", "Song (Part 1)", "Artist", "Artist"))
    }

    @Test fun onlyTheArtistsOwnUploadMayHaveALongIntro() {
        assertTrue(TrackMatcher.acceptsDuration(200, 250, "Bad Bunny", "Bad Bunny - Topic"))
        assertFalse(TrackMatcher.acceptsDuration(200, 250, "Bad Bunny", "Random Uploads"))
        assertFalse(TrackMatcher.acceptsDuration(200, 400, "Bad Bunny", "Bad Bunny"))
    }
}
