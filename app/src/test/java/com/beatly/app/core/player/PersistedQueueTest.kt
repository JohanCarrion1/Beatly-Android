package com.beatly.app.core.player

import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersistedQueueTest {
    @Test
    fun legacyQueueRestoresTrackIdentityWithoutAStoredPosition() {
        val oldQueue = """
            {"index":0,"items":[{"id":"deezer:17","title":"Song","artist":"Artist","uri":"https://example.org/song.mp3"}]}
        """.trimIndent()
        val queue = Json.decodeFromString<PersistedQueue>(oldQueue)
        val track = queue.items.single().toTrack()
        assertEquals(0L, queue.positionMs)
        assertEquals("deezer:17", track.id)
        assertEquals(TrackSource.DEEZER, track.source)
        assertNull(track.localUri)
    }

    @Test
    fun roundTripKeepsOrderPositionAndRemoteMetadataOfDownloads() {
        val remote = Track(
            id = "jamendo:42",
            title = "Song",
            artist = "Artist",
            audioUrl = "https://example.org/song.mp3",
            source = TrackSource.JAMENDO,
            album = "Album",
        )
        val localUri = "content://com.beatly.app/song"
        val downloaded = PersistedTrack(remote.id, remote.title, remote.artist, localUri, track = RecentTrack.from(remote))
        val other = PersistedTrack("audius:1", "Other", "Artist", "https://example.org/other.mp3")
        val queue = PersistedQueue(listOf(other, downloaded), index = 1, positionMs = 42_000L)
        val decoded = Json.decodeFromString<PersistedQueue>(Json.encodeToString(queue))

        assertEquals(queue, decoded)
        assertEquals(remote.copy(localUri = localUri), decoded.items[decoded.index].toTrack())
    }
}
