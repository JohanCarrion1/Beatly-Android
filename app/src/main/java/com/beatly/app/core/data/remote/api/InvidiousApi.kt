package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.InvidiousSearchItem
import com.beatly.app.core.data.remote.dto.InvidiousVideo
import retrofit2.http.GET
import retrofit2.http.Query
import retrofit2.http.Url

interface InvidiousApi {

    @GET
    suspend fun search(
        @Url url: String,
        @Query("q") query: String,
        @Query("type") type: String,
        @Query("filter") filter: String?,
        @Query("page") page: Int?,
    ): List<InvidiousSearchItem>

    @GET
    suspend fun streams(@Url url: String): InvidiousVideo
}
