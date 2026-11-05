package com.beatly.app.core.data.source

import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.remote.api.PixabayApi
import com.beatly.app.core.data.remote.dto.PixabayMusicItem
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource

class PixabaySource(
    private val api: PixabayApi,
) : SearchSource {

    override val source = TrackSource.PIXABAY

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        val slug = slugify(query)

        val html = runCatching {
            api.searchMusicPage(
                query = slug,
                page = page.takeIf { it > 1 },
                userAgent = NetworkConstants.USER_AGENT,
                accept = NetworkConstants.ACCEPT_HTML,
            ).string()
        }.getOrNull() ?: return emptyList()

        val bootstrapPath = BOOTSTRAP_URL_REGEX.find(html)?.groupValues?.getOrNull(1)
        if (!bootstrapPath.isNullOrBlank()) {
            val items = runCatching {
                api.getBootstrap(
                    url = NetworkConstants.PIXABAY_SITE_BASE + bootstrapPath,
                    userAgent = NetworkConstants.USER_AGENT,
                    accept = NetworkConstants.ACCEPT_JSON,
                    referer = "${NetworkConstants.PIXABAY_SITE_BASE}/music/search/$slug/",
                ).page?.results.orEmpty()
            }.getOrDefault(emptyList())

            if (items.isNotEmpty()) {
                return items.mapNotNull { it.toTrack() }
            }
        }

        return parseMp3Fallback(html)
    }

    private fun PixabayMusicItem.toTrack(): Track? {
        val rawUrl = sources?.src ?: sources?.filename ?: return null
        val url = resolveUrl(rawUrl) ?: return null
        return Track(
            id = "pixabay:${id ?: url.hashCode()}",
            title = name?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = user?.username?.takeIf { it.isNotBlank() }.orEmpty(),
            audioUrl = url,
            source = TrackSource.PIXABAY,
            artworkUrl = (image ?: coverUrl ?: thumbnail)?.let(::resolveUrl),
            durationSeconds = duration,
        )
    }

    private fun parseMp3Fallback(html: String): List<Track> =
        MP3_REGEX.findAll(html)
            .map { it.value }
            .distinct()
            .mapIndexed { index, url ->
                Track(
                    id = "pixabay:${url.hashCode()}",
                    title = "$DEFAULT_TITLE ${index + 1}",
                    artist = "",
                    audioUrl = url,
                    source = TrackSource.PIXABAY,
                )
            }
            .toList()

    private fun slugify(value: String): String =
        value.trim().lowercase().replace(SLUG_REGEX, "-").trim('-')

    private fun resolveUrl(value: String): String? = when {
        value.isBlank() -> null
        value.startsWith("//") -> "https:$value"
        value.startsWith("/") -> NetworkConstants.PIXABAY_SITE_BASE + value
        else -> value
    }

    private companion object {
        const val DEFAULT_TITLE = "Pista"
        val BOOTSTRAP_URL_REGEX =
            Regex("""window\.__BOOTSTRAP_URL__\s*=\s*["']([^"']*)["']""")
        val MP3_REGEX =
            Regex("""https?://cdn\.pixabay\.com/audio/[^\s"']+\.mp3[^\s"']*""")
        val SLUG_REGEX = Regex("[^a-z0-9]+")
    }
}
