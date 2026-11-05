package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class InvidiousSearchItem(
    @SerialName("type") val type: String? = null,
    @SerialName("title") val title: String? = null,
    @SerialName("videoId") val videoId: String? = null,
    @SerialName("author") val author: String? = null,
    @SerialName("lengthSeconds") val lengthSeconds: Int? = null,
    @SerialName("viewCount") val viewCount: Long? = null,
    @SerialName("videoThumbnails") val videoThumbnails: List<InvidiousThumbnail> = emptyList(),
)

@Serializable
data class InvidiousThumbnail(
    @SerialName("url") val url: String? = null,
    @SerialName("width") val width: Int? = null,
    @SerialName("height") val height: Int? = null,
    @SerialName("quality") val quality: String? = null,
)

@Serializable
data class InvidiousVideo(
    @SerialName("title") val title: String? = null,
    @SerialName("author") val author: String? = null,
    @SerialName("lengthSeconds") val lengthSeconds: Int? = null,
    @SerialName("adaptiveFormats") val adaptiveFormats: List<InvidiousFormat> = emptyList(),
)

@Serializable
data class InvidiousFormat(
    @SerialName("url") val url: String? = null,
    @SerialName("type") val type: String? = null,
    @SerialName("bitrate") val bitrate: Long? = null,
    @SerialName("itag") val itag: String? = null,
)
