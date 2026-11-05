package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.JamendoResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface JamendoApi {

    @GET("v3.0/tracks/")
    suspend fun tracks(
        @Query("client_id") clientId: String,
        @Query("format") format: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int?,
        @Query("search") search: String?,
        @Query("order") order: String?,
        @Query("audioformat") audioFormat: String,
        @Query("imagesize") imageSize: Int,
    ): JamendoResponse
}
