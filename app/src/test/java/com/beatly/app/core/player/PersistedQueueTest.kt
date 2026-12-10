package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PersistedQueueTest {
    @Test
    fun legacyQueueUsesTheBeginningOfTheSelectedTrack() {
        val queue = Json.decodeFromString<PersistedQueue>(
            """{"index":0,"items":[{"id":"deezer:17","title":"Song","artist":"Artist","uri":"https://example.org/song.mp3"}]}""",
        )
        assertEquals(0L, queue.positionMs)
        assertEquals("deezer:17", queue.items[queue.index].id)
    }

    @Test
    fun savesQueueOrderPlaybackRequestAndTheSelectedPosition() {
        val first = PersistedTrack("audius:1", "First", "Artist", "https://example.org/1.mp3")
        val track = Track("audius:2", "Second", "Artist", "https://example.org/2.mp3", TrackSource.AUDIUS)
        val second = PersistedTrack(track.id, track.title, track.artist, PlaybackRequest.encode(track), track = track)
        val original = PersistedQueue(listOf(first, second), index = 1, positionMs = 42_000L)
        val restored = Json.decodeFromString<PersistedQueue>(Json.encodeToString(original))
        assertEquals(original, restored)
        assertEquals(track, PlaybackRequest.decode(restored.items[restored.index].uri))
    }
}
