package com.beatly.app.core.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.beatly.app.core.domain.model.TrackSource

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val audioUrl: String,
    val artworkUrl: String?,
    val durationSeconds: Int?,
    val source: TrackSource,
    val cachedAt: Long,
    val album: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
)
