package com.beatly.app.core.domain.util

import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogArtworkTest {
    private val catalogue = Track("deezer:1", "Brisa", "Grupo Demo", "", TrackSource.DEEZER,
        artworkUrl = "https://example.com/album.jpg", durationSeconds = 180, albumId = "12")
    private val upload = Track("invidious:abcdefghijk", "Grupo Demo - Brisa (Video Oficial)", "Grupo Demo - Topic", "", TrackSource.INVIDIOUS,
        artworkUrl = "https://example.com/video.jpg", durationSeconds = 182)

    @Test fun replacesVideoThumbnailForVerifiedRecording() {
        assertEquals(catalogue.artworkUrl, CatalogArtwork.enrich(listOf(upload, catalogue)).first().artworkUrl)
    }

    @Test fun keepsOriginalArtworkForAnotherVersionOrArtist() {
        val disagreements = listOf(
            upload.copy(title = "Brisa (En vivo)"),
            upload.copy(durationSeconds = 100),
            upload.copy(artist = "Otra banda"),
            upload.copy(durationSeconds = null),
        )
        disagreements.forEach { other ->
            assertEquals(other, CatalogArtwork.enrich(listOf(other, catalogue)).first())
        }
    }

    @Test fun doesNotGuessBetweenDifferentReleases() {
        val second = catalogue.copy(id = "deezer:2", albumId = "34", artworkUrl = "https://example.com/other.jpg")
        assertEquals(upload, CatalogArtwork.enrich(listOf(upload, catalogue, second)).first())
        assertEquals(second.artworkUrl, CatalogArtwork.enrich(listOf(upload.copy(albumId = "34"), catalogue, second)).first().artworkUrl)
    }
}
