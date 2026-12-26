package com.beatly.app.feature.library.presentation

import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import java.text.Normalizer

internal const val FAVORITES_KEY = "favorites"
internal const val DOWNLOADS_KEY = "downloads"
internal const val HISTORY_KEY = "history"

internal enum class LibraryKind(val label: String) {
    FAVORITES("Favoritos"),
    DOWNLOADS("Descargas"),
    HISTORY("Historial"),
    PLAYLIST("Playlist"),
    ALBUM("Álbum"),
    ARTIST("Artista"),
}

internal enum class LibraryFilter(val label: String, val kind: LibraryKind? = null) {
    ALL("Todo"),
    PLAYLISTS("Playlists", LibraryKind.PLAYLIST),
    ALBUMS("Álbumes", LibraryKind.ALBUM),
    ARTISTS("Artistas", LibraryKind.ARTIST),
}

internal enum class LibraryOrder(val label: String) {
    RECENT("Recientes"),
    TITLE("Nombre"),
}

internal data class LibraryCollection(
    val key: String,
    val title: String,
    val kind: LibraryKind,
    val tracks: List<Track> = emptyList(),
    val artist: String? = null,
    val playlistId: Long? = null,
    val recentAt: Long = 0,
) {
    val subtitle: String
        get() = when (kind) {
            LibraryKind.FAVORITES -> songCount(tracks.size)
            LibraryKind.ALBUM -> listOfNotNull(kind.label, artist).joinToString(" · ")
            LibraryKind.ARTIST -> "${kind.label} · ${songCount(tracks.size)}"
            else -> kind.label
        }
}

internal fun savedCollections(
    playlists: List<Playlist>,
    likes: List<Track>,
    downloads: List<Track>,
    history: List<RecentTrack>,
): List<LibraryCollection> {
    val recent = history.associateBy(RecentTrack::id)
    val tracks = (likes + downloads).distinctBy(Track::id).map { track ->
        val album = recent[track.id]?.album?.takeIf(String::isNotBlank)
        if (track.album.isNullOrBlank() && album != null) track.copy(album = album) else track
    }
    val ownedPlaylists = playlists.map {
        LibraryCollection("playlist:${it.id}", it.name, LibraryKind.PLAYLIST, playlistId = it.id, recentAt = it.createdAt)
    }
    val albums = tracks.filter { !it.album.isNullOrBlank() }.groupBy { track ->
        val album = track.album.orEmpty().searchText()
        val artist = track.artist.searchText()
        track.albumId?.takeIf(String::isNotBlank)?.let { "album:id:$it" }
            ?: "album:name:${album.length}:$album:$artist"
    }.map { (key, group) ->
        val first = group.first()
        LibraryCollection(
            key, first.album.orEmpty().trim(), LibraryKind.ALBUM, group,
            artist = first.artist.trim().takeIf(String::isNotEmpty),
            recentAt = group.maxOf { recent[it.id]?.lastPlayedAt ?: 0L },
        )
    }
    val artists = tracks.filter { it.artist.isNotBlank() }.groupBy { track ->
        track.artistId?.takeIf(String::isNotBlank)?.let { "artist:id:$it" }
            ?: "artist:name:${track.artist.searchText()}"
    }.map { (key, group) ->
        LibraryCollection(
            key, group.first().artist.trim(), LibraryKind.ARTIST, group,
            recentAt = group.maxOf { recent[it.id]?.lastPlayedAt ?: 0L },
        )
    }
    return ownedPlaylists + albums + artists
}

internal fun visibleCollections(
    favorites: LibraryCollection,
    saved: List<LibraryCollection>,
    filter: LibraryFilter,
    order: LibraryOrder,
    search: String,
): List<LibraryCollection> {
    val matching = saved.filter { collection ->
        (filter.kind == null || filter.kind == collection.kind) && collection.matches(search)
    }
    val sorted = when (order) {
        LibraryOrder.RECENT -> matching.sortedByDescending(LibraryCollection::recentAt)
        LibraryOrder.TITLE -> matching.sortedBy { it.title.searchText() }
    }
    val showFavorites = (filter == LibraryFilter.ALL || filter == LibraryFilter.PLAYLISTS) &&
        favorites.matches(search)
    return if (showFavorites) listOf(favorites) + sorted else sorted
}

private fun LibraryCollection.matches(search: String): Boolean =
    search.isEmpty() || title.searchText().contains(search) || artist?.searchText()?.contains(search) == true

internal fun Track.matches(search: String): Boolean = search.isEmpty() ||
    listOfNotNull(title, artist, album).any { it.searchText().contains(search) }

private val accents = Regex("\\p{M}+")

internal fun String.searchText(): String = Normalizer.normalize(trim(), Normalizer.Form.NFD)
    .replace(accents, "").lowercase()

internal fun songCount(count: Int): String = if (count == 1) "1 canción" else "$count canciones"

internal fun Track.withLibraryCover(localCovers: Map<String, String>): Track =
    localCovers[id]?.let { if (it == artworkUrl) this else copy(artworkUrl = it) } ?: this

internal fun Sequence<Track>.libraryArtwork(): List<String> =
    mapNotNull { it.artworkUrl?.takeIf(String::isNotBlank) }.distinct().take(4).toList()
