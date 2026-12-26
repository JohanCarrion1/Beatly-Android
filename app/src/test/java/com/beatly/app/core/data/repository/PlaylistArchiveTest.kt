package com.beatly.app.core.data.repository

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistArchiveTest {
    @Test fun keepsOrderAndDropsTransientPlaybackAndLocalPaths() {
        val second = Track("deezer:22", "Pista dos", "Artista", "https://example.com/private-token", TrackSource.DEEZER,
            localUri = "content://local/download", previewOnly = true)
        val first = second.copy(id = "deezer:11", title = "Pista uno")
        val bytes = ByteArrayOutputStream().also { PlaylistArchive.write(it, "Lista", listOf(first, second)) }.toByteArray()
        val (name, tracks) = PlaylistArchive.read(bytes.inputStream())
        assertEquals("Lista", name)
        assertEquals(listOf("deezer:11", "deezer:22"), tracks.map(Track::id))
        assertFalse(bytes.decodeToString().contains("private-token"))
        assertNull(tracks.last().localUri)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownFormat() {
        PlaylistArchive.read("""{"format":2,"name":"Lista","tracks":[]}""".byteInputStream())
    }
}
