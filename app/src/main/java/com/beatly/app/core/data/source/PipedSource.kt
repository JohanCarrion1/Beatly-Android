package com.beatly.app.core.data.source

import android.util.Log
import com.beatly.app.core.data.remote.api.PipedApi
import com.beatly.app.core.data.remote.dto.PipedAudioStream
import com.beatly.app.core.data.remote.dto.PipedSearchItem
import com.beatly.app.core.data.remote.dto.PipedStreamResponse
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.util.TrackMatcher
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
    suspend fun resolveById(videoId: String): Track? {
        if (videoId.isBlank()) return null
        val response = withInstance { instance ->
            api.streams("$instance/streams/$videoId")
        } ?: return null
        val audioUrl = response.bestAudioUrl() ?: return null
        Log.d(TAG, "Stream de audio (Piped): $audioUrl")
        return Track(
            id = "invidious:$videoId",
            title = response.title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = response.uploader.orEmpty(),
            audioUrl = audioUrl,
            source = TrackSource.INVIDIOUS,
            artworkUrl = response.thumbnailUrl?.takeIf { it.isNotBlank() } ?: thumbnail(videoId),
            durationSeconds = response.duration,
        )
    }

    /** Finds a full-length stream for [track] (used to upgrade 30s previews). */
    suspend fun resolveFullAudio(track: Track): Track? {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null
        val item = bestItem(track, searchItems(query)) ?: return null
        val videoId = item.videoId() ?: return null
        return resolveById(videoId)?.copy(
            title = track.title.takeIf { it.isNotBlank() } ?: item.title.orEmpty(),
            artist = track.artist.takeIf { it.isNotBlank() } ?: item.uploaderName.orEmpty(),
            artworkUrl = track.artworkUrl ?: item.thumbnail ?: thumbnail(videoId),
            id = track.id,
        )
    }

    private suspend fun searchItems(query: String): List<PipedSearchItem> {
        val response = withInstance { instance ->
            api.search(
                url = "$instance/search",
                query = query.trim(),
                filter = FILTER,
            )
        } ?: return emptyList()
        return response.items
            .asSequence()
            .filter { (it.type == null || it.type == "stream") && it.videoId() != null }
            .take(MAX_ITEMS)
            .toList()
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

    /**
     * Only candidates whose title (and artist, when known) really match the wanted song are
     * accepted; this is what prevents a cover, a remix or an unrelated video from playing under
     * a song's name.
     */
    private fun bestItem(track: Track, items: List<PipedSearchItem>): PipedSearchItem? =
        items
            .filter { item ->
                TrackMatcher.isMatch(track.title, item.title.orEmpty(), track.artist, item.uploaderName.orEmpty())
            }
            .maxByOrNull { item ->
                TrackMatcher.score(track.title, item.title.orEmpty(), track.artist, item.uploaderName.orEmpty()) +
                    TrackMatcher.durationBonus(track.durationSeconds, item.duration?.toLong())
            }

    /**
     * Prefers progressive `audio/mp4` (plays everywhere in ExoPlayer), then `audio/webm`. Falls
     * back to whatever has a usable URL.
     */
    private fun PipedStreamResponse.bestAudioUrl(): String? {
        val playable = audioStreams.filter { !it.url.isNullOrBlank() }
        if (playable.isEmpty()) return null
        return playable
            .sortedWith(
                compareBy(
                    { it.rankByMime() },
                    { -(it.bitrate ?: 0L) },
                ),
            )
            .first()
            .url
    }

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
            "https://piped.yt".let { "https://api.piped.yt" },
            "https://pipedapi.adminforge.de",
            "https://pipedapi.owo.si",
            "https://pipedapi.ducks.party",
            "https://piped-api.codespace.cz",
            "https://pipedapi.reallyaweso.me",
            "https://api.piped.private.coffee",
            "https://pipedapi.darkness.services",
            "https://pipedapi.orangenet.cc",
        )

        private const val INSTANCE_TIMEOUT_MS = 6_000L
        private const val MAX_INSTANCES = 12
        private const val FILTER = "music_songs"
        private const val MAX_ITEMS = 15
        private const val DEFAULT_TITLE = "Video"
        private const val TAG = "BeatlyPiped"
    }
}
