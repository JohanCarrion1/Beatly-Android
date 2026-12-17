package com.beatly.app.core.data.source

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.github.doyaaaaaken.kotlincsv.dsl.csvReader
import java.io.InputStream

// Adapted from ImportSongsFromCSV in N-Zik (N-Zik Group, GPL-3.0).
internal object NzikPlaylistCsv {
    private val header = setOf("PlaylistBrowseId", "PlaylistName", "MediaId", "Title", "Artists", "ThumbnailUrl", "Duration")
    private val videoId = Regex("[A-Za-z0-9_-]{11}")

    fun read(input: InputStream): List<NewPipeSource.ImportedPlaylist> {
        val rows = csvReader { skipEmptyLine = true }.readAllWithHeader(input)
        require(rows.firstOrNull()?.keys.orEmpty().containsAll(header))
        val groups = linkedMapOf<Pair<String, String>, MutableList<Track>>()
        for (row in rows) {
            val id = row.getValue("MediaId").trim().removePrefix("invidious:")
            if (!videoId.matches(id)) continue
            val name = row.getValue("PlaylistName").trim().ifBlank { "Playlist de N-Zik" }
            val sourceId = row.getValue("PlaylistBrowseId").trim()
            val tracks = groups.getOrPut(name to sourceId) { mutableListOf() }
            tracks.add(Track(
                id = "invidious:$id",
                title = row.getValue("Title").trim().ifBlank { "YouTube" },
                artist = row.getValue("Artists").trim(),
                artworkUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                audioUrl = "",
                durationSeconds = duration(row.getValue("Duration")),
                source = TrackSource.INVIDIOUS,
            ))
        }
        require(groups.isNotEmpty())
        return groups.map { (key, tracks) -> NewPipeSource.ImportedPlaylist(key.first, tracks) }
    }

    private fun duration(value: String): Int? {
        val parts = value.trim().split(':')
        if (parts.size > 3) return null
        val seconds = parts.map { it.toIntOrNull()?.takeIf { part -> part >= 0 } ?: return null }
            .fold(0L) { total, part -> total * 60 + part }
        return seconds.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
    }
}
