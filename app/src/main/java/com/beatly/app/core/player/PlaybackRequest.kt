package com.beatly.app.core.player

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.util.Base64

/** Stable queue URI: resolve signed stream URLs when the loader opens each song. */
object PlaybackRequest {
    private const val PREFIX = "beatly://track/"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(track: Track): String = PREFIX +
        Base64.getUrlEncoder().withoutPadding().encodeToString(
            json.encodeToString(track).toByteArray(Charsets.UTF_8),
        )

    fun decode(uri: String): Track? {
        if (!uri.startsWith(PREFIX)) return null
        return runCatching {
            json.decodeFromString<Track>(
                Base64.getUrlDecoder().decode(uri.removePrefix(PREFIX)).toString(Charsets.UTF_8),
            )
        }.getOrNull()
    }

    /** Old queue rows stored only expiring URLs; recover their original source identity. */
    fun restoreLegacy(id: String, title: String, artist: String, uri: String, artwork: String?): Track {
        val source = when (id.substringBefore(':')) {
            "invidious" -> TrackSource.INVIDIOUS
            "deezer" -> TrackSource.DEEZER
            "archive" -> TrackSource.ARCHIVE
            "audius" -> TrackSource.AUDIUS
            "jamendo" -> TrackSource.JAMENDO
            "ccmixter" -> TrackSource.CCMIXTER
            "pixabay" -> TrackSource.PIXABAY
            "uppbeat" -> TrackSource.UPPBEAT
            "bandcamp" -> TrackSource.BANDCAMP
            "jiosaavn" -> TrackSource.JIOSAAVN
            else -> TrackSource.DEEZER
        }
        val local = uri.takeIf { it.startsWith("file:") || it.startsWith("content:") }
        return Track(id, title, artist, if (local != null) "" else uri, source,
            artworkUrl = artwork, localUri = local, previewOnly = source == TrackSource.DEEZER)
    }
}
