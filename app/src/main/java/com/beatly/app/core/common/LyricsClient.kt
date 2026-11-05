package com.beatly.app.core.common

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/** Fetches plain lyrics from the free lyrics.ovh API. Returns null when unavailable. */
object LyricsClient {

    private val client by lazy { OkHttpClient() }

    suspend fun fetch(artist: String, title: String): String? = withContext(Dispatchers.IO) {
        if (artist.isBlank() || title.isBlank()) return@withContext null
        val encodedArtist = URLEncoder.encode(artist, "UTF-8")
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val request = Request.Builder()
            .url("https://api.lyrics.ovh/v1/$encodedArtist/$encodedTitle")
            .header("User-Agent", NetworkConstants.USER_AGENT)
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                response.body?.string()
            }
        }.getOrNull()?.let(::parseLyrics)
    }

    private fun parseLyrics(json: String): String? =
        runCatching { JSONObject(json).optString("lyrics", "") }
            .getOrNull()
            ?.replace("\\r\\n", "\n")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
}
