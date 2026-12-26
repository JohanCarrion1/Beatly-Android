package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DeezerSearchResponse(
    @SerialName("data") val data: List<DeezerTrackDto> = emptyList(),
)

@Serializable
data class DeezerTrackListResponse(
    @SerialName("data") val data: List<DeezerTrackDto> = emptyList(),
)

@Serializable
data class DeezerTrackDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("duration") val duration: Int? = null,
    @SerialName("rank") val rank: Long? = null,
    @SerialName("preview") val preview: String? = null,
    @SerialName("artist") val artist: DeezerArtistDto? = null,
    @SerialName("album") val album: DeezerAlbumDto? = null,
    @SerialName("contributors") val contributors: List<DeezerArtistDto>? = null,
)

@Serializable
data class DeezerArtistDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
)

@Serializable
data class DeezerAlbumDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("cover_xl") val coverXl: String? = null,
    @SerialName("cover_big") val coverBig: String? = null,
    @SerialName("artist") val artist: DeezerArtistDto? = null,
    @SerialName("nb_tracks") val nbTracks: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
)

@Serializable
data class DeezerArtistFullDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("picture_xl") val pictureXl: String? = null,
    @SerialName("picture_big") val pictureBig: String? = null,
    @SerialName("picture_medium") val pictureMedium: String? = null,
    @SerialName("picture") val picture: String? = null,
    @SerialName("nb_fan") val nbFan: Long? = null,
    @SerialName("nb_album") val nbAlbum: Int? = null,
)

@Serializable
data class DeezerArtistListResponse(
    @SerialName("data") val data: List<DeezerArtistFullDto> = emptyList(),
)

@Serializable
data class DeezerAlbumListResponse(
    @SerialName("data") val data: List<DeezerAlbumFullDto> = emptyList(),
    @SerialName("total") val total: Int? = null,
    @SerialName("next") val next: String? = null,
)

@Serializable
data class DeezerAlbumFullDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("cover_xl") val coverXl: String? = null,
    @SerialName("cover_big") val coverBig: String? = null,
    @SerialName("artist") val artist: DeezerArtistDto? = null,
    @SerialName("nb_tracks") val nbTracks: Int? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("genre_id") val genreId: Long? = null,
    @SerialName("genres") val genres: DeezerGenreListDto? = null,
)

@Serializable
data class DeezerGenreListDto(
    @SerialName("data") val data: List<DeezerGenreDto> = emptyList(),
)

@Serializable
data class DeezerGenreDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("name") val name: String? = null,
)

@Serializable
data class DeezerPlaylistDto(
    @SerialName("id") val id: Long? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("picture_xl") val pictureXl: String? = null,
    @SerialName("picture_big") val pictureBig: String? = null,
    @SerialName("nb_tracks") val nbTracks: Int? = null,
    @SerialName("user") val user: DeezerUserDto? = null,
)

@Serializable
data class DeezerUserDto(
    @SerialName("name") val name: String? = null,
)

@Serializable
data class DeezerPlaylistListResponse(
    @SerialName("data") val data: List<DeezerPlaylistDto> = emptyList(),
)
