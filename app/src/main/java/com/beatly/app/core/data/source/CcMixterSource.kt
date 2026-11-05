package com.beatly.app.core.data.source

import com.beatly.app.core.data.remote.api.CcMixterApi
import com.beatly.app.core.data.remote.dto.CcMixterFileDto
import com.beatly.app.core.data.remote.dto.CcMixterUploadDto
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

class CcMixterSource(
    private val api: CcMixterApi,
) : SearchSource {

    override val source = TrackSource.CCMIXTER

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()

        val offset = (page.coerceAtLeast(1) - 1) * PAGE_SIZE
        val uploads = runCatching {
            api.query(
                format = FORMAT,
                limit = PAGE_SIZE,
                offset = offset.takeIf { it > 0 },
                search = query.trim().takeIf { it.isNotBlank() },
            )
        }.getOrNull() ?: return emptyList()

        return uploads.mapNotNull { it.toTrack() }
    }

    private fun CcMixterUploadDto.toTrack(): Track? {
        val file = audioFile() ?: return null
        val url = file.downloadUrl?.takeIf { it.isNotBlank() } ?: return null
        val identifier = uploadId?.toString() ?: url.hashCode().toString()
        return Track(
            id = "ccmixter:$identifier",
            title = uploadName?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = userName?.takeIf { it.isNotBlank() }.orEmpty(),
            audioUrl = url,
            source = TrackSource.CCMIXTER,
            durationSeconds = parseDuration(file.fileFormatInfo?.ps),
        )
    }

    private fun CcMixterUploadDto.audioFile(): CcMixterFileDto? =
        files
            .filter { it.downloadUrl?.isNotBlank() == true }
            .sortedBy { it.fileOrder ?: Int.MAX_VALUE }
            .firstOrNull { it.isMp3() }

    private fun CcMixterFileDto.isMp3(): Boolean {
        val format = fileFormatInfo?.formatName.orEmpty()
        val ext = fileFormatInfo?.defaultExt.orEmpty()
        return format.contains("mp3", ignoreCase = true) ||
            ext.equals("mp3", ignoreCase = true) ||
            fileName?.endsWith(".mp3", ignoreCase = true) == true
    }

    private fun parseDuration(value: String?): Int? {
        val parts = value?.trim()?.split(":") ?: return null
        if (parts.size != 2) return null
        val minutes = parts[0].toIntOrNull() ?: return null
        val seconds = parts[1].toIntOrNull() ?: return null
        return minutes * 60 + seconds
    }

    private companion object {
        const val PAGE_SIZE = 20
        const val DEFAULT_TITLE = "Pista"
        const val FORMAT = "json"
    }
}
