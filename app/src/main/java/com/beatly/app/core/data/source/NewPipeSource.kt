package com.beatly.app.core.data.source

import android.util.Log
import com.beatly.app.core.data.source.newpipe.NewPipeDownloader
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.TrackNoise
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.recommendation.SongRadioSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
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
class NewPipeSource : SearchSource, SongRadioSource {
    private data class Mix(
        val extractor: PlaylistExtractor,
        var next: Page?,
        val created: Long,
        var tracks: List<Track>,
    )
    private val mixLock = Mutex()
    private val mixes = LinkedHashMap<String, Mix>()

    /** A YouTube Mix is based on this recording, rather than an artist's top chart. */
    override suspend fun recommendations(seed: Track, excludedIds: Set<String>): List<Track> = withContext(Dispatchers.IO) {
        mixLock.withLock {
            networkResult {
                var mix = mixes[seed.id]?.takeIf { System.currentTimeMillis() - it.created < 30 * 60_000L }
                if (mix == null) {
                    val video = radioVideoId(seed)
                    if (video == null || !video.matches(Regex("[A-Za-z0-9_-]{11}"))) return@networkResult emptyList()
                    mix = openMix(video) ?: return@networkResult emptyList()
                    mixes.remove(seed.id)
                    mixes[seed.id] = mix
                    while (mixes.size > 12) mixes.remove(mixes.keys.first())
                } else if (mix.tracks.count { it.id !in excludedIds } < 12 && Page.isValid(mix.next)) {
                    val activeMix = mix
                    val continuation = requireNotNull(activeMix.next)
                    val page = extractorSemaphore.withPermit {
                        runInterruptible(Dispatchers.IO) { activeMix.extractor.getPage(continuation) }
                    }
                    mix.next = page.nextPage
                    mix.tracks = (mix.tracks + page.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toTrack() })
                        .distinctBy { it.id }.takeLast(200)
                }
                mix.tracks.filter {
                    it.id != seed.id && it.id !in excludedIds &&
                        !TrackMatcher.isMatch(seed.title, it.title, seed.artist, it.artist) &&
                        (it.durationSeconds ?: 0) in 45..1200 && !TrackNoise.isJunk(it)
                }
            }.orEmpty()
        }
    }


    private suspend fun radioVideoId(seed: Track): String? {
        if (seed.id.startsWith(INVIDIOUS_PREFIX)) return seed.id.removePrefix(INVIDIOUS_PREFIX)
        val query = seed.artist + " " + TrackMatcher.canonicalTitle(seed.title)
        for (musicOnly in listOf(true, false)) {
            val items = networkResult {
                extractorSemaphore.withPermit {
                    runInterruptible(Dispatchers.IO) { fetchItems(query, musicOnly) }
                }
            }.orEmpty()
            val match = items.firstOrNull {
                TrackMatcher.isMatch(seed.title, it.name.orEmpty(), seed.artist, it.uploaderName.orEmpty()) &&
                    TrackMatcher.durationMatches(seed.durationSeconds, it.duration.toInt())
            }?.videoId()
            if (match != null) return match
        }
        return null
    }

    private suspend fun openMix(video: String): Mix? {
        // Music radio first (the same station kind SimpMusic requests), general Mix as fallback.
        for (prefix in listOf("RDAMVM", "RD")) {
            val mix = networkResult {
                val extractor = ServiceList.YouTube.getPlaylistExtractor(
                    "https://www.youtube.com/watch?v=$video&list=$prefix$video",
                )
                val page = extractorSemaphore.withPermit {
                    runInterruptible(Dispatchers.IO) {
                        extractor.fetchPage()
                        extractor.initialPage
                    }
                }
                val tracks = page.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toTrack() }
                if (tracks.isEmpty()) null else Mix(extractor, page.nextPage, System.currentTimeMillis(), tracks)
            }
            if (mix != null) return mix
        }
        return null
    }

    override val source = TrackSource.INVIDIOUS

    // A search typed in the app must not leave the player waiting for its turn.
    private val extractorSemaphore = Semaphore(MAX_PARALLEL_EXTRACTIONS)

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
        val info = extractorSemaphore.withPermit {
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(EXTRACTION_TIMEOUT_MS) {
                    runCatching { StreamInfo.getInfo(ServiceList.YouTube, watchUrl(videoId)) }
                        .onFailure { Log.w(TAG, "Extracción NewPipe falló para $videoId: ${it.message}") }
                        .getOrNull()
                }
            }
        } ?: return null

        val audioUrl = bestAudioUrl(info.audioStreams) ?: return null
        Log.d(TAG, "Audio extraído para " + videoId)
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

    /**
     * Finds a full-length stream for [track] (used to upgrade 30s previews / metadata matches).
     * [relaxed] is the last resort: same title, artist and version with a different intro or outro.
     */
    suspend fun resolveFullAudio(
        track: Track,
        relaxed: Boolean = false,
        loose: Boolean = false,
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        fun fitsLength(seconds: Int?, uploader: String): Boolean =
            TrackMatcher.acceptsDuration(track.durationSeconds, seconds, track.artist, uploader) ||
                (relaxed && TrackMatcher.isOfficialUpload(track.artist, uploader) &&
                    TrackMatcher.acceptsBackupDuration(track.durationSeconds, seconds)) ||
                (loose && TrackMatcher.acceptsLooseDuration(track.durationSeconds, seconds))

        val query = listOf(track.artist, TrackMatcher.canonicalTitle(track.title))
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null

        val tried = HashSet<String>()
        // YouTube Music songs first. When none of them is THE recording (or its stream fails),
        // fall back to ordinary YouTube videos instead of giving up.
        for (musicOnly in listOf(true, false)) {
            val items = extractorSemaphore.withPermit {
                withContext(Dispatchers.IO) {
                    runCatching { fetchItems(query, musicOnly) }.getOrDefault(emptyList())
                }
            }.filter {
                TrackMatcher.isMatch(track.title, it.name.orEmpty(), track.artist, it.uploaderName.orEmpty()) &&
                    fitsLength(it.duration.toInt(), it.uploaderName.orEmpty())
            }.sortedByDescending {
                TrackMatcher.score(track.title, it.name.orEmpty(), track.artist, it.uploaderName.orEmpty()) +
                    TrackMatcher.durationBonus(track.durationSeconds, it.duration)
            }.take(MAX_CANDIDATES)
            for (item in items) {
                val id = item.videoId() ?: continue
                if (!tried.add(id)) continue
                val candidate = resolveById(id) ?: continue
                if (TrackMatcher.isMatch(track.title, candidate.title, track.artist, candidate.artist) &&
                    fitsLength(candidate.durationSeconds, candidate.artist) && accept(candidate)
                ) {
                    return candidate
                }
            }
        }
        return null
    }

    private suspend fun searchItems(query: String): List<StreamInfoItem> =
        extractorSemaphore.withPermit {
            // YouTube Music first; if it yields nothing for this query/region, retry with a general
            // YouTube search so coverage stays as broad as possible.
            runCatching { fetchItems(query, musicOnly = true) }.getOrDefault(emptyList())
                .ifEmpty { fetchItems(query, musicOnly = false) }
        }

    private fun fetchItems(query: String, musicOnly: Boolean): List<StreamInfoItem> {
        val service = ServiceList.YouTube
        val filters = if (musicOnly) listOf(MUSIC_FILTER) else emptyList()
        val handler = service.searchQHFactory.fromQuery(query.trim(), filters, "")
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
     * Prefers progressive `audio/mp4` (plays everywhere in ExoPlayer), then MP3, then WebM/Opus.
     */
    private fun bestAudioUrl(streams: List<AudioStream>): String? {
        // Newer extractor versions may mark URL streams with isUrl=false; accept any stream
        // whose content is a usable http(s) URL.
        val usable = streams.filter { s ->
            !s.content.isNullOrBlank() && (s.isUrl || s.content!!.startsWith("http"))
        }
        // The player opens one plain file; DASH/HLS entries only work when nothing else exists.
        val playable = usable.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .ifEmpty { usable }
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
        const val MAX_CANDIDATES = 4
        const val MAX_PARALLEL_EXTRACTIONS = 3
        const val EXTRACTION_TIMEOUT_MS = 20_000L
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
