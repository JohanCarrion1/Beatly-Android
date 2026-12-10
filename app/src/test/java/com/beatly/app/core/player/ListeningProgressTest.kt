package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListeningProgressTest {
    private val track = Track("track", "Canción", "Artista", "", TrackSource.AUDIUS)
    private val progress = ListeningProgress()

    @Test
    fun pausesAndBufferingDoNotCountAsListening() {
        assertNull(progress.update(track, false, 0L))
        assertNull(progress.update(track, true, 90_000L))
        assertNull(progress.update(track, false, 96_000L))
        assertNull(progress.update(track, true, 190_000L))
        assertNull(progress.update(track, true, 193_999L))
        assertEquals(track, progress.update(track, true, 194_000L))
        assertNull(progress.update(track, true, 294_000L))
    }

    @Test
    fun repeatedItemsCountAsSeparateListens() {
        assertNull(progress.update(track, true, 0L))
        assertEquals(track, progress.update(track, true, 10_001L, transitioned = true))
        assertEquals(track, progress.update(track, true, 20_001L))
        assertNull(progress.update(track, false, 20_002L))
    }

    @Test
    fun skippingEarlyDoesNotCreditTheNextSongWithPreviousListeningTime() {
        val next = track.copy(id = "next")
        assertNull(progress.update(track, true, 0L))
        assertNull(progress.update(next, true, 9_999L, transitioned = true))
        assertNull(progress.update(next, true, 10_000L))
        assertEquals(next, progress.update(next, true, 19_999L))
    }

    @Test
    fun shortTracksCanQualifyBeforeEnding() {
        val short = track.copy(durationSeconds = 4)
        assertNull(progress.update(short, true, 0L))
        assertEquals(short, progress.update(null, false, 4_000L, transitioned = true))
    }
}
