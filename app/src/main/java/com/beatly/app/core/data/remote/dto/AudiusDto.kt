package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class AudiusSearchResponse(
    @SerialName("data") val data: List<AudiusTrackDto> = emptyList(),
)

@Serializable
data class AudiusTrackDto(
    @SerialName("id") val id: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("duration") val duration: Int? = null,
    @SerialName("play_count") val playCount: Long? = null,
    @SerialName("is_streamable") val isStreamable: Boolean? = null,
    @SerialName("artwork") val artwork: Map<String, JsonElement>? = null,
    @SerialName("artwork_url") val artworkUrl: String? = null,
    @SerialName("user") val user: AudiusUserDto? = null,
)

@Serializable
data class AudiusUserDto(
    @SerialName("name") val name: String? = null,
)
