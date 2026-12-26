package com.beatly.app.feature.library.presentation

import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCollectionsTest {
    @Test
    fun keepsAllFavoritesInOnePinnedCollectionAndDoesNotDuplicateDownloads() {
        val likes = (1..420).map { track(it.toString(), "Artista") }
        val favorites = LibraryCollection(FAVORITES_KEY, "Tus favoritas", LibraryKind.FAVORITES, likes)
        val saved = savedCollections(listOf(Playlist(1, "Mi lista", 1)), likes, likes.take(49), emptyList())

        val all = visibleCollections(favorites, saved, LibraryFilter.ALL, LibraryOrder.RECENT, "")
        assertEquals(FAVORITES_KEY, all.first().key)
        assertEquals(420, all.first().tracks.size)
        assertEquals(420, all.single { it.kind == LibraryKind.ARTIST }.tracks.size)
        assertEquals(listOf("Tus favoritas", "Mi lista"),
            visibleCollections(favorites, saved, LibraryFilter.PLAYLISTS, LibraryOrder.TITLE, "").map { it.title })
    }

    @Test
    fun separatesSameNamedAlbumsAndUsesRecentMetadataForExactSavedTrack() {
        val first = track("one", "Artista Uno").copy(album = "En vivo")
        val second = track("two", "Artista Dos")
        val other = track("three", "Artista Tres")
        val history = listOf(
            RecentTrack.from(second.copy(album = "En vivo")).copy(lastPlayedAt = 20),
            RecentTrack.from(track("unrelated", "Artista Tres").copy(album = "En vivo")),
        )

        val albums = savedCollections(emptyList(), listOf(first, second, other), emptyList(), history)
            .filter { it.kind == LibraryKind.ALBUM }
        assertEquals(2, albums.size)
        assertEquals(setOf("one", "two"), albums.flatMap { it.tracks }.map { it.id }.toSet())
        assertEquals(20L, albums.single { it.artist == "Artista Dos" }.recentAt)
    }

    @Test
    fun filtersCollectionsByTypeAndSearchIgnoresAccents() {
        val favorites = LibraryCollection(FAVORITES_KEY, "Tus favoritas", LibraryKind.FAVORITES)
        val saved = savedCollections(
            listOf(Playlist(20, "Música de viaje", 1)),
            listOf(track("track", "Música")).map { it.copy(album = "Música en directo") },
            emptyList(),
            emptyList(),
        )

        assertTrue(visibleCollections(favorites, saved, LibraryFilter.ALBUMS, LibraryOrder.RECENT, "viaje").isEmpty())
        assertEquals(
            listOf("Música de viaje"),
            visibleCollections(favorites, saved, LibraryFilter.PLAYLISTS, LibraryOrder.TITLE, " musica ".searchText())
                .map { it.title },
        )
    }

    private fun track(id: String, artist: String): Track =
        Track(id, "Canción $id", artist, "", TrackSource.JAMENDO)
}
