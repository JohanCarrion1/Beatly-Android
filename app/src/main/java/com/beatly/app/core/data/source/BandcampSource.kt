package com.beatly.app.core.data.source

import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.source.SearchSource
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

/**
 * Best-effort Bandcamp scraper. Bandcamp has no public API and is frequently protected by
 * Cloudflare, so this source silently returns an empty list when the pages cannot be read.
 */
class BandcampSource(
    private val client: OkHttpClient,
    private val baseUrl: String,
) : SearchSource {

    override val source = TrackSource.BANDCAMP

    override suspend fun search(query: String, page: Int): List<Track> {
        if (query.isBlank()) return emptyList()
        return runCatching { scrape(query) }.getOrDefault(emptyList())
    }

    private fun scrape(query: String): List<Track> {
        val encoded = URLEncoder.encode(query, Charsets.UTF_8.name())
        val searchUrl = baseUrl.trimEnd('/') + "/search?q=$encoded&item_type=t"
        val html = get(searchUrl) ?: return emptyList()
        val links = TRACK_LINK_REGEX.findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .take(MAX_ITEMS)
            .toList()
        return links.mapNotNull { parseTrack(it) }
    }

    private fun parseTrack(pageUrl: String): Track? {
        val html = get(pageUrl) ?: return null
        val stream = STREAM_REGEX.find(html)?.groupValues?.getOrNull(1)?.let(::decode) ?: return null
        val title = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
        val artist = ARTIST_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
        val image = IMAGE_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
        return Track(
            id = "bandcamp:${stream.hashCode()}",
            title = title?.takeIf { it.isNotBlank() } ?: DEFAULT_TITLE,
            artist = artist.orEmpty(),
            audioUrl = stream,
            source = TrackSource.BANDCAMP,
            artworkUrl = image,
        )
    }

    private fun get(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", NetworkConstants.USER_AGENT)
            .header("Accept", NetworkConstants.ACCEPT_HTML)
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }

    private fun decode(value: String): String =
        value.replace("\\u0026", "&").replace("\\/", "/").replace("&amp;", "&")

    private companion object {
        const val MAX_ITEMS = 8
        const val DEFAULT_TITLE = "Pista"
        val TRACK_LINK_REGEX = Regex("""href="(https?://[^"]*?/track/[^"]+)"""")
        val STREAM_REGEX = Regex(""""mp3-128"\s*:\s*"([^"]+)"""")
        val TITLE_REGEX = Regex("""<meta property="og:title" content="([^"]*)"""")
        val ARTIST_REGEX = Regex("""<meta name="title" content="([^"]*?)\s*\|""")
        val IMAGE_REGEX = Regex("""<meta property="og:image" content="([^"]*)"""")
    }
}
