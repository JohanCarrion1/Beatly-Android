package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class UppbeatSearchResponse(
    val results: List<UppbeatTrackDto>? = null,
    val tracks: List<UppbeatTrackDto>? = null,
    val data: List<UppbeatTrackDto>? = null,
    val items: List<UppbeatTrackDto>? = null,
)

@Serializable
data class UppbeatTrackDto(
    val id: JsonElement? = null,
    val title: String? = null,
    val name: String? = null,
    val artist: String? = null,
    val artistName: String? = null,
    val author: String? = null,
    val duration: Int? = null,
    val length: Int? = null,
    val audio: String? = null,
    val audioUrl: String? = null,
    val previewUrl: String? = null,
    val mp3: String? = null,
    val streamUrl: String? = null,
    val image: String? = null,
    val artwork: String? = null,
    val artworkUrl: String? = null,
    val cover: String? = null,
)
