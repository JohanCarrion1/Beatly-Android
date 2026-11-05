package com.beatly.app.core.data.source

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

object UppbeatParser {

    private val AUDIO_KEYS =
        listOf("audioUrl", "audio_url", "audio", "previewUrl", "preview_url", "mp3", "streamUrl", "src")
    private val TITLE_KEYS = listOf("title", "name", "trackName", "label")
    private val ARTIST_KEYS = listOf("artist", "artistName", "artist_name", "author", "creator")
    private val ARTWORK_KEYS = listOf("artworkUrl", "artwork_url", "artwork", "imageUrl", "image", "cover", "thumbnail")
    private val DURATION_KEYS = listOf("duration", "durationSeconds", "length")
    private val ARRAY_KEYS = listOf("results", "tracks", "data", "items", "hits", "songs")

    fun parse(element: JsonElement?): List<Track> {
        val objects = when (element) {
            is JsonArray -> element.objects()
            is JsonObject -> findTrackArray(element)
            else -> emptyList()
        }
        return objects.mapNotNull { toTrack(it) }
    }

    private fun JsonArray.objects(): List<JsonObject> = mapNotNull { it as? JsonObject }

    private fun findTrackArray(root: JsonObject): List<JsonObject> {
        for (key in ARRAY_KEYS) {
            val value = root[key]
            if (value is JsonArray) {
                val objects = value.objects()
                if (objects.isNotEmpty()) return objects
            }
        }
        for ((_, value) in root) {
            if (value is JsonArray) {
                val objects = value.objects()
                if (objects.any { obj -> AUDIO_KEYS.any { obj.containsKey(it) } }) return objects
            }
        }
        return emptyList()
    }

    private fun toTrack(obj: JsonObject): Track? {
        val audio = firstString(obj, AUDIO_KEYS) ?: return null
        val title = firstString(obj, TITLE_KEYS) ?: "Pista"
        val artist = firstString(obj, ARTIST_KEYS).orEmpty()
        val artwork = firstString(obj, ARTWORK_KEYS)
        val duration = firstInt(obj, DURATION_KEYS)
        val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: audio.hashCode().toString()

        return Track(
            id = "uppbeat:$id",
            title = title,
            artist = artist,
            audioUrl = audio,
            source = TrackSource.UPPBEAT,
            artworkUrl = artwork,
            durationSeconds = duration,
        )
    }

    private fun firstString(obj: JsonObject, keys: List<String>): String? =
        keys.firstNotNullOfOrNull { key ->
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
        }

    private fun firstInt(obj: JsonObject, keys: List<String>): Int? =
        keys.firstNotNullOfOrNull { key -> (obj[key] as? JsonPrimitive)?.intOrNull }
}
