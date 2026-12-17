package com.beatly.app.core.domain.util

import java.net.URI

/** Only use first-party YouTube links. The extractor receives canonical URLs. */
data class YouTubeLink(val videoId: String?, val playlistId: String?) {
    companion object {
        private val hosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be")
        private val videoId = Regex("[A-Za-z0-9_-]{11}")
        private val playlistId = Regex("[A-Za-z0-9_-]{2,100}")

        fun parse(text: String): YouTubeLink? {
            val raw = text.trim()
            val url = runCatching { URI(if ("://" in raw) raw else "https://$raw") }.getOrNull() ?: return null
            val host = url.host?.lowercase()
            if (host !in hosts || url.userInfo != null || url.port != -1 ||
                url.scheme.lowercase() !in setOf("http", "https")
            ) return null

            val path = url.path.trim('/').split('/')
            val parameters = url.rawQuery.orEmpty().split('&').map { it.substringBefore('=') to it.substringAfter('=', "") }
            val video = when {
                host == "youtu.be" && path.size == 1 -> path.single()
                path == listOf("watch") -> parameters.firstOrNull { it.first == "v" }?.second
                path.size == 2 && path.first() in setOf("shorts", "live", "embed") -> path.last()
                else -> null
            }?.takeIf(videoId::matches)
            val playlist = parameters.firstOrNull { it.first == "list" }?.second?.takeIf(playlistId::matches)
            return if (video != null || playlist != null) YouTubeLink(video, playlist) else null
        }
    }
}
