package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Shared, testable policy for exact identity, failover and usable audio. */
class PlayableResolver(
    private val verify: suspend (Track) -> Boolean,
    private val timeoutMs: Long = 15_000L,
) {
    suspend fun resolve(
        wanted: Track,
        direct: List<suspend () -> Track?>,
        search: List<suspend () -> Track?>,
        excludedAudioUrls: Set<String> = emptySet(),
    ): Track? = race(wanted, direct, exactId = true, excludedAudioUrls = excludedAudioUrls)
        ?: race(wanted, search, exactId = false, excludedAudioUrls = excludedAudioUrls)

    private suspend fun race(
        wanted: Track,
        providers: List<suspend () -> Track?>,
        exactId: Boolean,
        excludedAudioUrls: Set<String>,
    ): Track? = coroutineScope {
        if (providers.isEmpty()) return@coroutineScope null
        val results = Channel<Track?>(Channel.UNLIMITED)
        val jobs = providers.map { provider ->
            launch {
                val result = withTimeoutOrNull(timeoutMs) {
                    networkResult {
                        val candidate = provider() ?: return@networkResult null
                        val matches = exactId || (
                            TrackMatcher.isMatch(wanted.title, candidate.title, wanted.artist, candidate.artist) &&
                                TrackMatcher.acceptsDuration(
                                    wanted.durationSeconds, candidate.durationSeconds,
                                    wanted.artist, candidate.artist,
                                )
                            )
                        candidate.takeIf {
                            matches && !it.previewOnly && it.audioUrl.isNotBlank() &&
                                it.audioUrl !in excludedAudioUrls && verify(it)
                        }
                    }
                }
                results.send(result)
            }
        }
        try {
            var winner: Track? = null
            var remaining = providers.size
            while (winner == null && remaining-- > 0) winner = results.receive()
            // Preserve the selected catalogue identity for display and downloads.
            winner?.let { wanted.copy(audioUrl = it.audioUrl, previewOnly = false) }
        } finally {
            jobs.forEach { it.cancel() }
            results.cancel()
        }
    }
}
