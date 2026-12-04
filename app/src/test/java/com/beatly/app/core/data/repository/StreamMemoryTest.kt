package com.beatly.app.core.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class StreamMemoryTest {
    private val now = 1_800_000_000_000L

    @Test fun rememberedLinkSurvivesRestartUntilItExpires() {
        val file = File.createTempFile("memory", ".tsv")
        try {
            var clock = now
            val first = StreamMemory(file) { clock }
            first.put("invidious:a", "https://v.googlevideo.com/x?expire=${now / 1000 + 6 * 3600}&id=1")
            first.put("deezer:2", "https://cdn.example/a.mp3")

            val second = StreamMemory(file) { clock }
            assertEquals("https://cdn.example/a.mp3", second.get("deezer:2"))
            assertEquals(true, second.get("invidious:a") != null)
            clock += 7 * 3600_000L
            assertNull(second.get("invidious:a"))
            assertNull(StreamMemory(file) { clock }.get("deezer:2"))
        } finally {
            file.delete()
        }
    }

    @Test fun removedOrAlreadyExpiredLinksAreForgotten() {
        val memory = StreamMemory(null) { now }
        memory.put("a", "https://x/y?expire=${now / 1000 - 10}")
        assertNull(memory.get("a"))
        memory.put("b", "https://x/y.mp3")
        memory.remove("b")
        assertNull(memory.get("b"))
    }
}
