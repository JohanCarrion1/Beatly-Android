package com.beatly.app.core.data.source.newpipe

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class NewPipeDownloaderTest {
    @Test
    fun sendsTheExtractorRequestAndReadsUtf8Metadata() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json; charset=utf-8")
                .setBody("""{"name":"Canción"}"""))
            val request = """{"query":"Meant to Be"}""".toByteArray()
            val url = server.url("/search").toString()
            val response = NewPipeDownloader().postWithContentTypeJson(url, emptyMap(), request)

            assertEquals(url, response.latestUrl())
            assertEquals("""{"name":"Canción"}""", response.responseBody())
            val received = server.takeRequest()
            assertEquals("POST", received.method)
            assertArrayEquals(request, received.body.readByteArray())
        }
    }
}
