package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.PixabayBootstrapResponse
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

interface PixabayApi {

    @GET("music/search/{query}/")
    suspend fun searchMusicPage(
        @Path("query") query: String,
        @Query("page") page: Int?,
        @Header("User-Agent") userAgent: String,
        @Header("Accept") accept: String,
    ): ResponseBody

    @GET
    suspend fun getBootstrap(
        @Url url: String,
        @Header("User-Agent") userAgent: String,
        @Header("Accept") accept: String,
        @Header("Referer") referer: String,
    ): PixabayBootstrapResponse
}
