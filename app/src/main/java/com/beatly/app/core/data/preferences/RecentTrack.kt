package com.beatly.app.core.data.preferences

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.Serializable

@Serializable
data class RecentTrack(
    val id: String,
    val title: String,
    val artist: String,
    val audioUrl: String,
    val source: String,
    val artworkUrl: String? = null,
    val durationSeconds: Int? = null,
    val album: String? = null,
    val previewOnly: Boolean = false,
    val lastPlayedAt: Long = 0L,
    val playCount: Int = 0,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        audioUrl = audioUrl,
        source = runCatching { TrackSource.valueOf(source) }.getOrDefault(TrackSource.PIXABAY),
        artworkUrl = artworkUrl,
        durationSeconds = durationSeconds,
        album = album,
        previewOnly = previewOnly,
    )

    companion object {
        fun from(track: Track): RecentTrack = RecentTrack(
            id = track.id,
            title = track.title,
            artist = track.artist,
            audioUrl = track.audioUrl,
            source = track.source.name,
            artworkUrl = track.artworkUrl,
            durationSeconds = track.durationSeconds,
            album = track.album,
            previewOnly = track.previewOnly,
        )
    }
}
