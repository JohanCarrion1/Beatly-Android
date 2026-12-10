package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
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
        backup: List<suspend () -> Track?> = emptyList(),
        lastResort: List<suspend () -> Track?> = emptyList(),
    ): Track? = exactOrRecording(wanted, direct, search, excludedAudioUrls)
        ?: race(wanted, backup, Identity.SAME_SONG, excludedAudioUrls)
        ?: race(wanted, lastResort, Identity.LOOSE, excludedAudioUrls)

    /** How much a candidate must prove. Title, artist and version are required for any search. */
    private enum class Identity { SAME_ID, SAME_RECORDING, SAME_SONG, LOOSE }

    private suspend fun exactOrRecording(
        wanted: Track,
        direct: List<suspend () -> Track?>,
        search: List<suspend () -> Track?>,
        excluded: Set<String>,
    ): Track? = coroutineScope {
        val exact = async { race(wanted, direct, Identity.SAME_ID, excluded) }
        val recording = async {
            withTimeoutOrNull(2_500L) { exact.join() }
            if (exact.isCompleted && exact.await() != null) null
            else race(wanted, search, Identity.SAME_RECORDING, excluded)
        }
        try {
            select {
                exact.onAwait { it ?: recording.await() }
                recording.onAwait { it ?: exact.await() }
            }
        } finally {
            exact.cancel()
            recording.cancel()
        }
    }

    private suspend fun race(
        wanted: Track,
        providers: List<suspend () -> Track?>,
        identity: Identity,
        excludedAudioUrls: Set<String>,
    ): Track? = coroutineScope {
        if (providers.isEmpty()) return@coroutineScope null
        val results = Channel<Track?>(Channel.UNLIMITED)
        val jobs = providers.map { provider ->
            launch {
                val result = withTimeoutOrNull(timeoutMs) {
                    networkResult {
                        val candidate = provider() ?: return@networkResult null
                        val matches = identity == Identity.SAME_ID || (
                            TrackMatcher.isMatch(wanted.title, candidate.title, wanted.artist, candidate.artist) &&
                                (
                                    TrackMatcher.acceptsDuration(
                                        wanted.durationSeconds, candidate.durationSeconds,
                                        wanted.artist, candidate.artist,
                                    ) || (
                                        identity == Identity.SAME_SONG &&
                                            TrackMatcher.isOfficialUpload(wanted.artist, candidate.artist) &&
                                            TrackMatcher.acceptsBackupDuration(
                                                wanted.durationSeconds, candidate.durationSeconds,
                                            )
                                        ) || (
                                        identity == Identity.LOOSE &&
                                            TrackMatcher.acceptsLooseDuration(
                                                wanted.durationSeconds, candidate.durationSeconds,
                                            )
                                        )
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
