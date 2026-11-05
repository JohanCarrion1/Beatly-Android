package com.beatly.app.core.data.repository

import android.util.Log
import com.beatly.app.core.data.source.ArchiveSource
import com.beatly.app.core.data.source.AudiusSource
import com.beatly.app.core.data.source.InvidiousSource
import com.beatly.app.core.data.source.NewPipeSource
import com.beatly.app.core.data.source.PipedSource
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.source.SearchSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

class MusicRepositoryImpl(
    private val sources: List<SearchSource>,
    private val newPipe: NewPipeSource? = null,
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
     * Order (first success wins):
     *  1. Track already carries a real (non-preview) URL -> play as-is.
     *  2. Resolve the track's own source id directly (exact + fast).
     *  3. NewPipe Extractor (on-device YouTube) name search -> full-length audio. Priority 1
     *     because it runs locally and therefore also works where the YouTube front-ends are blocked.
     *  4. Audius name search "{artist} {title}" with a >= 0.7 similarity gate.
     *  5. Piped (YouTube) name search -> best video -> `/streams/{id}`.
     *  6. Invidious (YouTube) as a second YouTube backend.
     *  7. Give up and keep the original track (Deezer preview = last-resort 30s audio).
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
                // Prioritize YouTube Music via NewPipe first - NEVER use preview as primary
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

    /** Name-based upgrade: NewPipe first (on-device YouTube), then Audius, Piped and Invidious. */
    private suspend fun resolveBySearch(track: Track): Track? {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null

        newPipe?.let { source ->
            runCatching { source.resolveFullAudio(track) }.getOrNull()?.let { resolved ->
                Log.d(TAG, "NewPipe encontró video: ${resolved.title}")
                return resolved
            }
            Log.d(TAG, "NewPipe sin resultado, probando Audius")
        }

        audius?.let { source ->
            Log.d(TAG, "Buscando en Audius: $query")
            val results = runCatching { source.search(query, page = 1) }.getOrNull().orEmpty()
            pickAudiusBest(track, results)?.let { best ->
                Log.d(TAG, "Audius encontró: ${best.title} - ${best.artist}")
                return best.copy(
                    id = track.id,
                    title = track.title.takeIf { it.isNotBlank() } ?: best.title,
                    artist = track.artist.takeIf { it.isNotBlank() } ?: best.artist,
                    artworkUrl = track.artworkUrl ?: best.artworkUrl,
                )
            }
            Log.d(TAG, "Audius sin match (${results.size} resultados), probando Piped")
        }

        piped?.let { source ->
            runCatching { source.resolveFullAudio(track) }.getOrNull()?.let { resolved ->
                Log.d(TAG, "Piped encontró video: ${resolved.title}")
                return resolved
            }
            Log.d(TAG, "Piped sin resultado, probando Invidious")
        }

        invidious?.let { source ->
            runCatching { source.resolveFullAudio(track) }.getOrNull()?.let { resolved ->
                Log.d(TAG, "Invidious encontró video: ${resolved.title}")
                return resolved
            }
        }

        return null
    }

    /**
     * Picks the Audius candidate that best matches the original track. A match is accepted when the
     * combined title/artist score is >= [SIMILARITY_OK], or when the title alone is essentially the
     * same ([TITLE_ONLY_OK]) even if the artist is spelled differently. This tolerates real-world
     * titles such as "Get Lucky (feat. Pharrell Williams)" without playing unrelated songs.
     */
    private fun pickAudiusBest(track: Track, candidates: List<Track>): Track? {
        if (candidates.isEmpty()) return null
        val scored = candidates.map { candidate -> candidate to scoreCandidate(track, candidate) }
        val best = scored.maxByOrNull { it.second } ?: return null
        val bestTitle = titleScore(track.title, best.first.title)
        return best.first.takeIf { best.second >= SIMILARITY_OK || bestTitle >= TITLE_ONLY_OK }
    }

    /** Combined 0..1 match between the wanted track and a candidate (title weighted higher). */
    private fun scoreCandidate(wanted: Track, candidate: Track): Double {
        val title = titleScore(wanted.title, candidate.title)
        val artist = if (wanted.artist.isBlank() || candidate.artist.isBlank()) {
            title
        } else {
            tokenContainment(wanted.artist, candidate.artist)
        }
        return (title * 0.6) + (artist * 0.4)
    }

    /** 0..1 title match: exact/substring short-circuits, otherwise token containment. */
    private fun titleScore(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.contains(y) || y.contains(x)) return 0.95
        return tokenContainment(x, y)
    }

    /**
     * Fraction of the wanted tokens that appear in the candidate. Extra candidate tokens (e.g.
     * "(feat. ...)", "Remastered") never penalise the score, which is what we want for music.
     */
    private fun tokenContainment(wanted: String, candidate: String): Double {
        val wantTokens = tokens(wanted)
        if (wantTokens.isEmpty()) return 0.0
        val candTokens = tokens(candidate)
        if (candTokens.isEmpty()) return 0.0
        val covered = wantTokens.count { want ->
            candTokens.any { it == want || it.contains(want) || want.contains(it) }
        }
        return covered.toDouble() / wantTokens.size
    }

    private fun tokens(value: String): List<String> =
        normalize(value).split(' ').filter { it.length > 1 }

    private fun normalize(value: String): String =
        value.lowercase()
            .replace(Regex("[^a-z0-9áéíóúñü ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun idRef(track: Track, prefix: String): String? =
        track.id.removePrefix(prefix)
            .takeIf { track.id.startsWith(prefix) && it.isNotBlank() }

    private fun List<Track>.dedupeAndSort(): List<Track> {
        val best = LinkedHashMap<String, Track>()
        for (track in this) {
            val key = "${track.title.lowercase().trim()}|${track.artist.lowercase().trim()}"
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
        const val RESOLVE_TIMEOUT_MS = 18_000L
        const val RESOLVE_ATTEMPTS = 3
        const val RESOLVE_BACKOFF_MS = 500L
        const val STREAM_CACHE_TTL_MS = 60L * 60L * 1000L
        const val SIMILARITY_OK = 0.7
        const val TITLE_ONLY_OK = 0.85
        const val INVIDIOUS_PREFIX = "invidious:"
        const val ARCHIVE_PREFIX = "archive:"
    }
}
