package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.InvidiousApi
import com.beatly.app.core.data.remote.dto.InvidiousSearchItem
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
 * Backed by a list of public Invidious instances (a YouTube front-end).
 *
 * Search is deliberately *lazy*: it only returns video metadata (id/title/author/thumbnail). The
 * actual stream is resolved per-video from `/api/v1/videos/{id}` when Media3 loads the song
 * (see [resolveById]). Resolving every stream during search was far too slow — a single slow
 * instance would blow the search budget and the whole source returned nothing.
 *
 * Instances are raced in parallel and the first one to answer wins, so a dead or slow instance
 * never blocks the UI. The last working instance is cached and prioritized next time.
 */
class InvidiousSource(
    private val api: InvidiousApi,
    private val instancesProvider: suspend () -> String,
) : SearchSource {

    override val source = TrackSource.INVIDIOUS

    @Volatile
    private var lastGoodInstance: String? = null

    override suspend fun search(query: String, page: Int): List<Track> {
        val items = searchItems(query, page)
        if (items.isEmpty()) return emptyList()
        return items.mapNotNull { it.toTrack() }
    }

    /** Resolves a specific YouTube video id to a full-length audio [Track]. */
    suspend fun resolveById(
        videoId: String,
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        if (videoId.isBlank()) return null
        return withInstance { instance ->
            val response = api.streams("$instance/api/v1/videos/$videoId")
            val urls = response.adaptiveFormats
                .filter { it.type?.startsWith("audio/") == true }
                .sortedWith(compareBy({ it.type?.startsWith("audio/mp4") != true }, { -(it.bitrate ?: 0L) }))
                .mapNotNull { it.url?.takeIf(String::isNotBlank) }
                .distinct().take(3)
            val track = Track(
                id = "invidious:$videoId",
                title = response.title?.takeIf(String::isNotBlank) ?: DEFAULT_TITLE,
                artist = response.author.orEmpty(),
                audioUrl = "",
                source = TrackSource.INVIDIOUS,
                artworkUrl = thumbnail(videoId),
                durationSeconds = response.lengthSeconds,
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
        query: String, page: Int = 1,
        match: (InvidiousSearchItem) -> Boolean = { true },
    ): List<InvidiousSearchItem> {
        if (query.isBlank()) return emptyList()
        return withInstance { instance ->
            api.search(
                url = "$instance/api/v1/search", query = query.trim(), type = TYPE_VIDEO, filter = null,
                page = page.takeIf { it > 1 },
            ).filter { (it.type == null || it.type == "video") && !it.videoId.isNullOrBlank() }
                .filter(match).take(MAX_ITEMS).takeIf { it.isNotEmpty() }
        }.orEmpty()
    }

    private fun InvidiousSearchItem.toTrack(): Track? {
        val videoId = videoId ?: return null
        return Track(
            // Metadata only for now; [resolveById] fills in the audio URL on play.
            id = "invidious:$videoId",
            title = title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = author.orEmpty(),
            audioUrl = "",
            source = TrackSource.INVIDIOUS,
            artworkUrl = videoThumbnails.maxByOrNull { it.width ?: 0 }?.url ?: thumbnail(videoId),
            durationSeconds = lengthSeconds,
            popularity = viewCount,
        )
    }

    /**
     * Races every candidate instance in parallel and returns the first non-null answer. Each
     * attempt is bounded by [INSTANCE_TIMEOUT_MS]; the rest are cancelled as soon as one wins.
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
        // Official live instances (docs.invidious.io, nov 2026).
        const val DEFAULT_INSTANCES =
            "https://inv.nadeko.net,https://invidious.nerdvpn.de," +
                "https://yt.chocolatemoo53.com,https://invidious.tiekoetter.com"

        /** Known-good instances appended when the configured ones fail. */
        val EXTRA_FALLBACKS = listOf(
            "https://inv.nadeko.net",
            "https://invidious.nerdvpn.de",
            "https://yt.chocolatemoo53.com",
            "https://invidious.tiekoetter.com",
        )

        private const val INSTANCE_TIMEOUT_MS = 9_000L
        private const val MAX_INSTANCES = 6
        private const val TYPE_VIDEO = "video"
        private const val MAX_ITEMS = 15
        private const val DEFAULT_TITLE = "Video"
    }
}
