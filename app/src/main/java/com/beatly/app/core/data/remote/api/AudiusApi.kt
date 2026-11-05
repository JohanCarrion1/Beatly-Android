package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.AudiusSearchResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface AudiusApi {

    @GET("v1/tracks/search")
    suspend fun search(
        @Query("query") query: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int?,
        @Query("app_name") appName: String,
    ): AudiusSearchResponse
}
