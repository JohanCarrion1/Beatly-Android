package com.beatly.app.core.data.sync

import com.beatly.app.core.data.auth.SupabaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    val album: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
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

    suspend fun likes(userId: String): List<CloudLike> = get(
        userId, "liked_tracks", "track_id,track,liked_at", "track_id", CloudLike.serializer(),
    )

    suspend fun playlists(userId: String): List<CloudPlaylist> = get(
        userId, "playlists", "created_at,name,tracks", "created_at", CloudPlaylist.serializer(),
    )

    suspend fun upsertLikes(userId: String, rows: List<CloudLike>) {
        for (batch in rows.chunked(100)) {
            upsert(
                userId, "liked_tracks", "track_id",
                json.encodeToString(ListSerializer(CloudLike.serializer()), batch.map { it.copy(userId = userId) }),
                batch.map { it.trackId },
            )
        }
    }

    suspend fun upsertPlaylists(userId: String, rows: List<CloudPlaylist>) {
        for (batch in rows.chunked(12)) {
            upsert(
                userId, "playlists", "created_at",
                json.encodeToString(ListSerializer(CloudPlaylist.serializer()), batch.map { it.copy(userId = userId) }),
                batch.map { it.createdAt.toString() },
            )
        }
    }

    suspend fun deleteLikes(userId: String, trackIds: Collection<String>) {
        for (batch in trackIds.chunked(80)) {
            delete(userId, "liked_tracks", "track_id", batch.joinToString(",") { id ->
                "\"" + id.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            })
        }
    }

    suspend fun deletePlaylists(userId: String, createdAt: Collection<Long>) {
        for (batch in createdAt.chunked(80)) {
            delete(userId, "playlists", "created_at", batch.joinToString(","))
        }
    }

    private suspend fun <T> get(
        userId: String,
        table: String,
        columns: String,
        orderBy: String,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): List<T> = buildList {
        // Supabase may enforce a server-side row limit. Never treat unreturned rows as deleted.
        do {
            val url = tableUrl(table).addQueryParameter("user_id", "eq.$userId")
                .addQueryParameter("select", columns).addQueryParameter("order", "$orderBy.asc")
                .addQueryParameter("limit", "500").addQueryParameter("offset", size.toString()).build()
            val body = send(userId) { Request.Builder().url(url).header("Cache-Control", "no-cache").get() }
            val page = json.decodeFromString(ListSerializer(serializer), body)
            addAll(page)
        } while (page.isNotEmpty())
    }

    private fun tableUrl(table: String) = "$base/rest/v1/$table".toHttpUrl().newBuilder()

    private suspend fun upsert(userId: String, table: String, key: String, body: String, expected: List<String>) {
        val url = tableUrl(table).addQueryParameter("on_conflict", "user_id,$key")
            .addQueryParameter("select", key).build()
        val result = send(userId) {
            Request.Builder().url(url)
                .header("Prefer", "resolution=merge-duplicates,return=representation")
                .post(body.toRequestBody("application/json".toMediaType()))
        }
        val saved = json.parseToJsonElement(result).jsonArray.mapNotNull { it.jsonObject[key]?.jsonPrimitive?.content }
        if (saved.toSet() != expected.toSet()) throw SyncException("Supabase no confirmó todos los cambios")
    }

    private suspend fun delete(userId: String, table: String, column: String, values: String) {
        val url = tableUrl(table).addQueryParameter("user_id", "eq.$userId")
            .addQueryParameter(column, "in.($values)").build()
        send(userId) { Request.Builder().url(url).delete() }
    }

    /** Pide el token, envía y, si Supabase dice que caducó, renueva una vez y reintenta. */
    private suspend fun send(userId: String, build: () -> Request.Builder): String = withContext(Dispatchers.IO) {
        var token = auth.accessToken(expectedUserId = userId) ?: throw SyncException("Inicia sesión con Google para sincronizar")
        var retried = false
        while (true) {
            val request = build().header("Authorization", "Bearer $token").header("apikey", apiKey).build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> return@withContext text
                    response.code == 401 && !retried -> {
                        retried = true
                        token = auth.accessToken(forceRefresh = true, expectedUserId = userId)
                            ?: throw SyncException("La sesión caducó. Vuelve a iniciar sesión con Google")
                    }
                    response.code >= 500 -> throw IOException("Supabase ${response.code}")
                    else -> {
                        val code = runCatching { json.parseToJsonElement(text).jsonObject["code"]?.jsonPrimitive?.content }.getOrNull()
                        throw SyncException("Supabase rechazó la sincronización (${code ?: response.code})")
                    }
                }
            }
        }
        @Suppress("UNREACHABLE_CODE") ""
    }
}
