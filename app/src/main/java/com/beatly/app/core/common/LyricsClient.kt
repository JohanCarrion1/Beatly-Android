package com.beatly.app.core.common

import com.beatly.app.core.domain.util.TrackMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object LyricsClient {
    private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetch(artist: String, title: String): String? =
        load(artist, title, null, null, null)?.plain?.takeIf { it.isNotBlank() }

    suspend fun load(artist: String, title: String, album: String?, durationSeconds: Int?, directory: File?): SongLyrics? = withContext(Dispatchers.IO) {
        if (artist.isBlank() || title.isBlank()) return@withContext null
        val key = "$artist|$title|${durationSeconds ?: 0}"
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        val file = directory?.let { File(it, "$hash.json") }
        val stored = runCatching { file?.takeIf { it.exists() }?.readText()?.let { json.decodeFromString<SongLyrics>(it) } }.getOrNull()
        if (stored != null) return@withContext stored
        val url = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", artist).addQueryParameter("track_name", title)
        album?.takeIf { it.isNotBlank() }?.let { url.addQueryParameter("album_name", it) }
        durationSeconds?.takeIf { it > 0 }?.let { url.addQueryParameter("duration", it.toString()) }
        var found = request(url.build().toString())?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (found != null && !LyricsTiming.matchesDuration(durationSeconds, found["duration"]?.jsonPrimitive?.doubleOrNull)) found = null
        if (found == null) {
            val searchUrl = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                .addQueryParameter("artist_name", artist).addQueryParameter("track_name", title).build()
            found = request(searchUrl.toString())?.let { body -> runCatching {
                json.parseToJsonElement(body).jsonArray.map { it.jsonObject }.filter { row ->
                    TrackMatcher.isMatch(title, row.text("trackName"), artist, row.text("artistName")) &&
                        LyricsTiming.matchesDuration(durationSeconds, row["duration"]?.jsonPrimitive?.doubleOrNull)
                }.sortedByDescending { !it.text("syncedLyrics").isBlank() }.firstOrNull()
            }.getOrNull() }
        }
        var result = found?.let { row ->
            val lines = LrcParser.parse(row.text("syncedLyrics"))
            val plain = row.text("plainLyrics").ifBlank { lines.joinToString("\n") { it.text } }
            SongLyrics(plain, lines, row["instrumental"]?.jsonPrimitive?.booleanOrNull == true)
        }?.takeIf { it.plain.isNotBlank() || it.lines.isNotEmpty() || it.instrumental }
        if (result == null) {
            val fallback = "https://api.lyrics.ovh/v1/".toHttpUrl().newBuilder()
                .addPathSegment(artist).addPathSegment(title).build()
            val plain = request(fallback.toString())?.let { body -> runCatching {
                json.parseToJsonElement(body).jsonObject.text("lyrics").trim()
            }.getOrNull() }
            if (!plain.isNullOrBlank()) result = SongLyrics(plain = plain, source = "lyrics.ovh")
        }
        if (result != null && file != null) runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.encodeToString(result))
            temp.renameTo(file)
        }
        result
    }

    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull.orEmpty()
    private fun request(url: String): String? = try {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Beatly/1.1 (Android lyrics)").build())
            .execute().use { if (it.isSuccessful) it.body?.string() else null }
    } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
}
