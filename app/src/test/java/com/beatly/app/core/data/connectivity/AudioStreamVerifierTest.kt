package com.beatly.app.core.data.connectivity

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class AudioStreamVerifierTest {
    private fun check(response: MockResponse, expected: Boolean) = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(response)
            val track = Track("test:1", "Hello", "Adele", server.url("/audio").toString(), TrackSource.AUDIUS)
            assertEquals(expected, AudioStreamVerifier(OkHttpClient()).isPlayable(track))
            assertEquals("bytes=0-1023", server.takeRequest().getHeader("Range"))
        }
    }

    @Test fun acceptsActualAudioRange() = check(
        MockResponse().setResponseCode(206).setHeader("Content-Type", "audio/mpeg").setBody("ID3 real audio bytes"), true)
    @Test fun rejectsExpiredStreams() = check(MockResponse().setResponseCode(403), false)
    @Test fun rejectsErrorJsonReturnedWithSuccessStatus() = check(
        MockResponse().setHeader("Content-Type", "application/json").setBody("{\"error\":\"unavailable\"}"), false)
    @Test fun rejectsHtmlMasqueradingAsAudio() = check(
        MockResponse().setHeader("Content-Type", "audio/mpeg").setBody("<html>blocked</html>"), false)
    @Test fun rejectsEmptyStreams() = check(MockResponse().setHeader("Content-Type", "audio/mpeg"), false)

    @Test fun acceptsFlacFromAServerThatRejectsRangeRequests() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(416))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/octet-stream")
                .setBody("fLaC sample header"))
            val track = Track("test:1", "Hello", "Adele", server.url("/audio").toString(), TrackSource.AUDIUS)
            assertTrue(AudioStreamVerifier(OkHttpClient()).isPlayable(track))
            assertEquals("bytes=0-1023", server.takeRequest().getHeader("Range"))
            assertNull(server.takeRequest().getHeader("Range"))
        }
    }
}
