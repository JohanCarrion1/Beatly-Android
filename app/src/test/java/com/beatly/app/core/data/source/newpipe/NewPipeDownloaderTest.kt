package com.beatly.app.core.data.source.newpipe

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class NewPipeDownloaderTest {
    @Test
    fun servesRawBytesAndTextToExtractor() {
        MockWebServer().use { server ->
            val bytes = "Canción".toByteArray()
            server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
            val response = NewPipeDownloader().get(server.url("/metadata").toString())

            assertArrayEquals(bytes, response.rawResponseBody())
            assertEquals("Canción", response.responseBody())
        }
    }

    @Test
    fun deliversAsyncResponsesAndCancelsRequests() {
        MockWebServer().use { server ->
            val downloader = NewPipeDownloader()
            val result = CompletableFuture<Response>()
            server.enqueue(MockResponse().setBody("metadata"))
            downloader.getAsync(server.url("/async").toString(), object : Downloader.AsyncCallback {
                override fun onSuccess(response: Response) {
                    result.complete(response)
                }

                override fun onError(error: Exception) {
                    result.completeExceptionally(error)
                }
            })
            assertEquals("metadata", result.get(5, TimeUnit.SECONDS).responseBody())

            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val waiting = downloader.getAsync(server.url("/cancel").toString()) { }
            waiting.cancel()
            assertTrue(waiting.isCancelled)
        }
    }
}
