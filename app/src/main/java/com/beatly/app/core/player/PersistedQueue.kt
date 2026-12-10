package com.beatly.app.core.player

import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.serialization.Serializable

@Serializable
internal data class PersistedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val artwork: String? = null,
    val track: RecentTrack? = null,
) {
    fun toTrack(): Track {
        val localUri = uri.takeIf { it.startsWith("content:") || it.startsWith("file:") }
        val stored = track?.toTrack() ?: Track(
            id = id,
            title = title,
            artist = artist,
            audioUrl = if (localUri == null) uri else "",
            source = TrackSource.entries.firstOrNull { it.name.equals(id.substringBefore(':'), true) }
                ?: TrackSource.PIXABAY,
            artworkUrl = artwork,
        )
        return stored.copy(localUri = localUri)
    }
}

@Serializable
internal data class PersistedQueue(
    val items: List<PersistedTrack>,
    val index: Int,
    val positionMs: Long = 0L,
)
