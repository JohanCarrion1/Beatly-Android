package com.beatly.app.core.common

import org.junit.Assert.*
import org.junit.Test

class LrcParserTest {
    @Test fun videoIntrosAndDifferentEditsCannotUseAnotherRecordingsTiming() {
        assertTrue(LyricsTiming.matchesDuration(195, 195.8))
        assertFalse(LyricsTiming.matchesDuration(215, 195.0))
        assertFalse(LyricsTiming.matchesDuration(195, null))
    }

    @Test fun timestampsFollowPlaybackAndSeekingInBothDirections() {
        val lyrics = SongLyrics(lines = LrcParser.parse("[00:01.25]Primera\n[00:03.500]Segunda\n[00:07]Tercera"))
        assertEquals(listOf(1250L, 3500L, 7000L), lyrics.lines.map { it.timeMs })
        assertEquals(-1, lyrics.activeIndex(1000))
        assertEquals(0, lyrics.activeIndex(1250))
        assertEquals(2, lyrics.activeIndex(8000))
        assertEquals(1, lyrics.activeIndex(4000))
    }
    @Test fun repeatedChorusesAndOffsetsKeepTheirRealTimes() {
        val rows = LrcParser.parse("[ar:Artista]\n[offset:-250]\n[00:02.00][00:42.50]Coro\n[00:00.10]Inicio")
        assertEquals(listOf(0L, 1750L, 42250L), rows.map { it.timeMs })
        assertEquals(listOf("Inicio", "Coro", "Coro"), rows.map { it.text })
    }
    @Test fun plainTextIsNeverGivenInventedTimestamps() {
        assertTrue(LrcParser.parse("Línea sin sincronización\nOtra línea").isEmpty())
        assertEquals(-1, SongLyrics(plain = "Letra sin tiempos").activeIndex(60000))
    }
    @Test fun emptyTimedLinesRemainAsInstrumentalGaps() {
        val rows = LrcParser.parse("[00:02.0]Voz\n[00:05.0]\n[00:10.0]Voz")
        assertEquals("", rows[1].text)
        assertEquals(1, SongLyrics(lines = rows).activeIndex(7000))
    }
}
