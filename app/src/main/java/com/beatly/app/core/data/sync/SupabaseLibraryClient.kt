package com.beatly.app.core.data.sync

import com.beatly.app.core.data.auth.SupabaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
data class CloudTrack(
    val id: String,
    val title: String,
    val artist: String,
    val audioUrl: String = "",
    val artworkUrl: String? = null,
    val durationSeconds: Int? = null,
    val source: String,
)

@Serializable
data class CloudLike(
    @SerialName("user_id") val userId: String? = null,
    @SerialName("track_id") val trackId: String,
    val track: CloudTrack,
    @SerialName("liked_at") val likedAt: Long,
)

@Serializable
data class CloudPlaylist(
    @SerialName("user_id") val userId: String? = null,
    @SerialName("created_at") val createdAt: Long,
    val name: String,
    val tracks: List<CloudTrack> = emptyList(),
)

class SyncException(message: String) : Exception(message)

/** Las tablas liked_tracks y playlists del proyecto de Supabase, vía su API REST (cada usuario ve solo lo suyo). */
class SupabaseLibraryClient(
    private val client: OkHttpClient,
    baseUrl: String,
    private val apiKey: String,
    private val auth: SupabaseAuth,
) {
    private val base = baseUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

    suspend fun likes(): List<CloudLike> = json.decodeFromString(
        ListSerializer(CloudLike.serializer()),
        get("liked_tracks", "track_id,track,liked_at"),
    )

    suspend fun playlists(): List<CloudPlaylist> = json.decodeFromString(
        ListSerializer(CloudPlaylist.serializer()),
        get("playlists", "created_at,name,tracks"),
    )

    suspend fun upsertLikes(rows: List<CloudLike>) {
        if (rows.isNotEmpty()) upsert("liked_tracks", "user_id,track_id", json.encodeToString(ListSerializer(CloudLike.serializer()), rows))
    }

    suspend fun upsertPlaylists(rows: List<CloudPlaylist>) {
        if (rows.isNotEmpty()) upsert("playlists", "user_id,created_at", json.encodeToString(ListSerializer(CloudPlaylist.serializer()), rows))
    }

    suspend fun deleteLikes(trackIds: Collection<String>) {
        if (trackIds.isNotEmpty()) delete("liked_tracks", "track_id", trackIds.joinToString(",") { "\"${it.replace("\"", "")}\"" })
    }

    suspend fun deletePlaylists(createdAt: Collection<Long>) {
        if (createdAt.isNotEmpty()) delete("playlists", "created_at", createdAt.joinToString(","))
    }

    private suspend fun get(table: String, columns: String): String {
        val url = "$base/rest/v1/$table".toHttpUrl().newBuilder()
            .addQueryParameter("select", columns).addQueryParameter("limit", "10000").build()
        return send { token -> Request.Builder().url(url).header("Authorization", "Bearer $token").header("Cache-Control", "no-cache").get() }
    }

    private suspend fun upsert(table: String, conflict: String, body: String) {
        val url = "$base/rest/v1/$table".toHttpUrl().newBuilder().addQueryParameter("on_conflict", conflict).build()
        send { token ->
            Request.Builder().url(url).header("Authorization", "Bearer $token")
                .header("Prefer", "resolution=merge-duplicates,return=minimal")
                .post(body.toRequestBody("application/json".toMediaType()))
        }
    }

    private suspend fun delete(table: String, column: String, values: String) {
        val url = "$base/rest/v1/$table".toHttpUrl().newBuilder().addQueryParameter(column, "in.($values)").build()
        send { token -> Request.Builder().url(url).header("Authorization", "Bearer $token").delete() }
    }

    /** Pide el token, envía y, si Supabase dice que caducó, renueva una vez y reintenta. */
    private suspend fun send(build: (String) -> Request.Builder): String = withContext(Dispatchers.IO) {
        var token = auth.accessToken() ?: throw SyncException("Inicia sesión con Google para sincronizar")
        var retried = false
        while (true) {
            val request = build(token).header("apikey", apiKey).build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> return@withContext text
                    response.code == 401 && !retried -> {
                        retried = true
                        token = auth.accessToken(forceRefresh = true)
                            ?: throw SyncException("La sesión caducó. Vuelve a iniciar sesión con Google")
                    }
                    response.code >= 500 -> throw IOException("Supabase ${response.code}")
                    else -> throw SyncException("Supabase respondió ${response.code}: ${text.take(120)}")
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") ""
    }
}
