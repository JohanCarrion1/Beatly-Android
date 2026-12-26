package com.beatly.app.core.data.repository

import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistPortraitsTest {
    private val hash = "0123456789abcdef0123456789abcdef"
    private val other = "123456789abcdef00123456789abcdef"
    private fun cdn(type: String, asset: String, size: String) =
        "https://e-cdns-images.dzcdn.net/images/$type/$asset/$size.jpg"

    @Test
    fun detectsAlbumArtEvenWhenTheCatalogueUsesAnArtistUrlAndDifferentDimensions() {
        val disguisedCover = cdn("artist", hash, "1000x1000")
        val album = cdn("cover", hash, "250x250")

        assertNull(ArtistPortraits.distinctArtistPicture(disguisedCover, listOf(album)))
        assertNull(ArtistPortraits.distinctArtistPicture(album, listOf(cdn("cover", other, "500x500"))))
        assertNull(ArtistPortraits.distinctArtistPicture(disguisedCover, emptyList()))
        assertEquals(disguisedCover, ArtistPortraits.distinctArtistPicture(disguisedCover, listOf(cdn("cover", other, "500x500"))))
    }

    @Test
    fun onlyUsesChannelPortraitOrAnEmptyPlaceholderWhenTheSuppliedImageIsAnAlbum() = runTest {
        val cover = cdn("cover", hash, "250x250")
        val artist = Artist("7", "Adrián Campos", cdn("artist", hash, "1000x1000"))
        val releases = listOf(Album("1", "A la Desesperada", coverUrl = cover))
        var requests = 0
        val photos = ArtistPortraits { _, _ ->
            requests++
            "https://yt3.googleusercontent.com/channel-avatar"
        }
        assertEquals("https://yt3.googleusercontent.com/channel-avatar",
            photos.resolve(artist, popular = { emptyList() }, releases = { releases }))
        assertEquals("https://yt3.googleusercontent.com/channel-avatar",
            photos.resolve(artist, popular = { emptyList() }, releases = { releases }))
        assertEquals(1, requests)

        assertNull(ArtistPortraits { _, _ -> null }.resolve(artist, popular = { emptyList() }, releases = { releases }))
    }
}
