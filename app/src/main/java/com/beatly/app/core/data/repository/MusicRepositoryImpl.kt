package com.beatly.app.core.data.repository

import android.util.Log
import com.beatly.app.core.data.source.ArchiveSource
import com.beatly.app.core.data.source.AudiusSource
import com.beatly.app.core.data.source.InvidiousSource
import com.beatly.app.core.data.source.JioSaavnSource
import com.beatly.app.core.data.source.NewPipeSource
import com.beatly.app.core.data.source.PipedSource
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

class MusicRepositoryImpl(
    private val sources: List<SearchSource>,
    private val newPipe: NewPipeSource? = null,
    private val jiosaavn: JioSaavnSource? = null,
    private val audius: AudiusSource? = null,
    private val piped: PipedSource? = null,
    private val invidious: InvidiousSource? = null,
    private val archive: ArchiveSource? = null,
    private val enabledSourcesProvider: suspend () -> Set<TrackSource> = { TrackSource.entries.toSet() },
) : MusicRepository {

    /** Short-lived cache of already-resolved streams so replaying/skipping never re-extracts. */
    private val streamCache = ConcurrentHashMap<String, CachedStream>()

    private data class CachedStream(val track: Track, val expiresAtMillis: Long)

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()

        val enabled = runCatching { enabledSourcesProvider() }.getOrDefault(TrackSource.entries.toSet())
        val active = sources.filter { it.source in enabled }

        // supervisorScope + per-source timeout/exception handling: one failing source must never
        // block or cancel the others, and must never leave the UI "loading" forever.
        val perSource = supervisorScope {
            val semaphore = Semaphore(MAX_CONCURRENT_SOURCES)
            active
                .map { source ->
                    async {
                        semaphore.withPermit {
                            withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                                runCatching { source.search(query, page) }.getOrDefault(emptyList())
                            } ?: emptyList()
                        }
                    }
                }
                .awaitAll()
        }

        return perSource
            .flatten()
            .filter { it.title.isNotBlank() }
            .dedupeAndSort()
            .onEach { Log.d(ARTWORK_TAG, "Track: ${it.title}, ArtworkUrl: ${it.artworkUrl}") }
    }

    /**
     * Turns a metadata-only track (Deezer 30s preview, Piped/Invidious/Archive metadata) into a
     * full-length, playable one.
     *
     * Resolution (first success wins):
     *  1. Track already carries a real (non-preview) URL or is local -> play as-is.
     *  2. Cached stream from a previous resolution of the same id.
     *  3. PARALLEL RACE: NewPipe (on-device YouTube), JioSaavn (direct full-length streams),
     *     Audius, Piped and Invidious all run AT THE SAME TIME, each with its own timeout, and
     *     the first real TrackMatcher match wins. The old serial chain burned the whole budget
     *     on the first source, so famous songs fell back to the 30s preview.
     *  4. Direct id resolution (exact video id / archive id) as fallback.
     *  5. Give up and keep the original track (Deezer preview = last-resort 30s audio).
     */
    override suspend fun resolvePlayable(track: Track): Track {
        if (track.localUri?.isNotBlank() == true) return track

        Log.d(TAG, "Play solicitado: ${track.title} - ${track.artist}, fuente: ${track.source}")

        cachedStream(track.id)?.let { cached ->
            Log.d(TAG, "Stream en caché para ${track.id}: ${cached.audioUrl} (${cached.source})")
            return cached
        }

        val resolved = withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            withRetry(attempts = RESOLVE_ATTEMPTS, initialDelayMs = RESOLVE_BACKOFF_MS) {
                // Carrera paralela de todas las fuentes: la primera con match real gana
                resolveBySearch(track) ?: resolveDirect(track)
            }
        }

        if (resolved == null || resolved.audioUrl.isBlank()) {
            Log.w(TAG, "Sin audio completo disponible tras buscar en todas las fuentes")
            // Only as absolute last resort, if somehow we get here, keep original if it has URL? But avoid previews
            if (track.audioUrl.isNotBlank() && !track.previewOnly) return track
            return track
        }

        val playable = resolved.copy(id = track.id)
        storeStream(playable)
        Log.d(TAG, "Reproduciendo: ${playable.audioUrl} (${playable.source})")
        Log.d(ARTWORK_TAG, "Track resuelto: ${playable.title}, ArtworkUrl: ${playable.artworkUrl}")
        return playable
    }

    private fun cachedStream(id: String): Track? {
        val entry = streamCache[id] ?: return null
        if (entry.expiresAtMillis <= System.currentTimeMillis()) {
            streamCache.remove(id)
            return null
        }
        return entry.track
    }

    private fun storeStream(track: Track) {
        if (track.audioUrl.isBlank()) return
        streamCache[track.id] = CachedStream(
            track = track,
            expiresAtMillis = System.currentTimeMillis() + STREAM_CACHE_TTL_MS,
        )
    }

    /**
     * Runs [block] up to [attempts] times, doubling the wait between tries. Used for the network
     * resolution step so a transient timeout/5xx does not immediately give up on a song.
     */
    private suspend fun <T> withRetry(
        attempts: Int,
        initialDelayMs: Long,
        block: suspend () -> T?,
    ): T? {
        var delayMs = initialDelayMs
        repeat(attempts) { attempt ->
            val result = runCatching { block() }.getOrNull()
            if (result != null) return result
            if (attempt < attempts - 1) {
                delay(delayMs)
                delayMs *= 2
            }
        }
        return null
    }

    /** Resolves a track from its own source using the id encoded in [Track.id]. */
    private suspend fun resolveDirect(track: Track): Track? = when (track.source) {
        TrackSource.INVIDIOUS -> {
            val videoId = idRef(track, INVIDIOUS_PREFIX) ?: return null
            runCatching { newPipe?.resolveById(videoId) }.getOrNull()
                // If full metadata extraction fails but the raw audio URL is still obtainable,
                // keep the search result's metadata and only take the stream URL from NewPipe.
                ?: runCatching { newPipe?.resolveAudioStream(videoId) }.getOrNull()
                    ?.let { url -> track.copy(audioUrl = url, previewOnly = false) }
                ?: runCatching { piped?.resolveById(videoId) }.getOrNull()
                ?: runCatching { invidious?.resolveById(videoId) }.getOrNull()
        }

        TrackSource.ARCHIVE ->
            idRef(track, ARCHIVE_PREFIX)?.let { runCatching { archive?.resolveById(it) }.getOrNull() }

        else -> null
    }

    /**
     * Name-based upgrade run as a PARALLEL RACE: every back-end (NewPipe, JioSaavn, Audius,
     * Piped, Invidious) starts at the same time with its own timeout, and the first REAL match
     * (TrackMatcher) with a playable URL wins; the rest are cancelled. The old serial chain
     * (NewPipe 12s -> Audius -> Piped -> Invidious) burned the whole budget on the first
     * source, so songs like "La Bella y la Bestia" fell back to the 30s preview before
     * Piped/Invidious were even tried.
     */
    private suspend fun resolveBySearch(track: Track): Track? = coroutineScope {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return@coroutineScope null

        val channel = Channel<Track>(Channel.UNLIMITED)

        suspend fun found(label: String, result: Track?) {
            if (result?.audioUrl?.isNotBlank() == true) {
                Log.d(TAG, label + " resolvió audio completo")
                runCatching { channel.send(result) }
            }
        }

        val jobs = listOf(
            launch {
                found("NewPipe", withTimeoutOrNull(BACKEND_NEWPIPE_MS) {
                    runCatching { newPipe?.resolveFullAudio(track) }.getOrNull()
                })
            },
            launch {
                found("JioSaavn", withTimeoutOrNull(BACKEND_JIOSAAVN_MS) {
                    runCatching { jiosaavn?.resolveFullAudio(track) }.getOrNull()
                })
            },
            launch {
                found("Audius", withTimeoutOrNull(BACKEND_AUDIUS_MS) {
                    val results = runCatching { audius?.search(query, page = 1) }.getOrNull().orEmpty()
                    pickAudiusBest(track, results)?.let { best ->
                        best.copy(
                            id = track.id,
                            title = track.title.takeIf { it.isNotBlank() } ?: best.title,
                            artist = track.artist.takeIf { it.isNotBlank() } ?: best.artist,
                            artworkUrl = track.artworkUrl ?: best.artworkUrl,
                        )
                    }
                })
            },
            launch {
                found("Piped", withTimeoutOrNull(BACKEND_PIPED_MS) {
                    runCatching { piped?.resolveFullAudio(track) }.getOrNull()
                })
            },
            launch {
                found("Invidious", withTimeoutOrNull(BACKEND_INVIDIOUS_MS) {
                    runCatching { invidious?.resolveFullAudio(track) }.getOrNull()
                })
            },
        )

        // La primera coincidencia real gana; si nadie la encuentra, espera el tope de la carrera.
        val winner = withTimeoutOrNull(RACE_WINNER_MS) { channel.receive() }
        jobs.forEach { it.cancel() }
        channel.close()
        winner
    }

    /**
     * Picks the Audius candidate that really is the wanted song according to [TrackMatcher]
     * (shared with every YouTube back-end, so no source can ever accept an unrelated track).
     */
    private fun pickAudiusBest(track: Track, candidates: List<Track>): Track? =
        candidates
            .filter { TrackMatcher.isMatch(track.title, it.title, track.artist, it.artist) }
            .maxByOrNull { TrackMatcher.score(track.title, it.title, track.artist, it.artist) }

    private fun idRef(track: Track, prefix: String): String? =
        track.id.removePrefix(prefix)
            .takeIf { track.id.startsWith(prefix) && it.isNotBlank() }

    private fun List<Track>.dedupeAndSort(): List<Track> {
        val best = LinkedHashMap<String, Track>()
        for (track in this) {
            val key = TrackMatcher.dedupeKey(track.title, track.artist)
            val current = best[key]
            if (current == null || isBetter(track, current)) best[key] = track
        }
        return best.values.sortedWith(
            compareByDescending<Track> { it.popularity ?: Long.MIN_VALUE }
                .thenBy { it.source.searchPriority },
        )
    }

    private fun isBetter(candidate: Track, current: Track): Boolean {
        if (candidate.source.searchPriority != current.source.searchPriority) {
            return candidate.source.searchPriority < current.source.searchPriority
        }
        if (candidate.source.providesFullAudio != current.source.providesFullAudio) {
            return candidate.source.providesFullAudio
        }
        return (candidate.popularity ?: 0L) > (current.popularity ?: 0L)
    }

    private companion object {
        const val TAG = "BeatlyResolve"
        const val ARTWORK_TAG = "BeatlyArtwork"
        const val MAX_CONCURRENT_SOURCES = 3
        const val SOURCE_TIMEOUT_MS = 9_000L
        const val RESOLVE_TIMEOUT_MS = 25_000L
        const val RESOLVE_ATTEMPTS = 2
        const val RESOLVE_BACKOFF_MS = 500L
        const val BACKEND_NEWPIPE_MS = 10_000L
        const val BACKEND_JIOSAAVN_MS = 8_000L
        const val BACKEND_AUDIUS_MS = 7_000L
        const val BACKEND_PIPED_MS = 8_000L
        const val BACKEND_INVIDIOUS_MS = 8_000L
        const val RACE_WINNER_MS = 11_000L
        const val STREAM_CACHE_TTL_MS = 60L * 60L * 1000L
        const val INVIDIOUS_PREFIX = "invidious:"
        const val ARCHIVE_PREFIX = "archive:"
    }
}
