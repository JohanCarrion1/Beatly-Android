package com.beatly.app.core.data.remote.api

import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/** Public iTunes catalogue lookup. Only recording identifiers and credits are decoded. */
internal interface AppleMusicMetadataApi {
    @GET("search?media=music&entity=song&attribute=artistTerm&limit=100")
    suspend fun searchArtistTracks(@Query("term") artist: String, @Query("country") country: String): AppleTrackSearch
}

@Serializable
internal data class AppleTrackSearch(val results: List<AppleRecording> = emptyList())

@Serializable
internal data class AppleRecording(
    val artistId: Long? = null,
    val artistName: String? = null,
    val trackName: String? = null,
    val trackTimeMillis: Long? = null,
)
