package com.beatly.app.core.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class ArchiveSearchResponse(
    @SerialName("response") val response: ArchiveResponseBody = ArchiveResponseBody(),
)

@Serializable
data class ArchiveResponseBody(
    @SerialName("docs") val docs: List<ArchiveDoc> = emptyList(),
)

@Serializable
data class ArchiveDoc(
    @SerialName("identifier") val identifier: String? = null,
    @SerialName("title") val title: String? = null,
    // `creator` may be a plain string or an array of strings.
    @SerialName("creator") val creator: JsonElement? = null,
) {
    val creatorName: String?
        get() = creator.flattenToString()
}

@Serializable
data class ArchiveMetadataResponse(
    @SerialName("files") val files: List<ArchiveFile> = emptyList(),
    @SerialName("metadata") val metadata: ArchiveMetadata? = null,
)

@Serializable
data class ArchiveFile(
    @SerialName("name") val name: String? = null,
    @SerialName("format") val format: String? = null,
    @SerialName("length") val length: String? = null,
)

@Serializable
data class ArchiveMetadata(
    @SerialName("title") val title: String? = null,
    @SerialName("creator") val creator: JsonElement? = null,
) {
    val creatorName: String?
        get() = creator.flattenToString()
}

/** `creator`/similar fields come back either as a string or as an array of strings. */
private fun JsonElement?.flattenToString(): String? = when (this) {
    null -> null
    is JsonPrimitive -> contentOrNull?.takeIf { it.isNotBlank() }
    else -> runCatching {
        jsonArray.firstNotNullOfOrNull { it.jsonPrimitive.contentOrNull?.takeIf(String::isNotBlank) }
    }.getOrNull()
}
