package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.PipedApi
import com.beatly.app.core.data.remote.dto.PipedAudioStream
import com.beatly.app.core.data.remote.dto.PipedSearchItem
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.source.YouTubeVideoResolver
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * YouTube backend based on the Piped API (a modern, actively maintained Invidious fork).
 *
 * Piped exposes a much simpler stream payload (`audioStreams[].url` points straight at a playable
 * M4A/WebM file), so it is preferred over Invidious when both are available.
 *
 * Like [InvidiousSource], search is lazy (metadata only) and the real stream is resolved on play.
 * Instances are raced in parallel; the first one that answers wins and is cached for next time.
 * [TrackSource.INVIDIOUS] is reused on purpose — Piped is just another YouTube front-end.
 */
class PipedSource(
    private val api: PipedApi,
    private val instancesProvider: suspend () -> String = { DEFAULT_INSTANCES },
) : SearchSource {

    override val source = TrackSource.INVIDIOUS

    @Volatile
    private var lastGoodInstance: String? = null

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        return searchItems(query)
            .mapNotNull { it.toTrack() }
    }

    /** Resolves a YouTube video id to a full-length audio [Track]. */
    suspend fun resolveById(
        videoId: String,
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        if (videoId.isBlank()) return null
        return withInstance { instance ->
            val response = api.streams("$instance/streams/$videoId")
            val urls = response.audioStreams
                .sortedWith(compareBy({ it.rankByMime() }, { -(it.bitrate ?: 0L) }))
                .mapNotNull { it.url?.takeIf(String::isNotBlank) }
                .distinct().take(3)
            val track = Track(
                id = "invidious:$videoId",
                title = response.title?.takeIf(String::isNotBlank) ?: DEFAULT_TITLE,
                artist = response.uploader.orEmpty(),
                audioUrl = "",
                source = TrackSource.INVIDIOUS,
                artworkUrl = response.thumbnailUrl ?: thumbnail(videoId),
                durationSeconds = response.duration,
            )
            // A response is useful only after at least one of its streams works.
            urls.firstNotNullOfOrNull { url ->
                val candidate = track.copy(audioUrl = url)
                candidate.takeIf { withTimeoutOrNull(2_500L) { accept(it) } == true }
            }
        }
    }

    suspend fun resolveFullAudio(
        track: Track,
        resolveVideo: YouTubeVideoResolver = ::resolveById,
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        val query = listOf(TrackMatcher.primaryArtist(track.artist), TrackMatcher.canonicalTitle(track.title))
            .filter(String::isNotBlank).joinToString(" ")
        val matches = searchItems(query) { item -> item.toTrack()?.let { matches(track, it) } == true }
            .mapNotNull { it.toTrack() }
            .distinctBy { it.id }
            .sortedByDescending { candidate ->
                TrackMatcher.score(track.title, candidate.title, track.artist, candidate.artist) +
                    TrackMatcher.durationBonus(track.durationSeconds, candidate.durationSeconds?.toLong())
            }
            .take(3)
        for (candidate in matches) {
            resolveVideo(candidate.id.removePrefix("invidious:")) { stream ->
                matches(track, stream) && accept(stream)
            }?.let { return it }
        }
        return null
    }

    private fun matches(wanted: Track, candidate: Track): Boolean =
        TrackMatcher.isMatch(wanted.title, candidate.title, wanted.artist, candidate.artist) &&
            TrackMatcher.acceptsDuration(wanted.durationSeconds, candidate.durationSeconds, wanted.artist, candidate.artist)

    private suspend fun searchItems(
        query: String,
        match: (PipedSearchItem) -> Boolean = { true },
    ): List<PipedSearchItem> {
        if (query.isBlank()) return emptyList()
        for (filter in listOf("music_songs", "videos")) {
            val items = withInstance { instance ->
                api.search(url = "$instance/search", query = query.trim(), filter = filter).items
                    .filter { (it.type == null || it.type == "stream") && it.videoId() != null }
                    .filter(match).take(MAX_ITEMS).takeIf { it.isNotEmpty() }
            }
            if (items != null) return items
        }
        return emptyList()
    }

    private fun PipedSearchItem.toTrack(): Track? {
        val videoId = videoId() ?: return null
        return Track(
            // Metadata only for now; [resolveById] fills in the audio URL on play.
            id = "invidious:$videoId",
            title = title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = uploaderName.orEmpty(),
            audioUrl = "",
            source = TrackSource.INVIDIOUS,
            artworkUrl = thumbnail?.takeIf { it.isNotBlank() } ?: thumbnail(videoId),
            durationSeconds = duration,
            popularity = views,
        )
    }

    private fun PipedSearchItem.videoId(): String? =
        url?.substringAfter("v=", "")?.substringBefore('&')?.takeIf { it.isNotBlank() }

    private fun PipedAudioStream.rankByMime(): Int = when {
        mimeType?.startsWith("audio/mp4") == true -> 0
        format?.contains("M4A", ignoreCase = true) == true -> 0
        mimeType?.startsWith("audio/webm") == true -> 1
        else -> 2
    }

    /**
     * Races every candidate instance in parallel and returns the first non-null answer. Instances
     * are bounded by [INSTANCE_TIMEOUT_MS]; the rest are cancelled as soon as one wins.
     */
    private suspend fun <T> withInstance(block: suspend (String) -> T?): T? = coroutineScope {
        val candidates = candidateInstances()
        if (candidates.isEmpty()) return@coroutineScope null

        val channel = Channel<Pair<String, T?>>(Channel.UNLIMITED)
        val jobs = candidates.map { instance ->
            launch {
                val value = withTimeoutOrNull(INSTANCE_TIMEOUT_MS) {
                    networkResult { block(instance) }
                }
                channel.send(instance to value)
            }
        }

        var result: T? = null
        var received = 0
        try {
            while (result == null && received < candidates.size) {
                val (instance, value) = channel.receive()
                received++
                if (value != null) {
                    lastGoodInstance = instance
                    result = value
                }
            }
        } finally {
            jobs.forEach { it.cancel() }
            channel.cancel()
        }
        result
    }

    private suspend fun candidateInstances(): List<String> {
        val configured = networkResult { instancesProvider() }.orEmpty()
        return buildList {
            lastGoodInstance?.let { add(it) }
            addAll(configured.splitInstances())
            addAll(EXTRA_FALLBACKS)
        }
            .map { it.trim().trimEnd('/') }
            .filter { it.startsWith("http") }
            .distinct()
            .take(MAX_INSTANCES)
    }

    private fun String.splitInstances(): List<String> =
        split(',', '\n', ';').map { it.trim() }.filter { it.isNotBlank() }

    private fun thumbnail(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    companion object {
        // Instancias públicas oficiales (docs.piped.video, nov 2026). Las instancias mueren
        // con frecuencia: la lista se actualizó tras verificar que kavin.rocks/adminforge/lunar
        // ya no respondían, lo que dejaba la fuente muerta y la app "sin cargar".
        const val DEFAULT_INSTANCES =
            "https://pipedapi.leptons.xyz,https://pipedapi.nosebs.ru," +
                "https://piped-api.privacy.com.de,https://pipedapi.drgns.space"

        val EXTRA_FALLBACKS = listOf(
            "https://pipedapi.leptons.xyz",
            "https://pipedapi.nosebs.ru",
            "https://piped-api.privacy.com.de",
            "https://pipedapi.drgns.space",
            "https://pipedapi.kavin.rocks",
            "https://pipedapi-libre.kavin.rocks",
            "https://api.piped.yt",
            "https://pipedapi.adminforge.de",
            "https://pipedapi.owo.si",
            "https://pipedapi.ducks.party",
            "https://piped-api.codespace.cz",
            "https://pipedapi.reallyaweso.me",
            "https://api.piped.private.coffee",
            "https://pipedapi.darkness.services",
            "https://pipedapi.orangenet.cc",
        )

        private const val INSTANCE_TIMEOUT_MS = 9_000L
        private const val MAX_INSTANCES = 12
        private const val MAX_ITEMS = 15
        private const val DEFAULT_TITLE = "Video"
        private const val TAG = "BeatlyPiped"
    }
}
