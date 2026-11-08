package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.InvidiousApi
import com.beatly.app.core.data.remote.dto.InvidiousSearchItem
import com.beatly.app.core.data.remote.dto.InvidiousVideo
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Backed by a list of public Invidious instances (a YouTube front-end).
 *
 * Search is deliberately *lazy*: it only returns video metadata (id/title/author/thumbnail). The
 * actual stream is resolved per-video from `/api/v1/streams/{id}` the moment the user presses play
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
    suspend fun resolveById(videoId: String): Track? {
        if (videoId.isBlank()) return null
        val video = withInstance { instance -> api.streams("$instance/api/v1/streams/$videoId") } ?: return null
        val audioUrl = video.bestAudioUrl() ?: return null
        return Track(
            id = "invidious:$videoId",
            title = video.title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = video.author.orEmpty(),
            audioUrl = audioUrl,
            source = TrackSource.INVIDIOUS,
            artworkUrl = thumbnail(videoId),
            durationSeconds = video.lengthSeconds,
        )
    }

    /** Finds a full-length stream for [track] (used to upgrade 30s previews). */
    suspend fun resolveFullAudio(track: Track): Track? {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null
        val item = bestItem(track, searchItems(query, page = 1)) ?: return null
        val videoId = item.videoId ?: return null
        return resolveById(videoId)?.copy(
            title = track.title.takeIf { it.isNotBlank() } ?: item.title.orEmpty(),
            artist = track.artist.takeIf { it.isNotBlank() } ?: item.author.orEmpty(),
            artworkUrl = track.artworkUrl ?: thumbnail(videoId),
            id = track.id,
        )
    }

    private suspend fun searchItems(query: String, page: Int): List<InvidiousSearchItem> {
        if (query.isBlank()) return emptyList()
        return withInstance { instance ->
            api.search(
                url = "$instance/api/v1/search",
                query = query.trim(),
                type = TYPE_VIDEO,
                filter = FILTER,
                page = page.takeIf { it > 1 },
            )
        }.orEmpty()
            .asSequence()
            .filter { (it.type == null || it.type == "video") && !it.videoId.isNullOrBlank() }
            .take(MAX_ITEMS)
            .toList()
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
     * Only candidates whose title (and artist, when known) really match the wanted song are
     * accepted; this is what prevents a cover, a remix or an unrelated video from playing under
     * a song's name.
     */
    private fun bestItem(track: Track, items: List<InvidiousSearchItem>): InvidiousSearchItem? =
        items
            .filter { item ->
                TrackMatcher.isMatch(track.title, item.title.orEmpty(), track.artist, item.author.orEmpty())
            }
            .maxByOrNull { item ->
                TrackMatcher.score(track.title, item.title.orEmpty(), track.artist, item.author.orEmpty()) +
                    TrackMatcher.durationBonus(track.durationSeconds, item.lengthSeconds?.toLong())
            }

    private fun InvidiousVideo.bestAudioUrl(): String? =
        adaptiveFormats
            .filter { it.type?.startsWith("audio") == true && !it.url.isNullOrBlank() }
            .maxByOrNull { it.bitrate ?: 0L }
            ?.url

    /**
     * Races every candidate instance in parallel and returns the first non-null answer. Each
     * attempt is bounded by [INSTANCE_TIMEOUT_MS]; the rest are cancelled as soon as one wins.
     */
    private suspend fun <T> withInstance(block: suspend (String) -> T): T? = coroutineScope {
        val candidates = candidateInstances()
        if (candidates.isEmpty()) return@coroutineScope null

        val channel = Channel<Pair<String, T?>>(Channel.UNLIMITED)
        val jobs = candidates.map { instance ->
            launch {
                val value = withTimeoutOrNull(INSTANCE_TIMEOUT_MS) {
                    runCatching { block(instance) }.getOrNull()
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
            channel.close()
            jobs.forEach { it.cancel() }
        }
        result
    }

    private suspend fun candidateInstances(): List<String> {
        val configured = runCatching { instancesProvider() }.getOrDefault("")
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

        private const val INSTANCE_TIMEOUT_MS = 6_000L
        private const val MAX_INSTANCES = 6
        private const val TYPE_VIDEO = "video"
        private const val FILTER = "music_songs"
        private const val MAX_ITEMS = 15
        private const val DEFAULT_TITLE = "Video"
    }
}
