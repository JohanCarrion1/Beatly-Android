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
import com.beatly.app.core.domain.source.YouTubeVideoResolver
import com.beatly.app.core.domain.util.PlayableResolver
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.YouTubeLink
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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
    private val preferLowDownloadBitrate: suspend () -> Boolean = { false },
) : MusicRepository {
    private data class CachedStream(val track: Track, val expiresAt: Long)
    private class StreamCheck {
        val mutex = Mutex()
        var playable: Boolean? = null
    }

    private val streams = ConcurrentHashMap<String, CachedStream>()

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        YouTubeLink.parse(query)?.let { link ->
            val video = link.videoId
            if (page != 1 || video == null) return emptyList()
            return listOfNotNull(newPipe?.videoMetadata(video))
        }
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
    ): Track = resolve(requested, forceRefresh, excludedAudioUrls, preferLowBitrate = false)

    override suspend fun resolveDownload(
        track: Track,
        forceRefresh: Boolean,
        excludedAudioUrls: Set<String>,
    ): Track = resolve(
        track,
        forceRefresh,
        excludedAudioUrls,
        preferLowBitrate = track.source == TrackSource.INVIDIOUS && preferLowDownloadBitrate(),
    )

    private suspend fun resolve(
        requested: Track,
        forceRefresh: Boolean,
        excludedAudioUrls: Set<String>,
        preferLowBitrate: Boolean,
    ): Track {
        val track = requested.copy(localUri = null)
        val renditionKey = if (preferLowBitrate) "${track.id}|low" else track.id
        val local = requested.localUri?.takeIf(String::isNotBlank)
            ?: downloads?.observeDownload(track.id)?.first()?.localUri?.takeIf(String::isNotBlank)
        if (local != null && local !in excludedAudioUrls && canReadLocalAudio(local)) {
            return track.copy(localUri = local, previewOnly = false)
        }
        if (forceRefresh) {
            streams.remove(renditionKey)
            memory?.remove(renditionKey)
        }
        streams[renditionKey]?.let {
            if (it.expiresAt > System.currentTimeMillis() && it.track.audioUrl !in excludedAudioUrls) return it.track
            streams.remove(renditionKey, it)
        }
        // A link that worked earlier (even before the app was closed) saves searching again.
        if (!forceRefresh) memory?.get(renditionKey)?.takeIf { it !in excludedAudioUrls }?.let { url ->
            val remembered = track.copy(audioUrl = url, previewOnly = false)
            if (verifier.isPlayable(remembered)) {
                streams[renditionKey] = CachedStream(remembered, System.currentTimeMillis() + 30 * 60_000L)
                return remembered
            }
            memory.remove(renditionKey)
        }
        if (!forceRefresh && !preferLowBitrate && !track.previewOnly && track.audioUrl.isNotBlank() && track.audioUrl !in excludedAudioUrls && verifier.isPlayable(track)) {
            streams[renditionKey] = CachedStream(track, System.currentTimeMillis() + 5 * 60_000L)
            return track
        }
        val verifiedUrls = ConcurrentHashMap<String, StreamCheck>()
        val verify: suspend (Track) -> Boolean = verify@{ candidate ->
            val url = candidate.audioUrl
            if (url.isBlank() || url in excludedAudioUrls) return@verify false
            val check = verifiedUrls.computeIfAbsent(url) { StreamCheck() }
            // Different gateways sometimes return the same CDN URL.
            check.mutex.withLock {
                check.playable ?: verifier.isPlayable(candidate).also { check.playable = it }
            }
        }
        val resolver = PlayableResolver(verify, timeoutMs = 24_000L)
        val candidateResolver = PlayableResolver(verify, timeoutMs = 8_000L)
        val resolveVideo: YouTubeVideoResolver = { id, accept ->
            // Discovery and stream delivery can succeed on different gateways for the same ID.
            candidateResolver.resolve(
                track,
                direct = videoLookups(id, preferLowBitrate, accept),
                search = emptyList(),
                excludedAudioUrls = excludedAudioUrls,
            )
        }
        val direct = buildList<suspend () -> Track?> {
            if (track.source == TrackSource.INVIDIOUS && track.id.startsWith("invidious:")) {
                val id = track.id.removePrefix("invidious:")
                addAll(videoLookups(id, preferLowBitrate, verify))
            }
            if (track.source == TrackSource.ARCHIVE && track.id.startsWith("archive:")) {
                archive?.let { source -> add { source.resolveById(track.id.removePrefix("archive:")) } }
            }
        }
        val query = track.artist + " " + TrackMatcher.canonicalTitle(track.title)
        val enabled = networkResult { enabledSourcesProvider() }.orEmpty()
        val search = buildList<suspend () -> Track?> {
            sources.firstOrNull { it.source == TrackSource.JAMENDO && it.source in enabled }?.let { source ->
                add {
                    source.search(query.trim(), 1).firstOrNull { candidate ->
                        val expected = track.durationSeconds
                        val actual = candidate.durationSeconds
                        TrackMatcher.dedupeKey(track.title, track.artist) == TrackMatcher.dedupeKey(candidate.title, candidate.artist) &&
                            expected != null && actual != null && expected > 0 && actual > 0 &&
                            kotlin.math.abs(expected - actual) <= 8 && verify(candidate)
                    }
                }
            }
            newPipe?.let { source ->
                add { source.resolveFullAudio(track, preferLowBitrate = preferLowBitrate, accept = verify) }
            }
            jiosaavn?.let { source -> add { source.resolveFullAudio(track, verify) } }
            piped?.let { source -> add { source.resolveFullAudio(track, resolveVideo, verify) } }
            invidious?.let { source -> add { source.resolveFullAudio(track, resolveVideo, verify) } }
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
            newPipe?.let { source -> add { source.resolveFullAudio(track, relaxed = true, resolveVideo = resolveVideo, accept = verify) } }
        }
        // Same title, artist and version, but an upload whose length differs more than usual.
        val lastResort = buildList<suspend () -> Track?> {
            newPipe?.let { source -> add { source.resolveFullAudio(track, relaxed = true, loose = true, resolveVideo = resolveVideo, accept = verify) } }
        }
        val playable = withTimeoutOrNull(80_000L) {
            resolver.resolve(track, direct, search, excludedAudioUrls, backup, lastResort)
        }
            ?: return track.copy(audioUrl = "", previewOnly = false)
        // Signed media URLs are transient. Persist catalogue descriptors, not these URLs.
        streams[renditionKey] = CachedStream(playable, System.currentTimeMillis() + 30 * 60_000L)
        memory?.put(renditionKey, playable.audioUrl)
        return playable
    }

    private fun videoLookups(
        id: String,
        preferLowBitrate: Boolean,
        accept: suspend (Track) -> Boolean,
    ): List<suspend () -> Track?> = buildList {
        newPipe?.let { source -> add { source.resolveById(id, preferLowBitrate, accept) } }
        piped?.let { source -> add { source.resolveById(id, accept) } }
        invidious?.let { source -> add { source.resolveById(id, accept) } }
    }
}
