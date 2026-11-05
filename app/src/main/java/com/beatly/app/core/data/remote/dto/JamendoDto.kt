package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class JamendoResponse(
    val results: List<JamendoTrackDto> = emptyList(),
)

@Serializable
data class JamendoTrackDto(
    val id: String? = null,
    val name: String? = null,
    @SerialName("artist_name") val artistName: String? = null,
    val image: String? = null,
    @SerialName("album_image") val albumImage: String? = null,
    val audio: String? = null,
    val audiodownload: String? = null,
    val duration: Int? = null,
    @SerialName("releasedate") val releaseDate: String? = null,
    @SerialName("audiodownload_allowed") val audioDownloadAllowed: Boolean? = null,
)
