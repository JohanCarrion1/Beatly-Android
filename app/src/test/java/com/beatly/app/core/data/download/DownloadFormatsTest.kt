package com.beatly.app.core.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadFormatsTest {

    @Test fun recognisesAudioByItsContent() {
        assertEquals(AudioFormat.M4A, AudioTagger.detect(bytes(0, 0, 0, 0x1c) + "ftypdash".toByteArray()))
        assertEquals(AudioFormat.MP3, AudioTagger.detect("ID3".toByteArray() + bytes(4, 0, 0)))
        assertEquals(AudioFormat.MP3, AudioTagger.detect(bytes(0xFF, 0xFB, 0x90, 0x64)))
        assertEquals(AudioFormat.AAC, AudioTagger.detect(bytes(0xFF, 0xF1, 0x50, 0x80)))
        assertEquals(AudioFormat.WEBM, AudioTagger.detect(bytes(0x1A, 0x45, 0xDF, 0xA3)))
        assertEquals(AudioFormat.OGG, AudioTagger.detect("OggS".toByteArray()))
    }

    @Test fun playlistsAndErrorPagesAreNotSongs() {
        assertNull(AudioTagger.detect("#EXTM3U\n".toByteArray()))
        assertNull(AudioTagger.detect("<?xml version".toByteArray()))
        assertNull(AudioTagger.detect("{\"error\":1}".toByteArray()))
    }

    @Test fun mp3KeepsItsAudioAndReplacesTheOldTag() {
        val audio = bytes(0xFF, 0xFB, 0x90, 0x64, 5, 6, 7, 8, 9, 10, 11, 12)
        val oldTag = "ID3".toByteArray() + bytes(3, 0, 0, 0, 0, 0, 4) + bytes(0, 0, 0, 0)
        val source = File.createTempFile("song", ".mp3")
        val output = File.createTempFile("tagged", ".mp3")
        try {
            source.writeBytes(oldTag + audio)
            val cover = bytes(0xFF, 0xD8, 0xFF, 0x01)
            assertTrue(AudioTagger.tag(AudioFormat.MP3, source, output, AudioTags("Tema", "Voz", null, cover)))
            val result = output.readBytes()
            assertEquals(audio.toList(), result.takeLast(audio.size))
            val text = String(result, Charsets.ISO_8859_1)
            assertTrue("APIC" in text && "image/jpeg" in text && "TIT2" in text)
            assertEquals(1, text.split("ID3").size - 1)
        } finally {
            source.delete()
            output.delete()
        }
    }

    @Test fun asksForABiggerCoverButKeepsTheOriginalAsBackup() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abc/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg?sqp=x",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            ),
            CoverArt.candidates("invidious:abc", "https://i.ytimg.com/vi/abc/hqdefault.jpg?sqp=x"),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/x=w800-h800-l90",
            CoverArt.candidates("a", "https://lh3.googleusercontent.com/x=w120-h120-l90").first(),
        )
        assertEquals(
            "https://cdn-images.dzcdn.net/images/cover/h/1000x1000-000000-80-0-0.jpg",
            CoverArt.candidates("deezer:1", "https://cdn-images.dzcdn.net/images/cover/h/250x250-000000-80-0-0.jpg").first(),
        )
        assertEquals(emptyList<String>(), CoverArt.candidates("audius:1", null))
    }

    @Test fun cropsTheCoverToASquareWithoutBlackBars() {
        assertEquals(CoverArt.Square(105, 45, 270), CoverArt.square("https://i.ytimg.com/vi/a/hqdefault.jpg", 480, 360))
        assertEquals(CoverArt.Square(280, 0, 720), CoverArt.square("https://i.ytimg.com/vi/a/maxresdefault.jpg", 1280, 720))
        assertEquals(CoverArt.Square(0, 0, 500), CoverArt.square("https://example.com/a.jpg", 500, 500))
    }

    @Test fun savedCoversSurviveAndAnnounceThemselves() {
        val directory = File.createTempFile("covers", "").let { it.delete(); File(it.path) }
        try {
            val store = CoverStore(directory)
            assertNull(store.uriFor("deezer:1"))
            store.save("deezer:1", bytes(1, 2, 3))
            assertNotNull(store.uriFor("deezer:1"))
            assertEquals(listOf<Byte>(1, 2, 3), CoverStore(directory).read("deezer:1")!!.toList())
            assertEquals(1, store.changes.value)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
