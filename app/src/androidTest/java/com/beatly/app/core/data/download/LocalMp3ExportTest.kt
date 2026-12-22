package com.beatly.app.core.data.download

import android.graphics.Bitmap
import android.content.ContextWrapper
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.player.AudioCache
import com.beatly.app.core.player.PlaybackRequest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class LocalMp3ExportTest {
    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun exportCanReadTheWholeTrackWhilePlaybackHoldsACacheWrite() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = java.nio.file.Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "export").toFile()
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getNoBackupFilesDir() = directory
        }
        val source = File(directory, "tone.m4a")
        instrumentation.context.assets.open("export-test-tone.m4a").use { tone ->
            source.outputStream().use { tone.copyTo(it) }
        }
        val track = Track("test:export", "Canción", "Artista", "", TrackSource.AUDIUS)
        val repository = object : MusicRepository {
            override suspend fun search(query: String, page: Int) = emptyList<Track>()
            override suspend fun resolvePlayable(track: Track, forceRefresh: Boolean, excludedAudioUrls: Set<String>) =
                track.copy(localUri = source.toUri().toString())
        }
        val cache = AudioCache(context, repository)
        val playing = cache.factory.createDataSource()
        try {
            playing.open(DataSpec.Builder().setUri(PlaybackRequest.encode(track)).setKey(track.id).build())
            assertEquals(128, playing.read(ByteArray(128), 0, 128))
            val exported = File(directory, "complete.m4a")
            withTimeout(5_000) { cache.save(track, exported) }
            assertArrayEquals(source.readBytes(), exported.readBytes())
        } finally {
            playing.close()
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun automaticSaveRequiresCompleteCachedAudioAndDoesNotResolveAgain() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = java.nio.file.Files.createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "auto-save").toFile()
        val context = object : ContextWrapper(instrumentation.targetContext) {
            override fun getNoBackupFilesDir() = directory
        }
        val source = File(directory, "tone.m4a")
        instrumentation.context.assets.open("export-test-tone.m4a").use { tone ->
            source.outputStream().use { tone.copyTo(it) }
        }
        val track = Track("test:auto-save", "Canción", "Artista", "", TrackSource.AUDIUS)
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val repository = object : MusicRepository {
            override suspend fun search(query: String, page: Int) = emptyList<Track>()
            override suspend fun resolvePlayable(track: Track, forceRefresh: Boolean, excludedAudioUrls: Set<String>): Track {
                calls.incrementAndGet()
                return track.copy(localUri = source.toUri().toString())
            }
        }
        val cache = AudioCache(context, repository)
        val target = File(directory, "saved.m4a")
        val missing = runCatching { cache.save(track, target, onlyCached = true) }
        assertTrue(missing.exceptionOrNull() is java.io.IOException)
        assertEquals(0, calls.get())
        assertTrue(!target.exists())

        withTimeout(5_000) { cache.prefetch(track) }
        assertTrue(cache.isCached(track.id))
        val before = calls.get()
        withTimeout(5_000) { cache.save(track, target, onlyCached = true) }
        assertEquals(before, calls.get())
        assertArrayEquals(source.readBytes(), target.readBytes())
    }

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
            val timestamps = mutableListOf<Float>()
            Mp3Transcoder.convert(source, converted, progress = timestamps::add)
            assertTrue(timestamps.isNotEmpty())
            assertTrue(timestamps.all { it in 0f..1f })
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
