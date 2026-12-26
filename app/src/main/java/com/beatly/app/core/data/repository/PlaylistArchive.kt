package com.beatly.app.core.data.repository

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal object PlaylistArchive {
    private const val FORMAT = 1
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_TRACKS = 5_000
    private val json = Json { ignoreUnknownKeys = true }

    fun write(output: OutputStream, name: String, tracks: List<Track>) {
        val archive = Archive(FORMAT, name.trim(), tracks.map { track ->
            Entry(track.id, track.title, track.artist, track.source, track.durationSeconds)
        })
        archive.toPlaylist()
        val bytes = json.encodeToString(Archive.serializer(), archive).encodeToByteArray()
        require(bytes.size <= MAX_BYTES)
        output.write(bytes)
    }

    fun read(input: InputStream): Pair<String, List<Track>> {
        val bytes = ByteArray(MAX_BYTES + 1)
        var count = 0
        while (count < bytes.size) {
            val read = input.read(bytes, count, bytes.size - count)
            if (read <= 0) break
            count += read
        }
        require(count <= MAX_BYTES)
        val archive = json.decodeFromString(Archive.serializer(), bytes.decodeToString(endIndex = count, throwOnInvalidSequence = true))
        return archive.toPlaylist()
    }

    @Serializable
    private data class Archive(val format: Int, val name: String, val tracks: List<Entry>) {
        fun toPlaylist(): Pair<String, List<Track>> {
            require(format == FORMAT && name.isNotBlank() && name.length <= 200 && tracks.size <= MAX_TRACKS)
            return name.trim() to tracks.map { it.toTrack() }.distinctBy(Track::id)
        }
    }

    @Serializable
    private data class Entry(
        val id: String,
        val title: String,
        val artist: String,
        val source: TrackSource,
        val durationSeconds: Int? = null,
    ) {
        fun toTrack(): Track {
            require(trackId.matches(id) && title.isNotBlank() && title.length <= 500 && artist.length <= 500)
            if (source == TrackSource.INVIDIOUS) require(videoTrackId.matches(id))
            return Track(id, title, artist, "", source, durationSeconds = durationSeconds?.takeIf { it > 0 }, previewOnly = source == TrackSource.DEEZER)
        }
    }

    private val trackId = Regex("[A-Za-z0-9_.:-]{1,200}")
    private val videoTrackId = Regex("invidious:[A-Za-z0-9_-]{11}")
}
