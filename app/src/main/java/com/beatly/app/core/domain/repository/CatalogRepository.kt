package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.Genre
import com.beatly.app.core.domain.model.Track

/**
 * Read-only artist/album/playlist catalog backed by Deezer's public API. Kept separate from
 * [MusicRepository] (which aggregates playable audio sources) so browsing metadata never touches
 * the playback pipeline.
 */
interface CatalogRepository {
    suspend fun searchArtists(query: String, page: Int = 1): List<Artist>
    suspend fun searchAlbums(query: String, page: Int = 1): List<Album>
    suspend fun searchPlaylists(query: String, page: Int = 1): List<CatalogPlaylist>
    suspend fun searchTracks(query: String, page: Int = 1): List<Track>

    suspend fun artist(artistId: String): Artist?
    suspend fun artistTopTracks(artistId: String): List<Track>
    suspend fun artistHighlights(artist: Artist): List<Track> = artistTopTracks(artist.id)
    suspend fun artistPortrait(artist: Artist): String? = null
    suspend fun artistAlbums(artistId: String): List<Album>
    suspend fun artistRelated(artistId: String): List<Artist>

    /**
     * Every song of an artist: Deezer's "top" chart when it exists, and otherwise the tracks of
     * their own releases. Small artists usually have no top chart on Deezer, so this fallback is
     * what makes the artist page list all of their songs (Spotify-style).
     */
    suspend fun artistSongs(artistId: String): List<Track>

    /** Recommendation signals. */
    suspend fun track(trackId: String): Track?
    suspend fun artistRadio(artistId: String): List<Track>
    suspend fun genreChart(genreId: Long): List<Track>

    /** Genres of an album; null when the lookup failed (so it can be retried later). */
    suspend fun albumGenres(albumId: String): List<Genre>?

    suspend fun album(albumId: String): Album?
    suspend fun albumTracks(albumId: String): List<Track>

    suspend fun playlist(playlistId: String): CatalogPlaylist?
    suspend fun playlistTracks(playlistId: String): List<Track>
}
