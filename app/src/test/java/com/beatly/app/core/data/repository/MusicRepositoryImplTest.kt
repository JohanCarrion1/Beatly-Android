package com.beatly.app.core.data.repository

import com.beatly.app.core.data.connectivity.AudioStreamVerifier
import com.beatly.app.core.data.remote.api.InvidiousApi
import com.beatly.app.core.data.remote.api.PipedApi
import com.beatly.app.core.data.remote.dto.InvidiousFormat
import com.beatly.app.core.data.remote.dto.InvidiousSearchItem
import com.beatly.app.core.data.remote.dto.InvidiousVideo
import com.beatly.app.core.data.remote.dto.PipedSearchItem
import com.beatly.app.core.data.remote.dto.PipedSearchResponse
import com.beatly.app.core.data.remote.dto.PipedStreamResponse
import com.beatly.app.core.data.source.InvidiousSource
import com.beatly.app.core.data.source.PipedSource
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
    @Test fun aCollaborationFoundAsAVideoCanPlayFromADifferentGateway() = runBlocking {
        MockWebServer().use { server ->
            val audio = server.url("/full-song").toString()
            server.enqueue(MockResponse().setHeader("Content-Type", "audio/mpeg").setBody("ID3 audio content"))
            val videoId = "abcdefghijk"
            val piped = object : PipedApi {
                override suspend fun search(url: String, query: String, filter: String?) =
                    if (filter == "videos" && query == "Morat París") {
                        PipedSearchResponse(listOf(
                            PipedSearchItem(
                                url = "/watch?v=$videoId", title = "Morat - París (Video oficial)",
                                uploaderName = "Morat", duration = 187,
                            ),
                        ))
                    } else PipedSearchResponse()

                override suspend fun streams(url: String) = PipedStreamResponse()
            }
            val invidious = object : InvidiousApi {
                override suspend fun search(url: String, query: String, type: String, filter: String?, page: Int?) =
                    emptyList<InvidiousSearchItem>()

                override suspend fun streams(url: String): InvidiousVideo {
                    assertTrue(url.endsWith("/$videoId"))
                    return InvidiousVideo(
                        title = "París", author = "Morat - Topic", lengthSeconds = 182,
                        adaptiveFormats = listOf(InvidiousFormat(url = audio, type = "audio/mpeg")),
                    )
                }
            }
            val repository = MusicRepositoryImpl(
                sources = emptyList(),
                verifier = AudioStreamVerifier(OkHttpClient()),
                piped = PipedSource(piped),
                invidious = InvidiousSource(invidious) { "" },
            )
            val wanted = Track(
                "deezer:1", "París", "Morat & Duki", "https://preview", TrackSource.DEEZER,
                durationSeconds = 182, previewOnly = true,
            )

            val playable = repository.resolvePlayable(wanted)

            assertEquals(wanted.copy(audioUrl = audio, previewOnly = false), playable)
            assertEquals(1, server.requestCount)
        }
    }

}
