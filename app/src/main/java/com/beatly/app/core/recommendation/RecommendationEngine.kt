package com.beatly.app.core.recommendation

import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/** Persistence for the on-device taste profile. */
interface TasteStore {
    val profile: Flow<TasteProfile>
    suspend fun update(change: (TasteProfile) -> TasteProfile)
}

/**
 * Combines recording-level radio with related artists (two steps deep, see [ArtistGraph])
 * and catalogue artist radio. [RadioRanker] applies local taste, exclusions and diversity.
 */
class RecommendationEngine(
    private val catalog: CatalogRepository,
    private val taste: TasteStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
    private val songRadio: SongRadioSource = SongRadioSource { _, _ -> emptyList() },
) {
    private val seedCache = ConcurrentHashMap<String, Track>()
    private val genreCache = ConcurrentHashMap<String, List<Genre>>()
    private val artistIds = ConcurrentHashMap<String, String>()
    private val relatedCache = ConcurrentHashMap<String, List<Artist>>()
    private val topCache = ConcurrentHashMap<String, List<Track>>()
    private val writeLock = Mutex()
    private val requests = Semaphore(MAX_PARALLEL_REQUESTS)

    /** One thing being listened to: the song, its catalogue artist and who sounds like it. */
    private data class Station(
        val track: Track,
        /** Performer as the catalogue calls it, not as a video channel does. */
        val performer: String,
        val artistId: String?,
        val related: List<Artist>,
        val weight: Double,
    )

    /** Stores how much of [track] was listened to. */
    suspend fun recordPlay(track: Track, listened: Double) {
        val known = identify(track)
        val genres = genresOf(known)
        val heard = track.copy(artist = performer(known))
        writeLock.withLock {
            taste.update { it.record(heard, genres, listened, clock()) }
        }
    }

    /** Genre the listener has been enjoying the most, if any. */
    suspend fun favouriteGenre(): Genre? =
        taste.profile.first().topGenres(clock(), 1).firstOrNull()?.takeIf { it.name.isNotBlank() }

    /**
     * Songs to play after [seeds] (most recent last). [anchor] is the song the listener chose to
     * start this session; keeping it in mind stops the radio from drifting away. [exclude] holds
     * what is already queued or was heard recently.
     */
    suspend fun recommend(
        seeds: List<Track>,
        exclude: List<Track>,
        count: Int = DEFAULT_COUNT,
        anchor: Track? = null,
        fast: Boolean = false,
    ): List<Track> {
        val current = seeds.lastOrNull() ?: return emptyList()
        val now = clock()
        val profile = taste.profile.first()

        val stations = coroutineScope {
            val playing = async { station(current, 1.0) }
            val chosen = anchor
                ?.takeIf { ArtistFilter.key(it.artist) != ArtistFilter.key(current.artist) }
                ?.let { async { station(it, ANCHOR_WEIGHT) } }
            listOfNotNull(playing.await(), chosen?.await())
        }
        val seed = stations.first()
        val seedGenres = genresOf(seed.track)
        val genreIds = seedGenres.map { it.id }.toSet()

        val direct = stations.mapNotNull { station ->
            val id = station.artistId ?: return@mapNotNull null
            Neighbourhood(id, station.weight, station.related.map { it.id })
        }
        val firstStep = ArtistGraph.similarities(direct, emptyList())
        val stationIds = direct.map { it.artistId }.toSet()
        val closest = firstStep.entries.filter { it.key !in stationIds }
            .sortedByDescending { it.value }.take(SECOND_STEP_ARTISTS)
        // A "fast" batch skips the second step and the genre lookups: the first songs of a new
        // radio must be on the queue within a second or two, the full batch follows later.
        val indirect = parallel(if (fast) emptyList() else closest) { entry ->
            Neighbourhood(entry.key, 1.0, related(entry.key).map { it.id })
        }
        val similarity = ArtistGraph.similarities(direct, indirect)

        // The closest artists always, plus a few further ones so every batch is not the same.
        val ranked = similarity.entries.filter { it.key !in stationIds }.sortedByDescending { it.value }
        val neighbours = ranked.take(CLOSE_ARTISTS) +
            ranked.drop(CLOSE_ARTISTS).take(WIDER_POOL).shuffled(random).take(EXTRA_ARTISTS)

        val candidates = coroutineScope {
            val songSuggestions = async {
                (if (fast) emptyList() else withTimeoutOrNull(12_000L) {
                    networkResult { songRadio.recommendations(current, (exclude + seeds).map { it.id }.toSet()) }
                }.orEmpty()).mapIndexed { index, track ->
                    Candidate(track, Pool.SONG_RADIO, index, similarity = 0.8)
                }
            }

            val radio = async {
                parallel(stations.filter { it.artistId != null }) { station ->
                    limited { catalog.artistRadio(station.artistId!!) }.mapIndexed { index, track ->
                        val alike = similarity[track.artistId] ?: RADIO_SIMILARITY
                        Candidate(track, Pool.RADIO, index, similarity = alike * station.weight)
                    }
                }.flatten()
            }
            val similar = async {
                parallel(neighbours) { (id, alike) ->
                    top(id).take(HITS_PER_ARTIST).mapIndexed { index, track ->
                        Candidate(track, Pool.SIMILAR, index, similarity = alike)
                    }
                }.flatten()
            }
            val sameArtist = async {
                seed.artistId?.let { top(it) }.orEmpty().take(HITS_PER_ARTIST)
                    .mapIndexed { index, track -> Candidate(track, Pool.SAME_ARTIST, index, similarity = 1.0) }
            }
            merge(songSuggestions.await() + radio.await() + similar.await() + sameArtist.await())
        }.toMutableList()

        // Nobody is known to sound alike: the chart of the same genre is the closest thing left.
        if (candidates.none { it.pool != Pool.SAME_ARTIST }) {
            candidates += parallel(seedGenres.take(2)) { genre ->
                limited { catalog.genreChart(genre.id) }.mapIndexed { index, track ->
                    Candidate(track, Pool.GENRE, index, setOf(genre.id))
                }
            }.flatten()
        }

        val listened = seeds + listOfNotNull(anchor) +
            stations.map { it.track.copy(artist = it.performer) }
        val blocked = (exclude + listened).map { TasteProfile.songKey(it) }.toSet()
        val fresh = candidates.filter { TasteProfile.songKey(it.track) !in blocked }
        val tagged = if (fast) fresh else tagGenres(fresh, genreIds, now, profile)

        return RadioRanker.rank(
            candidates = tagged,
            seedGenres = genreIds,
            previousArtist = seed.performer,
            profile = profile,
            exclude = blocked,
            count = count,
            now = now,
            recentArtists = seeds.map { performer(seedCache[it.id] ?: it) },
            stationArtists = stations.map { it.performer }.toSet(),
            jitter = { random.nextDouble() * JITTER },
        )
    }

    private suspend fun station(track: Track, weight: Double): Station {
        val known = identify(track)
        val names = ArtistFilter.possibleNames(known)
        var artistId = known.artistId
        var related = artistId?.let { related(it) }.orEmpty()
        var performer = performer(known)
        // Unknown artist, or a secondary profile nobody is linked to: look the name up.
        if (related.isEmpty()) {
            for (name in names) {
                val other = artistIdFor(name) ?: continue
                val found = related(other)
                if (artistId == null || found.isNotEmpty()) {
                    artistId = other
                    related = found
                    performer = name
                }
                break
            }
        }
        return Station(known, performer, artistId, related, weight)
    }

    private fun performer(track: Track): String =
        if (track.artistId != null) track.artist
        else ArtistFilter.possibleNames(track).firstOrNull() ?: track.artist

    /** The same song from several sources counts once, keeping its best evidence. */
    private fun merge(candidates: List<Candidate>): List<Candidate> = candidates
        .groupBy { TasteProfile.songKey(it.track) }
        .values.map { same ->
            val best = same.maxBy { it.pool.weight }
            best.copy(
                similarity = same.maxOf { it.similarity },
                position = same.minOf { it.position },
                confirmed = same.map { it.pool }.distinct().size > 1,
            )
        }

    /** Looks up genres only where they decide something, to respect the API quota. */
    private suspend fun tagGenres(
        candidates: List<Candidate>,
        seedGenres: Set<Long>,
        now: Long,
        profile: TasteProfile,
    ): List<Candidate> {
        if (seedGenres.isEmpty()) return candidates
        val wanted = candidates.asSequence()
            .filter { it.genres.isEmpty() && it.similarity < RadioRanker.CLOSE }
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
        return track.copy(artist = match.artist, artistId = match.artistId, albumId = match.albumId)
            .also { seedCache[track.id] = it }
    }

    private suspend fun genresOf(track: Track): List<Genre> =
        track.albumId?.let { albumGenres(it) }.orEmpty()

    private suspend fun albumGenres(albumId: String): List<Genre> {
        genreCache[albumId]?.let { return it }
        val genres = limited { catalog.albumGenres(albumId) } ?: return emptyList()
        genreCache[albumId] = genres
        return genres
    }

    private suspend fun related(artistId: String): List<Artist> =
        relatedCache[artistId] ?: limited { catalog.artistRelated(artistId) }
            .also { if (it.isNotEmpty()) relatedCache[artistId] = it }

    private suspend fun top(artistId: String): List<Track> =
        topCache[artistId] ?: limited { catalog.artistTopTracks(artistId) }
            .also { if (it.isNotEmpty()) topCache[artistId] = it }

    private suspend fun artistIdFor(name: String): String? {
        val key = ArtistFilter.key(name)
        if (key.isEmpty()) return null
        artistIds[key]?.let { return it }
        val id = limited { catalog.searchArtists(name) }
            .filter { ArtistFilter.key(it.name) == key }
            .maxByOrNull { it.fanCount }?.id ?: return null
        artistIds[key] = id
        return id
    }

    private suspend fun <T> limited(block: suspend () -> T): T = requests.withPermit { block() }

    private suspend fun <T, R> parallel(items: List<T>, block: suspend (T) -> R): List<R> =
        coroutineScope { items.map { async { block(it) } }.awaitAll() }

    private companion object {
        const val DEFAULT_COUNT = 15
        const val ANCHOR_WEIGHT = 0.7
        const val SECOND_STEP_ARTISTS = 4
        const val CLOSE_ARTISTS = 8
        const val WIDER_POOL = 12
        const val EXTRA_ARTISTS = 3
        const val HITS_PER_ARTIST = 8
        const val RADIO_SIMILARITY = 0.35
        const val MAX_GENRE_LOOKUPS = 15
        const val MAX_PARALLEL_REQUESTS = 5
        const val JITTER = 0.8
    }
}
