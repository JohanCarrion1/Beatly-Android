package com.beatly.app.core.data.source

import com.beatly.app.BuildConfig
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.remote.api.UppbeatApi
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

class UppbeatSource(
    private val api: UppbeatApi,
) : SearchSource {

    override val source = TrackSource.UPPBEAT

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()

        val authorization = BuildConfig.UPPBEAT_TOKEN
            .takeIf { it.isNotBlank() }
            ?.let { "Bearer $it" }

        val element = runCatching {
            api.search(
                url = searchUrl(),
                query = query,
                q = query,
                page = page.takeIf { it > 1 },
                authorization = authorization,
                userAgent = NetworkConstants.USER_AGENT,
                accept = NetworkConstants.ACCEPT_JSON,
            )
        }.getOrNull() ?: return emptyList()

        return UppbeatParser.parse(element)
    }

    private fun searchUrl(): String {
        val base = BuildConfig.UPPBEAT_BASE_URL.ifBlank { DEFAULT_BASE }
        val path = BuildConfig.UPPBEAT_SEARCH_PATH.ifBlank { DEFAULT_PATH }
        return base.trimEnd('/') + "/" + path.trimStart('/')
    }

    private companion object {
        const val DEFAULT_BASE = "https://uppbeat.io/"
        const val DEFAULT_PATH = "search"
    }
}
