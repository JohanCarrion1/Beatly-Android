package com.beatly.app.core.data.repository

import com.beatly.app.core.data.remote.api.DeezerApi
import com.beatly.app.core.data.remote.dto.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class ArtistCatalogTest {
    private fun api(block: (String, Array<out Any?>) -> Any): DeezerApi = Proxy.newProxyInstance(
        DeezerApi::class.java.classLoader, arrayOf(DeezerApi::class.java),
    ) { _, method, args -> block(method.name, args ?: emptyArray()) } as DeezerApi

    @Test fun albumsWithoutArtistFieldStillContributeSongsAndArtwork() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, _ -> when (method) {
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse(listOf(DeezerAlbumFullDto(id = 9, title = "Single", coverXl = "cover")), total = 1)
            "albumTracks" -> DeezerTrackListResponse(listOf(
                DeezerTrackDto(id = 11, title = "Song", artist = DeezerArtistDto(7, "Artist")),
                DeezerTrackDto(id = 12, title = "Other", artist = DeezerArtistDto(8, "Unrelated")),
            ))
            else -> error(method)
        } })
        val songs = repository.artistSongs("7")
        assertEquals(listOf("Song"), songs.map { it.title })
        assertEquals("cover", songs.single().artworkUrl)
    }

    @Test fun catalogDoesNotStopAtSixtyReleases() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse((1L..70L).map { DeezerAlbumFullDto(id = it) }, total = 70)
            "albumTracks" -> DeezerTrackListResponse(listOf(DeezerTrackDto(
                id = args[0].toString().toLong(), title = "Track ${args[0]}", artist = DeezerArtistDto(7, "Artist"),
            )))
            else -> error(method)
        } })
        assertEquals(70, repository.artistSongs("7").size)
    }

    @Test fun artistSearchSupplementsAnIncompleteDiscographyWithoutMixingArtists() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, _ -> when (method) {
            "artist" -> DeezerArtistFullDto(id = 7, name = "Adrián Campos")
            "artistTop" -> DeezerTrackListResponse()
            "artistAlbums" -> DeezerAlbumListResponse(total = 0)
            "search" -> DeezerSearchResponse(listOf(
                DeezerTrackDto(id = 1, title = "Jaque Mate", artist = DeezerArtistDto(7, "Adrián Campos")),
                DeezerTrackDto(id = 2, title = "Other song", artist = DeezerArtistDto(8, "Alex Campos")),
            ))
            else -> error(method)
        } })
        assertEquals(listOf("Jaque Mate"), repository.artistSongs("7").map { it.title })
    }

    @Test fun profileKeepsTheSongsThatOnlyTheNameSearchFinds() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artist" -> DeezerArtistFullDto(id = 7, name = "Adrián Campos")
            "artistTop" -> DeezerTrackListResponse(listOf(
                DeezerTrackDto(id = 1, title = "Te Das Cuenta", artist = DeezerArtistDto(7, "Adrián Campos"), rank = 9),
            ))
            "artistAlbums" -> DeezerAlbumListResponse(total = 0)
            "search" -> if (args[0].toString().startsWith("artist:")) DeezerSearchResponse() else DeezerSearchResponse(listOf(
                DeezerTrackDto(id = 2, title = "Jaque Mate", artist = DeezerArtistDto(8, "Adrian Campos"), rank = 5),
                DeezerTrackDto(id = 3, title = "Contigo (feat. Adrián Campos)", artist = DeezerArtistDto(9, "Otra"), rank = 3),
                DeezerTrackDto(id = 4, title = "Adrián Campos", artist = DeezerArtistDto(10, "Alguien Más")),
            ))
            else -> error(method)
        } })
        assertEquals(listOf("1", "2", "3").map { "deezer:$it" }, repository.artistSongs("7").map { it.id })
    }

    @Test fun failingLaterPageDoesNotEraseEarlierReleases() = runTest {
        val repository = DeezerCatalogRepositoryImpl(api { method, args -> when (method) {
            "artistAlbums" -> if (args[2] == 0) DeezerAlbumListResponse(listOf(DeezerAlbumFullDto(id = 9)), total = 200)
                else throw java.io.IOException("network lost")
            else -> error(method)
        } })
        assertEquals(listOf("9"), repository.artistAlbums("7").map { it.id })
    }
}
