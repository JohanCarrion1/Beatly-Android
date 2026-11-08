package com.beatly.app.core.data.source

import android.util.Log
import com.beatly.app.core.data.source.newpipe.NewPipeDownloader
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Primary YouTube back-end based on the [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor).
 *
 * Unlike Invidious/Piped (which call a third-party server), this runs the whole extraction **on the
 * device**, which is exactly what makes it work from a residential IP where the YouTube front-ends
 * are blocked. It is used both as a search source and (preferentially) as the full-audio resolver.
 *
 * Search is lazy: items carry metadata only, and the real M4A/WebM URL is resolved on play through
 * [resolveById]. [TrackSource.INVIDIOUS] is reused on purpose — this is still YouTube.
 */
class NewPipeSource : SearchSource {

    override val source = TrackSource.INVIDIOUS

    private data class CachedAudio(val url: String, val expiresAtMillis: Long)

    private val streamCache = ConcurrentHashMap<String, CachedAudio>()
    private val extractorSemaphore = Semaphore(1)

    init {
        ensureInitialized()
    }

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        return withContext(Dispatchers.IO) {
            runCatching { searchItems(query) }
                .onFailure { Log.w(TAG, "Búsqueda NewPipe falló: ${it.message}") }
                .getOrDefault(emptyList())
        }.mapNotNull { it.toTrack() }
    }

    /** Resolves a YouTube video id to a full-length, playable [Track]. */
    suspend fun resolveById(videoId: String): Track? {
        if (videoId.isBlank()) return null
        streamCache[videoId]?.let { cached ->
            if (cached.expiresAtMillis > System.currentTimeMillis()) {
                // rebuild minimal track? not ideal, but we have URL. Instead, just skip cache reuse with full metadata.
            }
        }
        val info = extractorSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(12000L) {
                    runCatching { StreamInfo.getInfo(ServiceList.YouTube, watchUrl(videoId)) }
                        .onFailure { Log.w(TAG, "Extracción NewPipe falló para $videoId: ${it.message}") }
                        .getOrNull()
                }
            }
        } ?: return null

        val audioUrl = bestAudioUrl(info.audioStreams) ?: return null
        streamCache[videoId] = CachedAudio(audioUrl, System.currentTimeMillis() + 24L*60L*60L*1000L)
        Log.d(TAG, "Stream de audio (NewPipe): $audioUrl")
        return Track(
            id = "$INVIDIOUS_PREFIX$videoId",
            title = info.name?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = info.uploaderName.orEmpty(),
            audioUrl = audioUrl,
            source = TrackSource.INVIDIOUS,
            artworkUrl = info.bestThumbnail() ?: thumbnail(videoId),
            durationSeconds = info.duration.toInt().takeIf { it > 0 },
            popularity = info.viewCount.takeIf { it > 0 },
        )
    }

    /**
     * Lightweight variant of [resolveById] used when only the playback URL is needed: fetches the
     * video page with the stream extractor and returns the best progressive audio URL, without
     * building any metadata. Same on-device extraction, less work.
     */
    suspend fun resolveAudioStream(videoId: String): String? {
        if (videoId.isBlank()) return null
        return extractorSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                runCatching {
                    val extractor = ServiceList.YouTube.getStreamExtractor(watchUrl(videoId))
                    extractor.fetchPage()
                    bestAudioUrl(extractor.audioStreams)
                }
                    .onFailure { Log.w(TAG, "resolveAudioStream falló para $videoId: ${it.message}") }
                    .getOrNull()
            }
        }
    }

    /** Finds a full-length stream for [track] (used to upgrade 30s previews / metadata matches). */
    suspend fun resolveFullAudio(track: Track): Track? {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null

        val item = extractorSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                runCatching { bestItem(track, searchItemsLocked(query)) }.getOrNull()
            }
        } ?: return null

        val videoId = item.videoId() ?: return null
        return resolveById(videoId)?.copy(
            title = track.title.takeIf { it.isNotBlank() } ?: item.name.orEmpty(),
            artist = track.artist.takeIf { it.isNotBlank() } ?: item.uploaderName.orEmpty(),
            artworkUrl = track.artworkUrl ?: item.bestThumbnail(),
            popularity = item.viewCount.takeIf { it > 0 },
            id = track.id,
        )
    }

    private suspend fun searchItems(query: String): List<StreamInfoItem> =
        extractorSemaphore.withPermit { searchItemsLocked(query) }

    private suspend fun searchItemsLocked(query: String): List<StreamInfoItem> {
        val service = ServiceList.YouTube
        // YouTube Music first; if it yields nothing for this query/region, retry with a general
        // YouTube search so coverage stays as broad as possible.
        val musicItems = runCatching {
            val handler = service.searchQHFactory.fromQuery(query.trim(), listOf(MUSIC_FILTER), "")
            val extractor = service.getSearchExtractor(handler)
            extractor.fetchPage()
            extractor.initialPage.items.filterIsInstance<StreamInfoItem>()
        }.getOrDefault(emptyList())
        if (musicItems.isNotEmpty()) return musicItems.take(MAX_ITEMS)

        val handler = service.searchQHFactory.fromQuery(query.trim(), emptyList(), "")
        val extractor = service.getSearchExtractor(handler)
        extractor.fetchPage()
        return extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(MAX_ITEMS)
    }

    private fun StreamInfoItem.toTrack(): Track? {
        val videoId = videoId() ?: return null
        return Track(
            // Metadata only for now; [resolveById] fills in the audio URL on play.
            id = "$INVIDIOUS_PREFIX$videoId",
            title = name?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = uploaderName.orEmpty(),
            audioUrl = "",
            source = TrackSource.INVIDIOUS,
            artworkUrl = bestThumbnail() ?: thumbnail(videoId),
            durationSeconds = duration.toInt().takeIf { it > 0 },
            popularity = viewCount.takeIf { it > 0 },
        )
    }

    private fun StreamInfoItem.videoId(): String? {
        val link = url ?: return null
        return when {
            YOUTUBE_WATCH in link ->
                link.substringAfter(YOUTUBE_WATCH).substringBefore('&').takeIf { it.isNotBlank() }
            YOUTUBE_SHORT in link ->
                link.substringAfter(YOUTUBE_SHORT).substringBefore('?').takeIf { it.isNotBlank() }
            else -> null
        }
    }

    /**
     * Only candidates whose title (and artist, when known) really match the wanted song are
     * accepted; this is what prevents a cover, a remix or an unrelated video from playing under
     * a song's name.
     */
    private fun bestItem(track: Track, items: List<StreamInfoItem>): StreamInfoItem? {
        // Primera pasada: filtro estricto (título + artista), como siempre.
        val strict = items
            .filter { item ->
                TrackMatcher.isMatch(track.title, item.name.orEmpty(), track.artist, item.uploaderName.orEmpty())
            }
            .maxByOrNull { item ->
                TrackMatcher.score(track.title, item.name.orEmpty(), track.artist, item.uploaderName.orEmpty()) +
                    TrackMatcher.durationBonus(track.durationSeconds, item.duration)
            }
        if (strict != null) return strict

        // Segunda pasada (nueva): el catálogo (Deezer) sabe la duración EXACTA de la canción;
        // un video de YouTube con el mismo título y duración casi idéntica (±15s) es casi
        // seguro la misma grabación. Esto rescata las canciones que antes quedaban en 30s.
        return items
            .filter { item ->
                TrackMatcher.titleScore(track.title, item.name.orEmpty()) >= 0.6 &&
                    TrackMatcher.durationBonus(track.durationSeconds, item.duration) > 0.0
            }
            .maxByOrNull { item ->
                TrackMatcher.titleScore(track.title, item.name.orEmpty()) +
                    TrackMatcher.durationBonus(track.durationSeconds, item.duration)
            }
    }

    /**
     * Prefers progressive `audio/mp4` (plays everywhere in ExoPlayer), then MP3, then WebM/Opus.
     */
    private fun bestAudioUrl(streams: List<AudioStream>): String? {
        // Newer extractor versions may mark URL streams with isUrl=false; accept any stream
        // whose content is a usable http(s) URL.
        val playable = streams.filter { s ->
            !s.content.isNullOrBlank() && (s.isUrl || s.content!!.startsWith("http"))
        }
        if (playable.isEmpty()) return null
        val target = TARGET_BITRATE_KBPS * 1000
        val filtered = playable.filter { it.averageBitrate <= target }
        val candidates = if (filtered.isNotEmpty()) filtered else playable
        val chosen = candidates
            .sortedWith(compareBy({ it.rankByMime() }, { -it.averageBitrate }))
            .firstOrNull() ?: playable.sortedWith(compareBy({ it.rankByMime() }, { -it.averageBitrate })).firstOrNull()
        return chosen?.content
    }

    private fun AudioStream.rankByMime(): Int {
        val mime = format?.mimeType?.lowercase().orEmpty()
        return when {
            mime.contains("audio/mp4") -> 0
            mime.contains("mp4") -> 1
            mime.contains("mpeg") || mime.contains("audio/mpeg") -> 2
            mime.contains("webm") || mime.contains("opus") -> 3
            else -> 4
        }
    }

    private fun StreamInfo.bestThumbnail(): String? =
        thumbnails.maxByOrNull { it.height }?.url

    private fun StreamInfoItem.bestThumbnail(): String? =
        thumbnails.maxByOrNull { it.height }?.url

    private fun thumbnail(videoId: String): String = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    private fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"

    private fun ensureInitialized() {
        if (initialized.compareAndSet(false, true)) {
            runCatching {
                NewPipe.init(NewPipeDownloader(), Localization(LANGUAGE_CODE, COUNTRY_CODE))
            }.onFailure { Log.e(TAG, "No se pudo inicializar NewPipe: ${it.message}") }
        }
    }

    private companion object {
        val initialized = AtomicBoolean(false)
        const val MUSIC_FILTER = "music_songs"
        const val MAX_ITEMS = 15
        const val DEFAULT_TITLE = "YouTube"
        const val INVIDIOUS_PREFIX = "invidious:"
        const val YOUTUBE_WATCH = "watch?v="
        const val YOUTUBE_SHORT = "youtu.be/"
        const val LANGUAGE_CODE = "es"
        const val COUNTRY_CODE = "ES"
        const val TAG = "BeatlyNewPipe"
        const val TARGET_BITRATE_KBPS = 128
    }
}
