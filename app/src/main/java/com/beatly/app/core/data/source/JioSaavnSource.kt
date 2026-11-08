package com.beatly.app.core.data.source

import android.util.Base64
import android.util.Log
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.util.TrackMatcher
import java.net.URLEncoder
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * JioSaavn back-end: the full-audio source used by apps like Spotube or Harmony Music.
 *
 * JioSaavn exposes a public song search (api.php?__call=search.getResults) whose results carry
 * a DES-encrypted direct CDN URL (encrypted_media_url), i.e. REAL full-length audio with no
 * YouTube extraction and no third-party instances that can die. It is used here ONLY as a
 * resolver to upgrade 30s previews, racing in parallel against the YouTube back-ends.
 *
 * Parsing is deliberately defensive (loose JsonObject reads, no DTOs): JioSaavn's API shape
 * drifts between versions (more_info / more_infos, artistMap / primary_artists...).
 */
class JioSaavnSource(
    private val client: OkHttpClient,
) {

    private data class JioSong(
        val title: String,
        val artist: String,
        val duration: Int?,
        val encryptedMediaUrl: String,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Finds a full-length stream for [track] (used to upgrade 30s previews). */
    suspend fun resolveFullAudio(track: Track): Track? {
        val query = listOf(track.artist, track.title)
            .filter { it.isNotBlank() }
            .joinToString(separator = " ")
        if (query.isBlank()) return null

        val songs = withContext(Dispatchers.IO) {
            runCatching { searchSongs(query) }.getOrDefault(emptyList())
        }
        val best = bestSong(track, songs) ?: return null

        val url = withContext(Dispatchers.IO) {
            runCatching { decryptMediaUrl(best.encryptedMediaUrl) }.getOrNull()
        } ?: return null

        Log.d(TAG, "JioSaavn audio completo para: " + best.title)
        return Track(
            id = track.id,
            title = track.title.ifBlank { best.title },
            artist = track.artist.ifBlank { best.artist },
            audioUrl = url,
            source = TrackSource.JIOSAAVN,
            artworkUrl = track.artworkUrl,
            durationSeconds = track.durationSeconds ?: best.duration,
            previewOnly = false,
        )
    }

    private fun searchSongs(query: String): List<JioSong> {
        val url = SEARCH_URL + URLEncoder.encode(query, "UTF-8") + SEARCH_PARAMS
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val body = response.body?.string()
            if (body.isNullOrBlank()) return emptyList()
            return parseResults(body).take(MAX_ITEMS)
        }
    }

    private fun parseResults(body: String): List<JioSong> {
        val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val results = (root["results"] as? JsonArray)
            ?: (root["songs"] as? JsonArray)
            ?: return emptyList()
        return results.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val more = (obj["more_info"] ?: obj["more_infos"]) as? JsonObject ?: return@mapNotNull null
            val encrypted = (more["encrypted_media_url"] as? JsonPrimitive)?.content
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val title = cleanTitle((obj["title"] as? JsonPrimitive)?.content)
            if (title.isBlank()) return@mapNotNull null
            JioSong(
                title = title,
                artist = extractArtist(more),
                duration = (more["duration"] as? JsonPrimitive)?.content?.trim()?.toIntOrNull(),
                encryptedMediaUrl = encrypted,
            )
        }
    }

    private fun extractArtist(more: JsonObject): String {
        val artistMap = more["artistMap"] as? JsonObject
        val primary = artistMap?.get("primary_artists") as? JsonArray
        val fromMap = ((primary?.firstOrNull() as? JsonObject)?.get("name") as? JsonPrimitive)?.content
        if (!fromMap.isNullOrBlank()) return cleanTitle(fromMap)
        val legacy = more["primary_artists"] as? JsonArray
        val fromLegacy = ((legacy?.firstOrNull() as? JsonObject)?.get("name") as? JsonPrimitive)?.content
        return fromLegacy?.takeIf { it.isNotBlank() }?.let(::cleanTitle).orEmpty()
    }

    /**
     * Strict pass first (title + artist via TrackMatcher), then the duration pass: a candidate
     * with the same title and nearly the same length is the same recording (Deezer knows the
     * exact duration). No regex anywhere: Android's ICU regex engine rejects JVM patterns.
     */
    private fun bestSong(track: Track, songs: List<JioSong>): JioSong? {
        val strict = songs
            .filter { TrackMatcher.isMatch(track.title, it.title, track.artist, it.artist) }
            .maxByOrNull {
                TrackMatcher.score(track.title, it.title, track.artist, it.artist) +
                    TrackMatcher.durationBonus(track.durationSeconds, it.duration?.toLong())
            }
        if (strict != null) return strict
        return songs
            .filter {
                TrackMatcher.titleScore(track.title, it.title) >= 0.6 &&
                    TrackMatcher.durationBonus(track.durationSeconds, it.duration?.toLong()) > 0.0
            }
            .maxByOrNull {
                TrackMatcher.titleScore(track.title, it.title) +
                    TrackMatcher.durationBonus(track.durationSeconds, it.duration?.toLong())
            }
    }

    /** JioSaavn encrypts the CDN url with fixed DES ("38346591"), ECB/PKCS5. */
    private fun decryptMediaUrl(encrypted: String): String? = runCatching {
        val secret = SecretKeySpec(DES_KEY.toByteArray(Charsets.UTF_8), "DES")
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, secret)
        val bytes = Base64.decode(encrypted, Base64.DEFAULT)
        String(cipher.doFinal(bytes), Charsets.UTF_8).trim()
    }.getOrNull()?.takeIf { it.startsWith("http") }

    /** Strips html tags char-by-char and un-escapes the common entities (NO regex, ICU-safe). */
    private fun cleanTitle(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val sb = StringBuilder()
        var inside = false
        for (c in raw) {
            when {
                c == '<' -> inside = true
                c == '>' -> inside = false
                !inside -> sb.append(c)
            }
        }
        return sb.toString()
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    private companion object {
        const val TAG = "BeatlyJioSaavn"
        const val SEARCH_URL = "https://www.jiosaavn.com/api.php?__call=search.getResults&q="
        const val SEARCH_PARAMS = "&_marker=0&api_version=4&ctx=web6dot0&n=20&format=json"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/124 Safari/537.36"
        const val DES_KEY = "38346591"
        const val MAX_ITEMS = 20
    }
}
