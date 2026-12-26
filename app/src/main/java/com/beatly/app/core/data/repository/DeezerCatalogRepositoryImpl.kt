package com.beatly.app.core.data.repository

import com.beatly.app.core.data.remote.api.AppleMusicMetadataApi
import com.beatly.app.core.data.remote.api.DeezerApi
import com.beatly.app.core.data.remote.api.AppleRecording
import com.beatly.app.core.data.remote.dto.DeezerAlbumFullDto
import com.beatly.app.core.data.remote.dto.DeezerArtistFullDto
import com.beatly.app.core.data.remote.dto.DeezerPlaylistDto
import com.beatly.app.core.data.remote.dto.DeezerTrackDto
import com.beatly.app.core.data.remote.dto.DeezerTrackListResponse
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/**
 * Deezer-backed catalog browsing (artists, albums, playlists). Deezer's public API needs no key and
 * returns clean high-resolution artwork, which makes it the best metadata source for the
 * Spotify-style browsing screens. Playable audio is still resolved later via [MusicRepository].
 */
internal class DeezerCatalogRepositoryImpl(
    private val api: DeezerApi,
    private val apple: AppleMusicMetadataApi? = null,
    channelPortrait: suspend (Artist, List<Track>) -> String? = { _, _ -> null },
) : CatalogRepository {
    private val portraits = ArtistPortraits(channelPortrait)
    private val appleRecordings = LinkedHashMap<String, Pair<Long, List<AppleRecording>>>()
    private val albumRequests = Semaphore(ALBUM_FETCH_CONCURRENCY)


    override suspend fun searchArtists(query: String, page: Int): List<Artist> =
        networkResult {
            api.searchArtists(query.trim(), PAGE_SIZE, offset(page)).data.mapNotNull { it.toArtist() }
        }.orEmpty()

    override suspend fun searchAlbums(query: String, page: Int): List<Album> =
        runCatching {
            api.searchAlbums(query.trim(), PAGE_SIZE, offset(page)).data.mapNotNull { it.toAlbum() }
        }.getOrDefault(emptyList())

    override suspend fun searchPlaylists(query: String, page: Int): List<CatalogPlaylist> =
        runCatching {
            api.searchPlaylists(query.trim(), PAGE_SIZE, offset(page)).data.mapNotNull { it.toPlaylist() }
        }.getOrDefault(emptyList())

    override suspend fun searchTracks(query: String, page: Int): List<Track> = coroutineScope {
        val text = query.trim()
        // The free-text search buries exact titles and small songs; the "track:" search is precise.
        val plain = async {
            runCatching { api.search(text, TRACK_SEARCH_SIZE, trackOffset(page)).data }.getOrDefault(emptyList())
        }
        val exact = async {
            if (page > 1 || text.contains('"')) emptyList()
            else runCatching { api.search("track:\"$text\"", PAGE_SIZE, null).data }.getOrDefault(emptyList())
        }
        val byId = LinkedHashMap<Long, DeezerTrackDto>()
        (exact.await() + plain.await()).forEach { row -> row.id?.let { byId.putIfAbsent(it, row) } }
        byId.values.mapNotNull { it.toTrack() }
    }

    private fun trackOffset(page: Int): Int? = (((page.coerceAtLeast(1)) - 1) * TRACK_SEARCH_SIZE).takeIf { it > 0 }

    override suspend fun artist(artistId: String): Artist? =
        networkResult { api.artist(artistId).toArtist()?.takeIf { it.id == artistId } }

    override suspend fun artistTopTracks(artistId: String): List<Track> =
        networkResult {
            api.artistTop(artistId, TOP_TRACKS_LIMIT).data.mapNotNull { it.toTrack() }
                .filter { ArtistFilter.hasCatalogCredit(it, artistId) }
        }.orEmpty()

    override suspend fun artistHighlights(artist: Artist): List<Track> {
        val top = artistTopTracks(artist.id)
        val identity = recordingIdentity(artist, top)
        return top.filterNot { identity?.conflictsWith(it) == true }
            .distinctBy { TrackMatcher.dedupeKey(it.title, "") }
    }

    override suspend fun artistPortrait(artist: Artist): String? = portraits.resolve(
        artist,
        popular = { artistHighlights(artist) },
        releases = {
            networkResult {
                api.artistAlbums(artist.id, ALBUMS_PAGE_SIZE).data.mapNotNull { it.toAlbum() }
            }.orEmpty()
        },
    )

    override suspend fun artistAlbums(artistId: String): List<Album> =
        networkResult {
            buildList {
                var page = 0
                var total: Int? = null
                do {
                    val response = networkResult { api.artistAlbums(artistId, ALBUMS_PAGE_SIZE, page * ALBUMS_PAGE_SIZE) }
                        ?: break
                    if (total == null) total = response.total
                    addAll(response.data.mapNotNull { dto ->
                        dto.toAlbum()?.takeIf { it.artistId == null || it.artistId == artistId }?.copy(artistId = artistId)
                    })
                    page += 1
                } while (response.data.isNotEmpty() && page < ALBUMS_MAX_PAGES &&
                    (total == null || size < total!!))
            }.distinctBy { it.id }
        }.orEmpty()

    override suspend fun artistRelated(artistId: String): List<Artist> =
        runCatching {
            api.artistRelated(artistId, RELATED_LIMIT).data.mapNotNull { it.toArtist() }
        }.getOrDefault(emptyList())

    override suspend fun artistSongs(artistId: String): List<Track> = coroutineScope {
        val profile = async { artist(artistId) }
        val top = async { artistTopTracks(artistId) }
        val fromReleases = async { artistAlbums(artistId).map { release ->
            async {
                albumRequests.withPermit {
                    trackPages { index -> api.albumTracks(release.id, TRACKS_LIMIT, index).data }
                        .mapNotNull { row -> row.toTrack() }
                        .filter { ArtistFilter.hasCatalogCredit(it, artistId) }
                        .map { track ->
                            track.copy(
                                artworkUrl = release.coverUrl ?: track.artworkUrl,
                                album = release.title,
                                albumId = release.id,
                            )
                        }
                }
            }
        }.awaitAll().flatten() }

        val artist = profile.await()
        val popular = top.await()
        val supplemented = async { artist?.let { songsByName(it) }.orEmpty() }
        val releases = fromReleases.await()
        val reference = popular + releases
        val identity = artist?.let { recordingIdentity(it, reference.take(60)) }

        (popular + (releases + supplemented.await()).sortedByDescending { it.popularity ?: 0L })
            .filterNot { identity?.conflictsWith(it) == true }
            .distinctBy { TrackMatcher.dedupeKey(it.title, "") }
            .distinctBy(Track::id)
    }

    /** A name search discovers candidates. A structured credit admits each one to the profile. */
    private suspend fun songsByName(artist: Artist): List<Track> = coroutineScope {
        val name = artist.name.replace("\"", "")
        val exact = async { trackPages(NAME_SEARCH_PAGES) { index -> api.search("artist:\"$name\"", TRACKS_LIMIT, index).data } }
        val plain = async { trackPages(NAME_SEARCH_PAGES) { index -> api.search(name, TRACKS_LIMIT, index).data } }
        val candidates = (exact.await() + plain.await()).mapNotNull { it.toTrack() }.distinctBy(Track::id)
        val credited = ArtistFilter.songsOf(artist, candidates)
        val possibleCollaborations = candidates.asSequence()
            .filter { !ArtistFilter.hasCatalogCredit(it, artist.id) && ArtistFilter.belongsTo(it, artist.name) }
            .filter { ArtistFilter.key(it.artist) != ArtistFilter.key(artist.name) }
            .take(COLLABORATION_LOOKUPS)
            .toList()
        val collaborations = possibleCollaborations.map { track ->
            async {
                albumRequests.withPermit {
                    val full = this@DeezerCatalogRepositoryImpl.track(track.id.removePrefix("deezer:"))
                    track.takeIf { full?.creditedArtistIds?.contains(artist.id) == true }
                        ?.copy(creditedArtistIds = full?.creditedArtistIds.orEmpty())
                }
            }
        }.awaitAll().filterNotNull()
        credited + collaborations
    }

    private suspend fun recordingIdentity(artist: Artist, reference: List<Track>): ArtistRecordingIdentity? {
        val api = apple ?: return null
        if (reference.count { it.artistId == artist.id } < 2) return null
        val key = ArtistFilter.key(artist.name)
        val cached = synchronized(appleRecordings) { appleRecordings[key] }
            ?.takeIf { it.first > System.currentTimeMillis() }
        val recordings = cached?.second ?: withTimeoutOrNull(4_000) {
            val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
            networkResult { api.searchArtistTracks(artist.name, country).results }.orEmpty()
        }.orEmpty().also { result ->
            if (result.isNotEmpty()) synchronized(appleRecordings) {
                appleRecordings.remove(key)
                appleRecordings[key] = (System.currentTimeMillis() + 3_600_000) to result
                if (appleRecordings.size > 80) appleRecordings.remove(appleRecordings.keys.first())
            }
        }
        return ArtistRecordingIdentity.match(artist, reference, recordings)
    }

    override suspend fun track(trackId: String): Track? =
        networkResult { api.track(trackId).toTrack() }

    override suspend fun artistRadio(artistId: String): List<Track> =
        networkResult { api.artistRadio(artistId, RADIO_LIMIT).data.mapNotNull { it.toTrack() } }.orEmpty()

    override suspend fun genreChart(genreId: Long): List<Track> =
        networkResult { api.chartTracks(genreId, RADIO_LIMIT).data.mapNotNull { it.toTrack() } }.orEmpty()

    override suspend fun albumGenres(albumId: String): List<Genre>? = networkResult {
        val dto = api.album(albumId)
        // A quota/error payload has no id: report it as unknown so it is not cached.
        if (dto.id == null) return@networkResult null
        val listed = dto.genres?.data.orEmpty().mapNotNull { genre ->
            val id = genre.id?.takeIf { it > 0 } ?: return@mapNotNull null
            Genre(id, genre.name.orEmpty())
        }
        listed.ifEmpty { listOfNotNull(dto.genreId?.takeIf { it > 0 }?.let { Genre(it, "") }) }
    }

    override suspend fun album(albumId: String): Album? =
        runCatching { api.album(albumId).toAlbum() }.getOrNull()

    override suspend fun albumTracks(albumId: String): List<Track> =
        trackPages { index -> api.albumTracks(albumId, TRACKS_LIMIT, index).data }.mapNotNull { it.toTrack() }

    private suspend fun trackPages(
        maxPages: Int = 100,
        fetch: suspend (Int) -> List<DeezerTrackDto>,
    ): List<DeezerTrackDto> {
        val result = LinkedHashMap<Long, DeezerTrackDto>()
        for (page in 0 until maxPages) {
            val rows = networkResult { fetch(page * TRACKS_LIMIT) } ?: break
            val before = result.size
            rows.forEach { row -> row.id?.let { result[it] = row } }
            if (rows.size < TRACKS_LIMIT || result.size == before) break
        }
        return result.values.toList()
    }

    override suspend fun playlist(playlistId: String): CatalogPlaylist? =
        runCatching { api.playlist(playlistId).toPlaylist() }.getOrNull()

    override suspend fun playlistTracks(playlistId: String): List<Track> =
        runCatching {
            api.playlistTracks(playlistId, TRACKS_LIMIT).data.mapNotNull { it.toTrack() }
        }.getOrDefault(emptyList())

    private fun offset(page: Int): Int? {
        val safePage = page.coerceAtLeast(1)
        return ((safePage - 1) * PAGE_SIZE).takeIf { it > 0 }
    }

    private fun DeezerArtistFullDto.toArtist(): Artist? {
        val artistId = id ?: return null
        return Artist(
            id = artistId.toString(),
            name = name?.takeIf { it.isNotBlank() } ?: "Artista",
            pictureUrl = pictureXl ?: pictureBig ?: pictureMedium ?: picture,
            fanCount = nbFan ?: 0L,
            albumCount = nbAlbum ?: 0,
        )
    }

    private fun DeezerAlbumFullDto.toAlbum(): Album? {
        val albumId = id ?: return null
        return Album(
            id = albumId.toString(),
            title = title?.takeIf { it.isNotBlank() } ?: "Álbum",
            artistId = artist?.id?.toString(),
            artistName = artist?.name,
            coverUrl = coverXl ?: coverBig,
            trackCount = nbTracks ?: 0,
            releaseDate = releaseDate,
        )
    }

    private fun DeezerPlaylistDto.toPlaylist(): CatalogPlaylist? {
        val playlistId = id ?: return null
        return CatalogPlaylist(
            id = playlistId.toString(),
            title = title?.takeIf { it.isNotBlank() } ?: "Playlist",
            coverUrl = pictureXl ?: pictureBig,
            trackCount = nbTracks ?: 0,
            ownerName = user?.name,
        )
    }

    private fun DeezerTrackDto.toTrack(): Track? {
        val trackId = id ?: return null
        return Track(
            id = "deezer:$trackId",
            title = title?.takeIf { it.isNotBlank() } ?: "Pista",
            artist = artist?.name.orEmpty(),
            audioUrl = preview?.takeIf { it.isNotBlank() }.orEmpty(),
            source = TrackSource.DEEZER,
            artworkUrl = album?.coverXl ?: album?.coverBig,
            durationSeconds = duration,
            album = album?.title,
            popularity = rank,
            previewOnly = true,
            artistId = artist?.id?.toString(),
            albumId = album?.id?.toString(),
            creditedArtistIds = contributors.orEmpty().mapNotNullTo(mutableSetOf()) { it.id?.toString() },
        )
    }

    private companion object {
        const val PAGE_SIZE = 25
        const val TRACK_SEARCH_SIZE = 50
        const val TOP_TRACKS_LIMIT = 20
        const val ALBUMS_PAGE_SIZE = 100
        const val ALBUMS_MAX_PAGES = 10
        const val RELATED_LIMIT = 20
        const val RADIO_LIMIT = 50
        const val TRACKS_LIMIT = 100
        const val ALBUM_FETCH_CONCURRENCY = 6
        const val NAME_SEARCH_PAGES = 3
        const val COLLABORATION_LOOKUPS = 16
    }
}
