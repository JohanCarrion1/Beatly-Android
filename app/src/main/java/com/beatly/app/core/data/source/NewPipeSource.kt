package com.beatly.app.core.data.source

import android.util.Log
import com.beatly.app.core.data.source.newpipe.NewPipeDownloader
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import com.beatly.app.core.domain.source.YouTubeVideoResolver
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.TrackNoise
import com.beatly.app.core.domain.util.YouTubeLink
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.recommendation.SongRadioSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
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
 * Primary YouTube back-end based on [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor).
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
    suspend fun resolveById(
        videoId: String,
        preferLowBitrate: Boolean = false,
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        val info = streamInfo(videoId) ?: return null
        val description = info.toTrack(videoId)
        for (url in progressiveUrls(info, preferLowBitrate)) {
            val candidate = description.copy(audioUrl = url)
            if (withTimeoutOrNull(3_000L) { accept(candidate) } == true) return candidate
        }
        return null
    }

    suspend fun videoMetadata(videoId: String): Track? = streamInfo(videoId)?.toTrack(videoId)

    data class ImportedPlaylist(val name: String, val tracks: List<Track>)

    suspend fun importPlaylist(playlistId: String): ImportedPlaylist? =
        withTimeoutOrNull(PLAYLIST_TIMEOUT_MS) {
            networkResult {
                val extractor = ServiceList.YouTube.getPlaylistExtractor(
                    "https://www.youtube.com/playlist?list=$playlistId",
                )
                var page = extractorSemaphore.withPermit {
                    runInterruptible(Dispatchers.IO) {
                        extractor.fetchPage()
                        extractor.initialPage
                    }
                }
                val tracks = linkedMapOf<String, Track>()
                val continuations = mutableSetOf<Triple<String?, String?, String?>>()
                while (true) {
                    page.items.filterIsInstance<StreamInfoItem>().mapNotNull { it.toTrack() }
                        .forEach { tracks.putIfAbsent(it.id, it) }
                    val next = page.nextPage?.takeIf(Page::isValid) ?: break
                    val cursor = Triple(next.url, next.id, next.body?.toString(Charsets.UTF_8))
                    check(continuations.size < MAX_PLAYLIST_PAGES && continuations.add(cursor))
                    page = extractorSemaphore.withPermit {
                        runInterruptible(Dispatchers.IO) { extractor.getPage(next) }
                    }
                }
                tracks.values.toList().takeIf { it.isNotEmpty() }?.let {
                    ImportedPlaylist(extractor.name.orEmpty().ifBlank { "Playlist de YouTube" }, it)
                }
            }
        }

    private suspend fun streamInfo(videoId: String): StreamInfo? {
        if (!videoId.matches(VIDEO_ID)) return null
        return withTimeoutOrNull(EXTRACTION_TIMEOUT_MS) {
            extractorSemaphore.withPermit {
                networkResult {
                    runInterruptible(Dispatchers.IO) { StreamInfo.getInfo(ServiceList.YouTube, watchUrl(videoId)) }
                }
            }
        }
    }

    private fun StreamInfo.toTrack(videoId: String): Track =
        Track(
            id = "$INVIDIOUS_PREFIX$videoId",
            title = name?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = uploaderName.orEmpty(),
            audioUrl = "",
            source = TrackSource.INVIDIOUS,
            artworkUrl = bestThumbnail() ?: thumbnail(videoId),
            durationSeconds = duration.toInt().takeIf { it > 0 },
            popularity = viewCount.takeIf { it > 0 },
        )

    /**
     * Finds a full-length stream for [track] (used to upgrade 30s previews / metadata matches).
     * [relaxed] is the last resort: same title, artist and version with a different intro or outro.
     */
    suspend fun resolveFullAudio(
        track: Track,
        relaxed: Boolean = false,
        loose: Boolean = false,
        preferLowBitrate: Boolean = false,
        resolveVideo: YouTubeVideoResolver = { id, predicate -> resolveById(id, preferLowBitrate, predicate) },
        accept: suspend (Track) -> Boolean = { true },
    ): Track? {
        fun fitsLength(seconds: Int?, uploader: String): Boolean =
            TrackMatcher.acceptsDuration(track.durationSeconds, seconds, track.artist, uploader) ||
                (relaxed && TrackMatcher.isOfficialUpload(track.artist, uploader) &&
                    TrackMatcher.acceptsBackupDuration(track.durationSeconds, seconds)) ||
                (loose && TrackMatcher.acceptsLooseDuration(track.durationSeconds, seconds))

        val title = TrackMatcher.canonicalTitle(track.title)
        val primaryArtist = TrackMatcher.primaryArtist(track.artist)
        val query = "$primaryArtist $title".trim()
        if (query.isBlank()) return null

        val tried = HashSet<String>()
        // Search with the primary credit. Verify the complete recording identity before playback.
        for (musicOnly in listOf(true, false)) {
            val items = extractorSemaphore.withPermit {
                networkResult { runInterruptible(Dispatchers.IO) { fetchItems(query, musicOnly) } }.orEmpty()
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
                resolveVideo(id) { candidate ->
                    TrackMatcher.isMatch(track.title, candidate.title, track.artist, candidate.artist) &&
                        fitsLength(candidate.durationSeconds, candidate.artist) && accept(candidate)
                }?.let { return it }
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
        val filter = if (musicOnly) MUSIC_FILTER else null
        return fetchSearchPage(query, filter).filterIsInstance<StreamInfoItem>().take(MAX_ITEMS)
    }

    private fun fetchSearchPage(query: String, filter: String?) =
        ServiceList.YouTube.getSearchExtractor(
            ServiceList.YouTube.searchQHFactory.fromQuery(query.trim(), listOfNotNull(filter), ""),
        ).run {
            fetchPage()
            initialPage.items
        }

    /** Only reads metadata. An upload thumbnail never becomes an artist photo. */
    internal suspend fun artistPortrait(artist: Artist, tracks: List<Track>): String? = coroutineScope {
        val anchors = tracks.filter { it.artistId == artist.id && (it.durationSeconds ?: 0) > 0 }
            .distinctBy { TrackMatcher.dedupeKey(it.title, "") }.take(3)
        if (anchors.isEmpty()) return@coroutineScope null
        val directory = async {
            fetchPortraitSearch(artist.name, YoutubeSearchQueryHandlerFactory.MUSIC_ARTISTS)
                .filterIsInstance<ChannelInfoItem>()
                .filter { TrackMatcher.isOfficialUpload(artist.name, it.name) }
                .mapNotNull { item -> portraitChannelId(item.url)?.let { it to item } }.toMap()
        }
        val verifiedUploads = anchors.map { track ->
            async {
                val title = TrackMatcher.canonicalTitle(track.title)
                fetchPortraitSearch("${artist.name} $title", null).filterIsInstance<StreamInfoItem>()
                    .filter { item ->
                        item.duration > 0 && TrackMatcher.isOfficialUpload(artist.name, item.uploaderName.orEmpty()) &&
                            TrackMatcher.isMatch(track.title, item.name.orEmpty(), artist.name, item.uploaderName.orEmpty()) &&
                            TrackMatcher.acceptsDuration(track.durationSeconds, item.duration.toInt(), artist.name, item.uploaderName.orEmpty())
                    }
                    .mapNotNull { item -> portraitChannelId(item.uploaderUrl)?.let { it to item } }
                    .associate { it }
            }
        }.awaitAll().flatMap { it.entries }.groupBy({ it.key }, { it.value })
        val musicProfiles = directory.await()
        val ranked = verifiedUploads.entries.sortedByDescending { it.value.size }
        val match = ranked.firstOrNull() ?: return@coroutineScope null
        if (ranked.getOrNull(1)?.value?.size == match.value.size) return@coroutineScope null
        val profile = musicProfiles[match.key]
        val official = match.value.any { it.isUploaderVerified }
        if (match.value.size < 2 && (profile == null || !(official || profile.isVerified))) {
            return@coroutineScope null
        }
        profile?.thumbnails?.maxByOrNull { it.height }?.url?.let { return@coroutineScope it }

        extractorSemaphore.withPermit {
            runInterruptible(Dispatchers.IO) {
                val channel = ServiceList.YouTube.getChannelExtractor("https://www.youtube.com/channel/${match.key}")
                channel.fetchPage()
                val channelName = channel.name
                if (!TrackMatcher.isOfficialUpload(artist.name, channelName) || channelName.endsWith(" - Topic", true)) {
                    null
                } else {
                    channel.avatars.maxByOrNull { it.height }?.url
                }
            }
        }
    }

    private suspend fun fetchPortraitSearch(query: String, filter: String?) =
        networkResult {
            extractorSemaphore.withPermit {
                runInterruptible(Dispatchers.IO) { fetchSearchPage(query, filter) }
            }
        }.orEmpty()

    private fun portraitChannelId(url: String?): String? {
        val parsed = url?.toHttpUrlOrNull() ?: return null
        if (parsed.host != "youtube.com" && !parsed.host.endsWith(".youtube.com")) return null
        val parts = parsed.pathSegments
        return parts.getOrNull(1)?.takeIf { parts.firstOrNull() == "channel" && it.matches(CHANNEL_ID) }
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

    private fun StreamInfoItem.videoId(): String? = url?.let(YouTubeLink::parse)?.videoId

    /**
     * Prefers progressive `audio/mp4` (plays everywhere in ExoPlayer), then MP3, then WebM/Opus.
     */
    private fun progressiveUrls(info: StreamInfo, preferLowBitrate: Boolean): List<String> {
        val preference = if (preferLowBitrate) {
            compareBy<AudioStream>({ it.averageBitrate.takeIf { bitrate -> bitrate > 0 } ?: Int.MAX_VALUE }, { it.rankByMime() })
        } else {
            compareBy<AudioStream>({ it.rankByMime() }, { -it.averageBitrate })
        }
        val audio = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedWith(preference)
            .mapNotNull { it.content?.takeIf(::isHttpUrl) }
        // Some uploads only expose a progressive file carrying both picture and sound.
        val muxed = info.videoStreams
            .filter { !it.isVideoOnly() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .sortedBy { it.height }
            .mapNotNull { it.content?.takeIf(::isHttpUrl) }
        return (audio.take(MAX_AUDIO_VARIANTS) + muxed.take(1)).distinct()
    }

    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("https://") || value.startsWith("http://")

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
        const val PLAYLIST_TIMEOUT_MS = 120_000L
        const val MAX_PLAYLIST_PAGES = 100
        const val LANGUAGE_CODE = "es"
        const val COUNTRY_CODE = "ES"
        val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")
        const val TAG = "BeatlyNewPipe"
        const val MAX_AUDIO_VARIANTS = 5
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    }
}
