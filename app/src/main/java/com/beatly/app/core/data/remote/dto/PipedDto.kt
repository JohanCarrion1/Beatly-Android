package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PipedSearchResponse(
    @SerialName("items") val items: List<PipedSearchItem> = emptyList(),
    @SerialName("nextpage") val nextpage: String? = null,
)

@Serializable
data class PipedSearchItem(
    @SerialName("url") val url: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("thumbnail") val thumbnail: String? = null,
    @SerialName("uploaderName") val uploaderName: String? = null,
    @SerialName("duration") val duration: Int? = null,
    @SerialName("views") val views: Long? = null,
)

@Serializable
data class PipedStreamResponse(
    @SerialName("title") val title: String? = null,
    @SerialName("uploader") val uploader: String? = null,
    @SerialName("duration") val duration: Int? = null,
    @SerialName("thumbnailUrl") val thumbnailUrl: String? = null,
    @SerialName("audioStreams") val audioStreams: List<PipedAudioStream> = emptyList(),
)

@Serializable
data class PipedAudioStream(
    @SerialName("url") val url: String? = null,
    @SerialName("format") val format: String? = null,
    @SerialName("quality") val quality: String? = null,
    @SerialName("mimeType") val mimeType: String? = null,
    @SerialName("codec") val codec: String? = null,
    @SerialName("bitrate") val bitrate: Long? = null,
)
