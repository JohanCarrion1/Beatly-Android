package com.beatly.app.core.data.mapper

import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.local.entity.DownloadedTrackRow
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.TrackEntity
import com.beatly.app.core.domain.model.Download
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track

fun Track.toEntity(cachedAt: Long = System.currentTimeMillis()): TrackEntity = TrackEntity(
    id = id,
    title = title,
    artist = artist,
    audioUrl = audioUrl,
    artworkUrl = artworkUrl,
    durationSeconds = durationSeconds,
    source = source,
    cachedAt = cachedAt,
    album = album,
    artistId = artistId,
    albumId = albumId,
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    title = title,
    artist = artist,
    audioUrl = audioUrl,
    source = source,
    artworkUrl = artworkUrl,
    durationSeconds = durationSeconds,
    album = album,
    artistId = artistId,
    albumId = albumId,
    // Older saved catalogue rows did not persist previewOnly.
    previewOnly = source == com.beatly.app.core.domain.model.TrackSource.DEEZER,
)

fun PlaylistEntity.toDomain(): Playlist = Playlist(
    id = id,
    name = name,
    createdAt = createdAt,
)

fun DownloadEntity.toDomain(): Download = Download(
    trackId = trackId,
    type = type,
    filePath = filePath,
    localUri = localUri,
    downloadedAt = downloadedAt,
)

fun DownloadedTrackRow.toDomain(): Track = track.toDomain().copy(localUri = localUri)
