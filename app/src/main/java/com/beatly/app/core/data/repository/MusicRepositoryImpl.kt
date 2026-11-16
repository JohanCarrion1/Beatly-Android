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
    private val newPipe: NewPipeSource? = null,
    private val jiosaavn: JioSaavnSource? = null,
    private val audius: AudiusSource? = null,
    private val piped: PipedSource? = null,
    private val invidious: InvidiousSource? = null,
    private val archive: ArchiveSource? = null,
    private val enabledSourcesProvider: suspend () -> Set<TrackSource> = { TrackSource.entries.toSet() },
) : MusicRepository {
    private data class CachedStream(val track: Track, val expiresAt: Long)
    private val streams = ConcurrentHashMap<String, CachedStream>()
    private val resolver = PlayableResolver(verifier::isPlayable)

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
        return results.filter { it.title.isNotBlank() }
            .groupBy { TrackMatcher.dedupeKey(it.title, it.artist) }
            .values.map { duplicates ->
                duplicates.minWith(compareBy<Track> { it.source.searchPriority }.thenByDescending { it.popularity ?: 0 })
            }
            .sortedWith(compareByDescending<Track> { it.popularity ?: 0 }.thenBy { it.source.searchPriority })
    }

    override suspend fun resolvePlayable(
        track: Track,
        forceRefresh: Boolean,
        excludedAudioUrls: Set<String>,
    ): Track {
        if (!track.localUri.isNullOrBlank()) return track
        if (forceRefresh) streams.remove(track.id)
        streams[track.id]?.let {
            if (it.expiresAt > System.currentTimeMillis()) return it.track
            streams.remove(track.id, it)
        }
        if (!forceRefresh && !track.previewOnly && track.audioUrl.isNotBlank() && verifier.isPlayable(track)) {
            streams[track.id] = CachedStream(track, System.currentTimeMillis() + 5 * 60_000L)
            return track
        }
        val direct = buildList<suspend () -> Track?> {
            if (track.source == TrackSource.INVIDIOUS && track.id.startsWith("invidious:")) {
                val id = track.id.removePrefix("invidious:")
                newPipe?.let { source ->
                    add {
                        source.resolveById(id) ?: source.resolveAudioStream(id)?.let { url ->
                            track.copy(audioUrl = url, previewOnly = false)
                        }
                    }
                }
                piped?.let { source -> add { source.resolveById(id) } }
                invidious?.let { source -> add { source.resolveById(id) } }
            }
            if (track.source == TrackSource.ARCHIVE && track.id.startsWith("archive:")) {
                archive?.let { source -> add { source.resolveById(track.id.removePrefix("archive:")) } }
            }
        }
        val query = track.artist + " " + track.title
        val search = buildList<suspend () -> Track?> {
            newPipe?.let { source -> add { source.resolveFullAudio(track) } }
            jiosaavn?.let { source -> add { source.resolveFullAudio(track) } }
            piped?.let { source -> add { source.resolveFullAudio(track) } }
            invidious?.let { source -> add { source.resolveFullAudio(track) } }
            audius?.let { source ->
                add {
                    source.search(query.trim(), 1)
                        .filter { TrackMatcher.isMatch(track.title, it.title, track.artist, it.artist) }
                        .maxByOrNull { TrackMatcher.score(track.title, it.title, track.artist, it.artist) }
                }
            }
        }
        val playable = withTimeoutOrNull(30_000L) {
            resolver.resolve(track, direct, search, excludedAudioUrls)
        }
            ?: return track.copy(audioUrl = "", previewOnly = false)
        // Signed media URLs are transient. Persist catalogue descriptors, not these URLs.
        streams[track.id] = CachedStream(playable, System.currentTimeMillis() + 5 * 60_000L)
        return playable
    }
}
