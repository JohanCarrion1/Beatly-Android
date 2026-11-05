package com.beatly.app.core.data.remote.api

import kotlinx.serialization.json.JsonElement
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Url

interface UppbeatApi {

    @GET
    suspend fun search(
        @Url url: String,
        @Query("query") query: String,
        @Query("q") q: String,
        @Query("page") page: Int?,
        @Header("Authorization") authorization: String?,
        @Header("User-Agent") userAgent: String,
        @Header("Accept") accept: String,
    ): JsonElement
}
