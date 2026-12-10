package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayableResolverTest {
    private val wanted = Track("deezer:1", "Hello", "Adele", "https://preview", TrackSource.DEEZER,
        durationSeconds = 295, previewOnly = true, artworkUrl = "https://art")
    private fun candidate(artist: String = "Adele", url: String = "https://audio") =
        wanted.copy(id = "invidious:1", artist = artist, audioUrl = url, source = TrackSource.INVIDIOUS, previewOnly = false)

    @Test fun wrongArtistCannotWinEvenWhenItRespondsFirst() = runTest {
        val result = PlayableResolver({ true }).resolve(wanted, emptyList(), listOf(
            { candidate("Lionel Richie") },
            { delay(20); candidate() },
        ))
        assertEquals("https://audio", result?.audioUrl)
        assertEquals(wanted.id, result?.id)
        assertEquals(wanted.title, result?.title)
        assertEquals(wanted.artist, result?.artist)
        assertEquals(wanted.artworkUrl, result?.artworkUrl)
        assertEquals(wanted.source, result?.source)
    }

    @Test fun failedAudioUrlFallsThroughToAnotherMatchingSource() = runTest {
        val result = PlayableResolver({ it.audioUrl != "https://expired" }).resolve(wanted, emptyList(), listOf(
            { candidate(url = "https://expired") },
            { delay(10); candidate(url = "https://working") },
        ))
        assertEquals("https://working", result?.audioUrl)
    }

    @Test fun playbackRetrySkipsTheStreamThatJustFailed() = runTest {
        val result = PlayableResolver({ true }).resolve(
            wanted,
            direct = listOf({ candidate(url = "https://failed") }),
            search = listOf({ candidate(url = "https://alternate") }),
            excludedAudioUrls = setOf("https://failed"),
        )
        assertEquals("https://alternate", result?.audioUrl)
    }

    @Test fun exactSourceIdIsUsedBeforeSearchingAnotherUpload() = runTest {
        var searched = false
        val result = PlayableResolver({ true }).resolve(wanted, listOf({ candidate() }), listOf({
            searched = true
            candidate()
        }))
        assertNotNull(result)
        assertFalse(searched)
    }

    @Test fun unavailableDirectSourceStillSearchesOtherSources() = runTest {
        val result = PlayableResolver({ true }).resolve(wanted, listOf({ null }), listOf({ candidate() }))
        assertNotNull(result)
    }

    @Test fun aStalledDirectSourceDoesNotBlockTheSameRecordingFromAnotherSource() = runTest {
        var directCancelled = false
        val result = PlayableResolver({ true }, timeoutMs = 20_000L).resolve(
            wanted,
            direct = listOf({ try { awaitCancellation() } finally { directCancelled = true } }),
            search = listOf({ candidate(url = "https://matching-recording") }),
        )
        assertEquals("https://matching-recording", result?.audioUrl)
        assertTrue(directCancelled)
        assertTrue(testScheduler.currentTime < 20_000L)
    }

    @Test fun failureDoesNotReturnAPreviewOrWrongSong() = runTest {
        val result = PlayableResolver({ true }).resolve(wanted, emptyList(), listOf(
            { candidate("Another Artist") },
            { wanted },
            { candidate().copy(durationSeconds = 30) },
        ))
        assertNull(result)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun aSlowSourceDoesNotDelayTheWinner() = runTest {
        var cancelled = false
        val result = PlayableResolver({ true }).resolve(wanted, emptyList(), listOf(
            { try { awaitCancellation() } finally { cancelled = true } },
            { candidate() },
        ))
        assertNotNull(result)
        assertTrue(cancelled)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun cancellationStopsWorkInsteadOfFallingBackToAnotherSong() = runTest {
        var searched = false
        val job = launch {
            PlayableResolver({ true }).resolve(wanted, listOf({ awaitCancellation() }), listOf({
                searched = true
                candidate()
            }))
        }
        runCurrent()
        job.cancelAndJoin()
        assertFalse(searched)
    }

    @Test fun aLongerUploadOfTheSameSongIsOnlyTheLastResort() = runTest {
        val longer = candidate(url = "https://longer").copy(durationSeconds = 380)
        val resolver = PlayableResolver({ true })
        assertNull(resolver.resolve(wanted, emptyList(), listOf({ longer })))
        assertEquals("https://longer", resolver.resolve(
            wanted, emptyList(), listOf({ longer }), backup = listOf({ longer }),
        )?.audioUrl)
        assertEquals("https://audio", resolver.resolve(
            wanted, emptyList(), listOf({ candidate() }), backup = listOf({ longer }),
        )?.audioUrl)
    }

    @Test fun theLastResortStillRejectsOtherSongsAndClips() = runTest {
        val result = PlayableResolver({ true }).resolve(wanted, emptyList(), emptyList(), backup = listOf(
            { candidate("Another Artist").copy(durationSeconds = 330) },
            { candidate("Fan Channel").copy(title = "Adele - Hello", durationSeconds = 380) },
            { candidate("Ana Sings").copy(title = "Adele - Hello (Cover)") },
            { candidate().copy(title = "Hello (Remix)", durationSeconds = 330) },
            { candidate().copy(durationSeconds = 30) },
            { candidate().copy(durationSeconds = 600) },
        ))
        assertNull(result)
    }

    @Test fun providerErrorsDoNotCancelOtherProviders() = runTest {
        val result = PlayableResolver({ true }).resolve(wanted, emptyList(), listOf(
            { throw IllegalStateException("source unavailable") },
            { candidate() },
        ))
        assertNotNull(result)
    }

    @Test fun lastResortAcceptsTheSameSongWithAnotherLengthButNeverAClip() = runTest {
        val resolver = PlayableResolver({ true })
        val longer = candidate(url = "https://longer").copy(durationSeconds = 400)
        val clip = candidate(url = "https://clip").copy(durationSeconds = 40)
        assertNull(resolver.resolve(wanted, emptyList(), emptyList(), lastResort = listOf({ clip })))
        assertEquals("https://longer", resolver.resolve(
            wanted, emptyList(), emptyList(), lastResort = listOf({ longer }),
        )?.audioUrl)
        // Another artist is still rejected, however the length fits.
        assertNull(resolver.resolve(
            wanted, emptyList(), emptyList(), lastResort = listOf({ longer.copy(artist = "Lionel Richie") }),
        ))
    }
}
