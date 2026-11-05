package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CcMixterUploadDto(
    @SerialName("upload_id") val uploadId: Long? = null,
    @SerialName("upload_name") val uploadName: String? = null,
    @SerialName("user_name") val userName: String? = null,
    @SerialName("upload_tags") val uploadTags: String? = null,
    @SerialName("file_page_url") val filePageUrl: String? = null,
    val files: List<CcMixterFileDto> = emptyList(),
)

@Serializable
data class CcMixterFileDto(
    @SerialName("file_name") val fileName: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null,
    @SerialName("file_order") val fileOrder: Int? = null,
    @SerialName("file_format_info") val fileFormatInfo: CcMixterFormatInfoDto? = null,
)

@Serializable
data class CcMixterFormatInfoDto(
    @SerialName("media-type") val mediaType: String? = null,
    @SerialName("format-name") val formatName: String? = null,
    @SerialName("default-ext") val defaultExt: String? = null,
    @SerialName("mime_type") val mimeType: String? = null,
    val ps: String? = null,
)
