package com.beatly.app.core.data.source

import org.junit.Assert.assertEquals
import org.junit.Test

class NzikPlaylistCsvTest {
    @Test
    fun groupsNzikSongsByPlaylistAndKeepsTheirOrder() {
        val csv = """
            PlaylistBrowseId,PlaylistName,MediaId,Title,Artists,ThumbnailUrl,Duration
            PL1,Cumbia,abcdefghijk,"Una canción, otra versión",Néctar,,4:02
            PL1,Cumbia,ABCDEF12345,Otra,Lérida,,180
            PL2,Rock,ABCDEFGHIJK,Una más,Artista,,1:04:02
        """.trimIndent()
        val lists = csv.byteInputStream().use(NzikPlaylistCsv::read)

        assertEquals(listOf("Cumbia", "Rock"), lists.map { it.name })
        assertEquals(listOf(242, 180), lists.first().tracks.map { it.durationSeconds })
        assertEquals("Una canción, otra versión", lists.first().tracks.first().title)
        assertEquals("invidious:ABCDEF12345", lists.first().tracks.last().id)
        assertEquals(3842, lists.last().tracks.single().durationSeconds)
    }
}
