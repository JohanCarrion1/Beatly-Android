package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.InvidiousApi
import com.beatly.app.core.data.remote.dto.InvidiousSearchItem
import com.beatly.app.core.data.remote.dto.InvidiousVideo
import com.beatly.app.core.data.remote.dto.InvidiousFormat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class InvidiousSourceTest {
    @Test fun exactVideoResolutionUsesTheDocumentedVideosEndpoint() = runBlocking {
        val urls = mutableListOf<String>()
        val api = object : InvidiousApi {
            override suspend fun search(url: String, query: String, type: String, filter: String?, page: Int?) =
                emptyList<InvidiousSearchItem>()
            override suspend fun streams(url: String): InvidiousVideo {
                urls.add(url)
                return InvidiousVideo(
                    title = "Hello", author = "Adele", lengthSeconds = 295,
                    adaptiveFormats = listOf(InvidiousFormat(url = "https://audio", type = "audio/mp4", bitrate = 128000)),
                )
            }
        }
        val track = InvidiousSource(api) { "https://instance.test" }.resolveById("video-id")
        assertEquals("https://audio", track?.audioUrl)
        assertTrue(urls.isNotEmpty())
        assertTrue(urls.all { it.endsWith("/api/v1/videos/video-id") })
    }

    @Test fun fastResponseWithADeadLinkDoesNotHideAWorkingAlternate() = runTest {
        val api = object : InvidiousApi {
            override suspend fun search(url: String, query: String, type: String, filter: String?, page: Int?) =
                emptyList<InvidiousSearchItem>()

            override suspend fun streams(url: String): InvidiousVideo {
                val formats = when {
                    url.startsWith("https://fast.test/") -> listOf(InvidiousFormat("https://expired", "audio/mp4", 128_000))
                    url.startsWith("https://working.test/") -> {
                        delay(20)
                        listOf(
                            InvidiousFormat("https://expired", "audio/mp4", 128_000),
                            InvidiousFormat("https://working-audio", "audio/webm", 96_000),
                        )
                    }
                    else -> throw IOException("Unreachable instance")
                }
                return InvidiousVideo("Canción", "Artista", 230, formats)
            }
        }
        val source = InvidiousSource(api) { "https://fast.test,https://working.test" }
        val resolved = source.resolveById("video-id") { it.audioUrl == "https://working-audio" }
        assertEquals("https://working-audio", resolved?.audioUrl)
    }
}
