package com.beatly.app.core.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {
    @Test
    fun parsesVideoLinksWithoutLosingTheirIdentity() {
        for (link in listOf(
            "https://www.youtube.com/watch?t=8&v=abc123_X-yZ",
            "https://youtu.be/abc123_X-yZ?si=example",
            "youtube.com/shorts/abc123_X-yZ",
            "https://youtube.com/live/abc123_X-yZ",
            "https://music.youtube.com/watch?v=abc123_X-yZ",
        )) {
            assertEquals(link, YouTubeLink("abc123_X-yZ", null), YouTubeLink.parse(link))
        }
    }

    @Test
    fun parsesPlaylistWithOrWithoutAVideo() {
        assertEquals(
            YouTubeLink(null, "PL_Test-123"),
            YouTubeLink.parse("https://music.youtube.com/playlist?list=PL_Test-123"),
        )
        assertEquals(
            YouTubeLink("abc123_X-yZ", "PL_Test-123"),
            YouTubeLink.parse("https://www.youtube.com/watch?v=abc123_X-yZ&list=PL_Test-123"),
        )
    }

    @Test
    fun rejectsLookalikeHostsAndInvalidIds() {
        for (link in listOf(
            "https://youtube.com.example.org/watch?v=abc123_X-yZ",
            "https://youtube.com@localhost/watch?v=abc123_X-yZ",
            "https://person@youtube.com/watch?v=abc123_X-yZ",
            "https://youtube.com:8080/watch?v=abc123_X-yZ",
            "https://youtube.com/watch?v=abc123",
            "https://youtube.com/playlist?list=PL_Test%26v=x",
        )) assertNull(link, YouTubeLink.parse(link))
    }
}
