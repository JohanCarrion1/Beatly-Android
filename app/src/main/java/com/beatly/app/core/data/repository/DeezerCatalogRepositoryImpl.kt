package com.beatly.app.core.data.repository

import com.beatly.app.core.data.remote.api.DeezerApi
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

/**
 * Deezer-backed catalog browsing (artists, albums, playlists). Deezer's public API needs no key and
 * returns clean high-resolution artwork, which makes it the best metadata source for the
 * Spotify-style browsing screens. Playable audio is still resolved later via [MusicRepository].
 */
class DeezerCatalogRepositoryImpl(
    private val api: DeezerApi,
) : CatalogRepository {

    override suspend fun searchArtists(query: String, page: Int): List<Artist> =
        runCatching {
            api.searchArtists(query.trim(), PAGE_SIZE, offset(page)).data.mapNotNull { it.toArtist() }
        }.getOrDefault(emptyList())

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
        runCatching { api.artist(artistId).toArtist() }.getOrNull()

    override suspend fun artistTopTracks(artistId: String): List<Track> =
        runCatching {
            api.artistTop(artistId, TOP_TRACKS_LIMIT).data.mapNotNull { it.toTrack() }
        }.getOrDefault(emptyList())

    override suspend fun artistAlbums(artistId: String): List<Album> =
        runCatching {
            buildList {
                var page = 0
                var total: Int? = null
                do {
                    val response = runCatching { api.artistAlbums(artistId, ALBUMS_PAGE_SIZE, page * ALBUMS_PAGE_SIZE) }
                        .getOrNull() ?: break
                    if (total == null) total = response.total
                    addAll(response.data.mapNotNull { it.toAlbum()?.copy(artistId = artistId) })
                    page += 1
                } while (response.data.isNotEmpty() && page < ALBUMS_MAX_PAGES &&
                    (total == null || size < total!!))
            }.distinctBy { it.id }
        }.getOrDefault(emptyList())

    override suspend fun artistRelated(artistId: String): List<Artist> =
        runCatching {
            api.artistRelated(artistId, RELATED_LIMIT).data.mapNotNull { it.toArtist() }
        }.getOrDefault(emptyList())

    override suspend fun artistSongs(artistId: String): List<Track> {
        // TODAS las canciones: el "top" de Deezer solo trae ~20 y los artistas chicos ni
        // siquiera lo tienen, así que la lista SIEMPRE se arma con el top + TODOS sus
        // lanzamientos propios (álbumes y singles), deduplicada y ordenada por popularidad.
        val top = artistTopTracks(artistId)
        val releases = artistAlbums(artistId)
            .filter { it.artistId == artistId }


        val fromAlbums = coroutineScope {
            val semaphore = Semaphore(ALBUM_FETCH_CONCURRENCY)
            releases.map { album ->
                async {
                    semaphore.withPermit {
                        trackPages { index -> api.albumTracks(album.id, TRACKS_LIMIT, index).data }
                            .filter { it.artist?.id?.toString() == artistId }
                            .mapNotNull {
                                it.toTrack()?.copy(artworkUrl = album.coverUrl, album = album.title, albumId = album.id)
                            }
                    }
                }
            }.awaitAll()
        }.flatten()

        // Dedupe por TÍTULO normalizado (todas son del mismo artista): la misma canción suele
        // repetirse en varios álbumes/compilados con el artista escrito distinto.
        val searched = artist(artistId)?.let { songsByName(it) }.orEmpty()
        return (top + fromAlbums + searched)
            .distinctBy { TrackMatcher.dedupeKey(it.title, "") }
            .distinctBy { it.id }
            .sortedByDescending { it.popularity ?: 0L }
    }

    /**
     * What the search screen finds by name. Many artists have songs filed under a second profile or
     * credited as a collaboration, so the profile cannot rely on the artist id alone.
     */
    private suspend fun songsByName(artist: Artist): List<Track> {
        val plain = artist.name.replace("\"", "")
        val exact = trackPages { index -> api.search("artist:\"$plain\"", TRACKS_LIMIT, index).data }
        val free = trackPages(NAME_SEARCH_PAGES) { index -> api.search(plain, TRACKS_LIMIT, index).data }
        return ArtistFilter.songsOf(artist, (exact + free).mapNotNull { it.toTrack() })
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
            val rows = runCatching { fetch(page * TRACKS_LIMIT) }.getOrNull() ?: break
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
    }
}
