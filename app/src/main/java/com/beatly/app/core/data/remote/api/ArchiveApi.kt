package com.beatly.app.core.data.remote.api

import com.beatly.app.core.data.remote.dto.ArchiveMetadataResponse
import com.beatly.app.core.data.remote.dto.ArchiveSearchResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface ArchiveApi {

    @GET("advancedsearch.php")
    suspend fun search(
        @Query("q") query: String,
        @Query("fl[]") fields: List<String>,
        @Query("rows") rows: Int,
        @Query("page") page: Int,
        @Query("output") output: String = "json",
    ): ArchiveSearchResponse

    @GET("metadata/{identifier}")
    suspend fun metadata(@Path("identifier") identifier: String): ArchiveMetadataResponse
}
