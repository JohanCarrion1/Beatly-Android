package com.beatly.app.core.data.repository

import com.beatly.app.core.data.connectivity.AudioStreamVerifier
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
import com.beatly.app.core.domain.util.PlayableResolver
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

class MusicRepositoryImpl(
    private val sources: List<SearchSource>,
    private val verifier: AudioStreamVerifier,
    private val downloads: com.beatly.app.core.domain.repository.DownloadRepository? = null,
    private val newPipe: NewPipeSource? = null,
    private val jiosaavn: JioSaavnSource? = null,
    private val audius: AudiusSource? = null,
    private val piped: PipedSource? = null,
    private val invidious: InvidiousSource? = null,
    private val archive: ArchiveSource? = null,
    private val enabledSourcesProvider: suspend () -> Set<TrackSource> = { TrackSource.entries.toSet() },
    private val memory: StreamMemory? = null,
    private val canReadLocalAudio: suspend (String) -> Boolean = { true },
) : MusicRepository {
    private data class CachedStream(val track: Track, val expiresAt: Long)
    private val streams = ConcurrentHashMap<String, CachedStream>()

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        val enabled = networkResult { enabledSourcesProvider() } ?: TrackSource.entries.toSet()
        val results = supervisorScope {
            val semaphore = Semaphore(3)
            sources.filter { it.source in enabled }.map { source ->
                async {
                    semaphore.withPermit {
                        withTimeoutOrNull(9_000L) {
                            networkResult { source.search(query, page) }
                        }.orEmpty()
                    }
                }
            }.awaitAll().flatten()
        }
        // Prefer the cleanest catalog result per song without comparing popularity counters
        // supplied by unrelated providers. Keep this dedupe path independent of numeric types.
        val bySong = LinkedHashMap<String, Track>()
        results.asSequence()
            .filter { it.title.isNotBlank() }
            .sortedBy { it.source.searchPriority }
            .forEach { track ->
                runCatching {
                    val key = TrackMatcher.dedupeKey(track.title, track.artist)
                    if (key !in bySong) bySong[key] = track
                }
            }
        return bySong.values.toList()
    }

    override suspend fun resolvePlayable(
        requested: Track,
        forceRefresh: Boolean,
        excludedAudioUrls: Set<String>,
    ): Track {
        val track = requested.copy(localUri = null)
        val local = requested.localUri?.takeIf(String::isNotBlank)
            ?: downloads?.observeDownload(track.id)?.first()?.localUri?.takeIf(String::isNotBlank)
        if (local != null && local !in excludedAudioUrls && canReadLocalAudio(local)) {
            return track.copy(localUri = local, previewOnly = false)
        }
        if (forceRefresh) {
            streams.remove(track.id)
            memory?.remove(track.id)
        }
        streams[track.id]?.let {
            if (it.expiresAt > System.currentTimeMillis() && it.track.audioUrl !in excludedAudioUrls) return it.track
            streams.remove(track.id, it)
        }
        // A link that worked earlier (even before the app was closed) saves searching again.
        if (!forceRefresh) memory?.get(track.id)?.takeIf { it !in excludedAudioUrls }?.let { url ->
            val remembered = track.copy(audioUrl = url, previewOnly = false)
            if (verifier.isPlayable(remembered)) {
                streams[track.id] = CachedStream(remembered, System.currentTimeMillis() + 30 * 60_000L)
                return remembered
            }
            memory.remove(track.id)
        }
        if (!forceRefresh && !track.previewOnly && track.audioUrl.isNotBlank() && track.audioUrl !in excludedAudioUrls && verifier.isPlayable(track)) {
            streams[track.id] = CachedStream(track, System.currentTimeMillis() + 5 * 60_000L)
            return track
        }
        val verifiedUrls = ConcurrentHashMap<String, Boolean>()
        val verify: suspend (Track) -> Boolean = { candidate ->
            candidate.audioUrl !in excludedAudioUrls && (
                verifiedUrls[candidate.audioUrl] ?: verifier.isPlayable(candidate).also {
                    verifiedUrls[candidate.audioUrl] = it
                }
            )
        }
        val resolver = PlayableResolver(verify, timeoutMs = 24_000L)
        val direct = buildList<suspend () -> Track?> {
            if (track.source == TrackSource.INVIDIOUS && track.id.startsWith("invidious:")) {
                val id = track.id.removePrefix("invidious:")
                newPipe?.let { source -> add { source.resolveById(id, verify) } }
                piped?.let { source -> add { source.resolveById(id, verify) } }
                invidious?.let { source -> add { source.resolveById(id, verify) } }
            }
            if (track.source == TrackSource.ARCHIVE && track.id.startsWith("archive:")) {
                archive?.let { source -> add { source.resolveById(track.id.removePrefix("archive:")) } }
            }
        }
        val query = track.artist + " " + TrackMatcher.canonicalTitle(track.title)
        val search = buildList<suspend () -> Track?> {
            newPipe?.let { source -> add { source.resolveFullAudio(track, accept = verify) } }
            jiosaavn?.let { source -> add { source.resolveFullAudio(track) } }
            piped?.let { source -> add { source.resolveFullAudio(track, verify) } }
            invidious?.let { source -> add { source.resolveFullAudio(track, verify) } }
            audius?.let { source ->
                add {
                    val matches = source.search(query.trim(), 1)
                        .filter { TrackMatcher.isMatch(track.title, it.title, track.artist, it.artist) }
                        .filter { TrackMatcher.acceptsDuration(track.durationSeconds, it.durationSeconds, track.artist, it.artist) }
                        .sortedByDescending { TrackMatcher.score(track.title, it.title, track.artist, it.artist) }
                    matches.take(3).firstOrNull { !it.previewOnly && verify(it) }
                }
            }
            archive?.let { source -> add {
                source.search(query.trim(), 1).firstOrNull {
                    TrackMatcher.isMatch(track.title, it.title, track.artist, it.artist) &&
                        it.durationSeconds != null &&
                        TrackMatcher.durationMatches(track.durationSeconds, it.durationSeconds) && verify(it)
                }
            } }
        }
        // Only used when nothing above matched the length of the catalogue recording.
        val backup = buildList<suspend () -> Track?> {
            newPipe?.let { source -> add { source.resolveFullAudio(track, relaxed = true, accept = verify) } }
        }
        // Same title, artist and version, but an upload whose length differs more than usual.
        val lastResort = buildList<suspend () -> Track?> {
            newPipe?.let { source -> add { source.resolveFullAudio(track, relaxed = true, loose = true, accept = verify) } }
        }
        val playable = withTimeoutOrNull(80_000L) {
            resolver.resolve(track, direct, search, excludedAudioUrls, backup, lastResort)
        }
            ?: return track.copy(audioUrl = "", previewOnly = false)
        // Signed media URLs are transient. Persist catalogue descriptors, not these URLs.
        streams[track.id] = CachedStream(playable, System.currentTimeMillis() + 30 * 60_000L)
        memory?.put(track.id, playable.audioUrl)
        return playable
    }
}
