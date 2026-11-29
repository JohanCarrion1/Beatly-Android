package com.beatly.app.core.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class Mp4TaggerTest {

    private val audio = "AUDIO-DE-LA-CANCION".toByteArray()
    private val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3, 4)
    private val tags = AudioTags("Canción", "Artista", "Álbum", cover)

    @Test fun writesCoverWithTheLayoutPlayersExpect() {
        val result = tag(song(moovFirst = true))!!

        val covr = find(result, "moov", "udta", "meta", "ilst", "covr", "data")!!
        assertEquals(13, ByteBuffer.wrap(covr).getInt(0))
        assertEquals(cover.toList(), covr.drop(8))
        val title = find(result, "moov", "udta", "meta", "ilst", "©nam", "data")!!
        assertEquals("Canción", String(title, 8, title.size - 8, Charsets.UTF_8))
    }

    @Test fun keepsAudioOffsetsValidWhenMoovComesFirst() {
        val result = tag(song(moovFirst = true))!!

        assertEquals(audio.toList(), audioAtFirstChunk(result))
    }

    @Test fun leavesOffsetsAloneWhenMoovComesLast() {
        val result = tag(song(moovFirst = false))!!

        assertEquals(audio.toList(), audioAtFirstChunk(result))
    }

    @Test fun taggingTwiceReplacesTheCoverInsteadOfRepeatingIt() {
        val once = tag(song(moovFirst = true))!!
        val twice = tag(once)!!

        assertEquals(once.toList(), twice.toList())
        assertEquals(audio.toList(), audioAtFirstChunk(twice))
    }

    @Test fun movesTheAbsolutePositionOfFragments() {
        val moov = moov(chunkOffset = 0)
        val start = ftyp().size + moov.size
        // tfhd con base-data-offset: apunta justo al audio que sigue al moof.
        fun moof(position: Long) = box("moof", box("traf", box("tfhd", int(1) + int(1) + long(position))))
        val data = start + moof(0).size + 8
        val source = ftyp() + moov + moof(data.toLong()) + box("mdat", audio)

        val result = tag(source)!!

        val tfhd = find(result, "moof", "traf", "tfhd")!!
        val position = ByteBuffer.wrap(tfhd).getLong(8).toInt()
        assertEquals(audio.toList(), result.copyOfRange(position, position + audio.size).toList())
    }

    @Test fun refusesTruncatedOrForeignFiles() {
        assertTrue(tag(song(moovFirst = true).copyOf(60)) == null)
        assertTrue(tag("esto no es un m4a".toByteArray()) == null)
    }

    @Test fun detectsFragmentedFiles() {
        withFile(song(moovFirst = true)) { assertFalse(Mp4Tagger.isFragmented(it)) }
        withFile(song(moovFirst = true) + box("moof", ByteArray(0))) { assertTrue(Mp4Tagger.isFragmented(it)) }
    }

    // ---- Un M4A mínimo ----

    private fun song(moovFirst: Boolean): ByteArray {
        val mdat = box("mdat", audio)
        return if (moovFirst) {
            val offset = ftyp().size + moov(0).size + 8
            ftyp() + moov(offset) + mdat
        } else {
            ftyp() + mdat + moov(ftyp().size + 8)
        }
    }

    private fun ftyp() = box("ftyp", "M4A ".toByteArray() + int(0))

    private fun moov(chunkOffset: Int) = box(
        "moov",
        box("mvhd", ByteArray(20)) +
            box("trak", box("mdia", box("minf", box("stbl", box("stco", int(0) + int(1) + int(chunkOffset)))))),
    )

    private fun audioAtFirstChunk(file: ByteArray): List<Byte> {
        val stco = find(file, "moov", "trak", "mdia", "minf", "stbl", "stco")!!
        val offset = ByteBuffer.wrap(stco).getInt(8)
        return file.copyOfRange(offset, offset + audio.size).toList()
    }

    /** Contenido del átomo en esa ruta; `meta` lleva 4 bytes antes de sus hijos. */
    private fun find(data: ByteArray, vararg path: String): ByteArray? {
        var current = data
        path.forEachIndexed { depth, name ->
            var offset = if (depth > 0 && path[depth - 1] == "meta") 4 else 0
            var found: ByteArray? = null
            while (found == null && offset + 8 <= current.size) {
                val size = ByteBuffer.wrap(current).getInt(offset)
                if (String(current, offset + 4, 4, Charsets.ISO_8859_1) == name) {
                    found = current.copyOfRange(offset + 8, offset + size)
                }
                offset += size
            }
            current = found ?: return null
        }
        return current
    }

    private fun tag(source: ByteArray): ByteArray? = withFile(source) { input ->
        val output = File.createTempFile("tagged", ".m4a")
        try {
            if (Mp4Tagger.tag(input, output, tags)) output.readBytes() else null
        } finally {
            output.delete()
        }
    }

    private fun <T> withFile(bytes: ByteArray, block: (File) -> T): T {
        val file = File.createTempFile("song", ".m4a")
        return try {
            file.writeBytes(bytes)
            block(file)
        } finally {
            file.delete()
        }
    }

    private fun box(type: String, payload: ByteArray) =
        int(payload.size + 8) + type.toByteArray(Charsets.ISO_8859_1) + payload

    private fun int(value: Int): ByteArray = ByteBuffer.allocate(4).putInt(value).array()

    private fun long(value: Long): ByteArray = ByteBuffer.allocate(8).putLong(value).array()
}
