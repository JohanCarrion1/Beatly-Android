package com.beatly.app.core.data.youtube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YoutubeLibraryApiTest {
    @Test fun mapsPlaylistItemToOfficialMusicLinkAndChoosesLargestImage() {
        val page = Json.decodeFromString(YoutubePage.serializer(), """
            {"nextPageToken":"next","items":[{"id":"item","snippet":{"title":"Canción",
            "videoOwnerChannelTitle":"Artista","resourceId":{"videoId":"abcdefghijk"},
            "thumbnails":{"default":{"url":"https://example.com/small.jpg"},"high":{"url":"https://example.com/large.jpg"}}}}]}
        """.trimIndent())
        val track = requireNotNull(page.items.single().toEntry(playlist = false))
        assertEquals("next", page.nextPageToken)
        assertEquals("https://music.youtube.com/watch?v=abcdefghijk", track.youtubeMusicUrl)
        assertEquals("https://example.com/large.jpg", track.artwork)
        assertEquals("Artista", track.subtitle)
    }

    @Test fun rejectsMalformedLinks() {
        assertNull(YoutubeItem("//bad.example", YoutubeSnippet("Lista")).toEntry(playlist = true))
        assertNull(YoutubeItem(snippet = YoutubeSnippet("Video", resourceId = YoutubeResource("value&extra"))).toEntry(playlist = false))
    }
}
