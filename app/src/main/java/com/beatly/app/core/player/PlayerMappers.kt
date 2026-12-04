package com.beatly.app.core.player

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.beatly.app.core.domain.model.Track

fun Track.toMediaItem(): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .apply {
            artworkUrl?.takeIf { it.isNotBlank() }?.let { setArtworkUri(it.toUri()) }
        }
        .build()

    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(localUri?.takeIf { it.isNotBlank() } ?: PlaybackRequest.encode(this))
        .setMediaMetadata(metadata)
        .build()
}
