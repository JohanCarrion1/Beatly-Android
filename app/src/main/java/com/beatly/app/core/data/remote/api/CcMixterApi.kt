package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.CcMixterUploadDto
import retrofit2.http.GET
import retrofit2.http.Query

interface CcMixterApi {

    @GET("api/query")
    suspend fun query(
        @Query("f") format: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int?,
        @Query("search") search: String?,
    ): List<CcMixterUploadDto>
}
