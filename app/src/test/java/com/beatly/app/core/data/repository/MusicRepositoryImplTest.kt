package com.beatly.app.core.data.repository

import com.beatly.app.core.data.connectivity.AudioStreamVerifier
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class MusicRepositoryImplTest {
    @Test fun directAudioIsVerifiedCachedAndCanBeInvalidated() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "audio/mpeg").setBody("ID3 audio content"))
            val track = Track("audius:1", "Song", "Artist", server.url("/audio").toString(), TrackSource.AUDIUS)
            val repository = MusicRepositoryImpl(emptyList(), AudioStreamVerifier(OkHttpClient()))
            assertEquals(track, repository.resolvePlayable(track))
            assertEquals(track, repository.resolvePlayable(track))
            assertEquals(1, server.requestCount)
            // The original failed URL must not immediately be selected from the cache again.
            assertTrue(repository.resolvePlayable(track, forceRefresh = true).audioUrl.isEmpty())
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun excludedUrlCannotBeReusedFromMemoryOrTheOriginalTrack() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "audio/mpeg").setBody("ID3 audio content"))
            val track = Track("audius:1", "Song", "Artist", server.url("/audio").toString(), TrackSource.AUDIUS)
            val repository = MusicRepositoryImpl(emptyList(), AudioStreamVerifier(OkHttpClient()))
            assertEquals(track, repository.resolvePlayable(track))
            assertTrue(repository.resolvePlayable(track, excludedAudioUrls = setOf(track.audioUrl)).audioUrl.isEmpty())
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun anUnavailableCatalogueTrackIsNotPlayedAsAThirtySecondPreview() = runBlocking {
        val track = Track("deezer:1", "Hello", "Adele", "https://preview", TrackSource.DEEZER, previewOnly = true)
        val repository = MusicRepositoryImpl(emptyList(), AudioStreamVerifier(OkHttpClient()))
        val result = repository.resolvePlayable(track)
        assertTrue(result.audioUrl.isEmpty())
        assertEquals(track.id, result.id)
        assertEquals(track.artist, result.artist)
        assertEquals(track.title, result.title)
    }

    @Test fun downloadedAudioStaysLocalWithoutAnyResolver() = runBlocking {
        val track = Track("deezer:1", "Hello", "Adele", "", TrackSource.DEEZER, localUri = "content://media/1")
        val repository = MusicRepositoryImpl(emptyList(), AudioStreamVerifier(OkHttpClient()))
        assertEquals(track, repository.resolvePlayable(track))
    }
}
