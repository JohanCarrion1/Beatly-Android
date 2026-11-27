package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Persistence for the on-device taste profile. */
interface TasteStore {
    val profile: Flow<TasteProfile>
    suspend fun update(change: (TasteProfile) -> TasteProfile)
}

/**
 * Spotify-style "radio": gathers songs similar to what is playing (artist radio, related artists,
 * the chart of the same genre, the listener's favourites) and lets [RadioRanker] pick the best.
 */
class RecommendationEngine(
    private val catalog: CatalogRepository,
    private val taste: TasteStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
) {
    private val seedCache = ConcurrentHashMap<String, Track>()
    private val genreCache = ConcurrentHashMap<String, List<Genre>>()
    private val artistIds = ConcurrentHashMap<String, String>()
    private val writeLock = Mutex()
    private val requests = Semaphore(MAX_PARALLEL_REQUESTS)

    /** Stores how much of [track] was listened to. */
    suspend fun recordPlay(track: Track, listened: Double) {
        val genres = genresOf(identify(track))
        writeLock.withLock {
            taste.update { it.record(track, genres, listened, clock()) }
        }
    }

    /** Genre the listener has been enjoying the most, if any. */
    suspend fun favouriteGenre(): Genre? =
        taste.profile.first().topGenres(clock(), 1).firstOrNull()?.takeIf { it.name.isNotBlank() }

    /**
     * Songs to play after [seeds] (most recent last). [exclude] holds what is already queued or
     * was heard recently.
     */
    suspend fun recommend(seeds: List<Track>, exclude: List<Track>, count: Int = DEFAULT_COUNT): List<Track> {
        val recent = seeds.takeLast(MAX_SEEDS)
        val current = recent.lastOrNull() ?: return emptyList()
        val now = clock()
        val profile = taste.profile.first()

        val identified = parallel(recent) { identify(it) }
        val seed = identified.last()
        // The current song defines the genre; older seeds only help when it has none.
        val seedGenres = genresOf(seed)
            .ifEmpty { identified.dropLast(1).reversed().firstNotNullOfOrNull { genresOf(it).ifEmpty { null } }.orEmpty() }
        val genreIds = seedGenres.map { it.id }.toSet()
        val artistId = seed.artistId ?: artistIdFor(seed.artist)

        val candidates = coroutineScope {
            val radio = async {
                artistId?.let { id -> limited { catalog.artistRadio(id) } }.orEmpty().asCandidates(Pool.RADIO)
            }
            val related = async {
                if (artistId == null) emptyList<Candidate>() else {
                    val artists = limited { catalog.artistRelated(artistId) }.shuffled(random).take(RELATED_ARTISTS)
                    parallel(artists) { limited { catalog.artistTopTracks(it.id) }.take(8).asCandidates(Pool.RELATED) }
                        .flatten()
                }
            }
            val sameArtist = async {
                artistId?.let { id -> limited { catalog.artistTopTracks(id) } }.orEmpty().take(10)
                    .asCandidates(Pool.SAME_ARTIST)
            }
            val chart = async {
                parallel(seedGenres.take(2)) { genre ->
                    limited { catalog.genreChart(genre.id) }.asCandidates(Pool.GENRE, setOf(genre.id))
                }.flatten()
            }
            val favourites = async {
                val names = profile.topArtists(now, FAVOURITE_ARTISTS)
                parallel(names) { name ->
                    val id = artistIdFor(name) ?: return@parallel emptyList<Candidate>()
                    limited { catalog.artistTopTracks(id) }.take(6).asCandidates(Pool.TASTE)
                }.flatten()
            }
            radio.await() + related.await() + sameArtist.await() + chart.await() + favourites.await()
        }

        val blocked = (exclude + seeds).map { TasteProfile.songKey(it) }.toSet()
        val fresh = candidates.filter { TasteProfile.songKey(it.track) !in blocked }
        val tagged = tagGenres(fresh, genreIds, now, profile)

        return RadioRanker.rank(
            candidates = tagged,
            seedGenres = genreIds,
            previousArtist = current.artist,
            profile = profile,
            exclude = blocked,
            count = count,
            now = now,
            jitter = { random.nextDouble() * JITTER },
        )
    }

    /** Looks up genres for the most promising candidates only, to respect the API quota. */
    private suspend fun tagGenres(
        candidates: List<Candidate>,
        seedGenres: Set<Long>,
        now: Long,
        profile: TasteProfile,
    ): List<Candidate> {
        if (seedGenres.isEmpty()) return candidates
        val wanted = candidates.asSequence()
            .filter { it.genres.isEmpty() }
            .sortedByDescending { RadioRanker.score(it, seedGenres, profile, now) }
            .mapNotNull { it.track.albumId }
            .distinct()
            .take(MAX_GENRE_LOOKUPS)
            .toList()
        parallel(wanted) { albumGenres(it) }
        return candidates.map { candidate ->
            if (candidate.genres.isNotEmpty()) candidate else candidate.copy(
                genres = candidate.track.albumId?.let { genreCache[it] }.orEmpty().map { it.id }.toSet(),
            )
        }
    }

    /** Adds catalogue ids to songs that came from other sources. */
    private suspend fun identify(track: Track): Track {
        if (track.artistId != null && track.albumId != null) return track
        seedCache[track.id]?.let { return it }
        val match = if (track.id.startsWith("deezer:")) {
            limited { catalog.track(track.id.removePrefix("deezer:")) }
        } else {
            val query = track.artist + " " + TrackMatcher.canonicalTitle(track.title)
            limited { catalog.searchTracks(query) }.firstOrNull {
                TrackMatcher.isMatch(it.title, track.title, it.artist, track.artist)
            }
        }
        if (match == null) return track
        return track.copy(artistId = match.artistId, albumId = match.albumId).also { seedCache[track.id] = it }
    }

    private suspend fun genresOf(track: Track): List<Genre> =
        track.albumId?.let { albumGenres(it) }.orEmpty()

    private suspend fun albumGenres(albumId: String): List<Genre> {
        genreCache[albumId]?.let { return it }
        val genres = limited { catalog.albumGenres(albumId) } ?: return emptyList()
        genreCache[albumId] = genres
        return genres
    }

    private suspend fun artistIdFor(name: String): String? {
        val key = ArtistFilter.key(name.removeSuffix(" - Topic"))
        if (key.isEmpty()) return null
        artistIds[key]?.let { return it }
        val id = limited { catalog.searchArtists(name.removeSuffix(" - Topic")) }
            .filter { ArtistFilter.key(it.name) == key }
            .maxByOrNull { it.fanCount }?.id ?: return null
        artistIds[key] = id
        return id
    }

    private fun List<Track>.asCandidates(pool: Pool, genres: Set<Long> = emptySet()): List<Candidate> =
        mapIndexed { index, track -> Candidate(track, pool, index, genres) }

    private suspend fun <T> limited(block: suspend () -> T): T = requests.withPermit { block() }

    private suspend fun <T, R> parallel(items: List<T>, block: suspend (T) -> R): List<R> =
        coroutineScope { items.map { async { block(it) } }.awaitAll() }

    private companion object {
        const val DEFAULT_COUNT = 15
        const val MAX_SEEDS = 3
        const val RELATED_ARTISTS = 5
        const val FAVOURITE_ARTISTS = 2
        const val MAX_GENRE_LOOKUPS = 40
        const val MAX_PARALLEL_REQUESTS = 5
        const val JITTER = 0.8
    }
}
