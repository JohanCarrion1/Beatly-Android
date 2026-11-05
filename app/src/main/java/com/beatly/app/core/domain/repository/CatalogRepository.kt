package com.beatly.app.core.domain.repository

import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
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

    suspend fun artist(artistId: String): Artist?
    suspend fun artistTopTracks(artistId: String): List<Track>
    suspend fun artistAlbums(artistId: String): List<Album>
    suspend fun artistRelated(artistId: String): List<Artist>

    suspend fun album(albumId: String): Album?
    suspend fun albumTracks(albumId: String): List<Track>

    suspend fun playlist(playlistId: String): CatalogPlaylist?
    suspend fun playlistTracks(playlistId: String): List<Track>
}
