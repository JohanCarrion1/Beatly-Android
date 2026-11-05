package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.Serializable

@Serializable
data class PixabayBootstrapResponse(
    val page: PixabayPage? = null,
    val hits: List<PixabayMusicItem>? = null,
)

@Serializable
data class PixabayPage(
    val results: List<PixabayMusicItem> = emptyList(),
    val page: Int? = null,
    val total: Int? = null,
)

@Serializable
data class PixabayMusicItem(
    val id: Long? = null,
    val name: String? = null,
    val duration: Int? = null,
    val rating: Double? = null,
    val downloadCount: Long? = null,
    val user: PixabayUser? = null,
    val sources: PixabaySources? = null,
    val image: String? = null,
    val coverUrl: String? = null,
    val thumbnail: String? = null,
)

@Serializable
data class PixabayUser(
    val username: String? = null,
)

@Serializable
data class PixabaySources(
    val src: String? = null,
    val filename: String? = null,
)
