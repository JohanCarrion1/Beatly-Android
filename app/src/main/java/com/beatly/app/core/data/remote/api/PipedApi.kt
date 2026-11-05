package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.PipedSearchResponse
import com.beatly.app.core.data.remote.dto.PipedStreamResponse
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

interface PipedApi {

    @GET
    suspend fun search(
        @Url url: String,
        @Query("q") query: String,
        @Query("filter") filter: String?,
    ): PipedSearchResponse

    @GET
    suspend fun streams(@Url url: String): PipedStreamResponse
}
