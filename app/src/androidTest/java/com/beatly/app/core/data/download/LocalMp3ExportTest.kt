package com.beatly.app.core.data.download

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalMp3ExportTest {
    @Test fun androidDecodesAudioAndReadsTheCoverBackFromTheExport() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = instrumentation.targetContext.cacheDir
        val source = File.createTempFile("tone", ".m4a", directory)
        val converted = File.createTempFile("converted", ".mp3", directory)
        val tagged = File.createTempFile("tagged", ".mp3", directory)
        try {
            instrumentation.context.assets.open("export-test-tone.m4a").use { tone ->
                source.outputStream().use { tone.copyTo(it) }
            }
            Mp3Transcoder.convert(source, converted)
            val cover = ByteArrayOutputStream().use { output ->
                val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(0xff2e7d32.toInt())
                    check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
                    output.toByteArray()
                } finally {
                    bitmap.recycle()
                }
            }
            assertTrue(AudioTagger.isMp3(converted))
            assertTrue(AudioTagger.tag(AudioFormat.MP3, converted, tagged, AudioTags("Canción", "Artista", "Álbum", cover)))

            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(tagged.absolutePath)
                assertEquals("audio/mpeg", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE))
                assertEquals("Canción", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                assertEquals("Artista", reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                assertArrayEquals(cover, reader.embeddedPicture)
            } finally {
                reader.release()
            }
        } finally {
            source.delete()
            converted.delete()
            tagged.delete()
        }
    }

}
