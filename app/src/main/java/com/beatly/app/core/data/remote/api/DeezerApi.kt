package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.DeezerAlbumFullDto
import com.beatly.app.core.data.remote.dto.DeezerAlbumListResponse
import com.beatly.app.core.data.remote.dto.DeezerArtistFullDto
import com.beatly.app.core.data.remote.dto.DeezerArtistListResponse
import com.beatly.app.core.data.remote.dto.DeezerPlaylistDto
import com.beatly.app.core.data.remote.dto.DeezerPlaylistListResponse
import com.beatly.app.core.data.remote.dto.DeezerSearchResponse
import com.beatly.app.core.data.remote.dto.DeezerTrackDto
import com.beatly.app.core.data.remote.dto.DeezerTrackListResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface DeezerApi {

    @GET("search")
    suspend fun search(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int?,
    ): DeezerSearchResponse

    @GET("search/artist")
    suspend fun searchArtists(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int?,
    ): DeezerArtistListResponse

    @GET("search/album")
    suspend fun searchAlbums(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int?,
    ): DeezerAlbumListResponse

    @GET("search/playlist")
    suspend fun searchPlaylists(
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int?,
    ): DeezerPlaylistListResponse

    @GET("artist/{id}")
    suspend fun artist(@Path("id") id: String): DeezerArtistFullDto

    @GET("artist/{id}/top")
    suspend fun artistTop(
        @Path("id") id: String,
        @Query("limit") limit: Int,
    ): DeezerTrackListResponse

    @GET("artist/{id}/albums")
    suspend fun artistAlbums(
        @Path("id") id: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int? = null,
    ): DeezerAlbumListResponse

    @GET("artist/{id}/related")
    suspend fun artistRelated(
        @Path("id") id: String,
        @Query("limit") limit: Int,
    ): DeezerArtistListResponse

    @GET("track/{id}")
    suspend fun track(@Path("id") id: String): DeezerTrackDto

    @GET("artist/{id}/radio")
    suspend fun artistRadio(
        @Path("id") id: String,
        @Query("limit") limit: Int,
    ): DeezerTrackListResponse

    @GET("chart/{genre}/tracks")
    suspend fun chartTracks(
        @Path("genre") genreId: Long,
        @Query("limit") limit: Int,
    ): DeezerTrackListResponse

    @GET("album/{id}")
    suspend fun album(@Path("id") id: String): DeezerAlbumFullDto

    @GET("album/{id}/tracks")
    suspend fun albumTracks(
        @Path("id") id: String,
        @Query("limit") limit: Int,
        @Query("index") index: Int? = null,
    ): DeezerTrackListResponse

    @GET("playlist/{id}")
    suspend fun playlist(@Path("id") id: String): DeezerPlaylistDto

    @GET("playlist/{id}/tracks")
    suspend fun playlistTracks(
        @Path("id") id: String,
        @Query("limit") limit: Int,
    ): DeezerTrackListResponse
}
