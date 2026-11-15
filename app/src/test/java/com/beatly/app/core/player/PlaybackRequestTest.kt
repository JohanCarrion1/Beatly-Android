package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.*
import org.junit.Test

class PlaybackRequestTest {
    @Test fun queueDescriptorRetainsIdentityAndPreviewFlagAfterRestart() {
        val track = Track("deezer:12", "Corazón / Love?", "Álvaro", "https://preview", TrackSource.DEEZER,
            durationSeconds = 240, previewOnly = true)
        assertEquals(track, PlaybackRequest.decode(PlaybackRequest.encode(track)))
    }

    @Test fun oldQueueItemsRecoverResolvableCatalogueIdentity() {
        val track = PlaybackRequest.restoreLegacy("deezer:12", "Song", "Artist", "https://expired", null)
        assertTrue(track.previewOnly)
        assertEquals(TrackSource.DEEZER, track.source)
        assertEquals("deezer:12", track.id)
    }

    @Test fun localDownloadsRemainOffline() {
        val track = PlaybackRequest.restoreLegacy("deezer:12", "Song", "Artist", "content://media/12", null)
        assertEquals("content://media/12", track.localUri)
    }

    @Test fun invalidDescriptorsDoNotCrashThePlayer() {
        assertNull(PlaybackRequest.decode("beatly://track/broken"))
        assertNull(PlaybackRequest.decode("https://audio"))
    }
}
