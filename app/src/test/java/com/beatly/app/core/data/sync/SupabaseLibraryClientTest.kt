package com.beatly.app.core.data.sync

import com.beatly.app.core.data.auth.MemoryTokenStore
import com.beatly.app.core.data.auth.SessionTokens
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.data.auth.VerifierStore
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseLibraryClientTest {
    @Test fun upsertUsesTheSignedInOwnerAndConfirmsThePlaylistAndLike() = testClient { server, client ->
        server.enqueue(MockResponse().setStatus("HTTP/1.1 201 Created").setBody("""[{"created_at":42}]"""))
        server.enqueue(MockResponse().setStatus("HTTP/1.1 201 Created").setBody("""[{"track_id":"song"}]"""))
        client.upsertPlaylists("owner", listOf(CloudPlaylist(userId = "wrong", createdAt = 42, name = "Cumbia")))
        client.upsertLikes("owner", listOf(CloudLike(trackId = "song",
            track = CloudTrack("song", "Tema", "Artista", source = "AUDIUS"), likedAt = 42)))

        val playlist = server.takeRequest()
        assertEquals("Bearer access", playlist.getHeader("Authorization"))
        assertEquals("user_id,created_at", playlist.requestUrl?.queryParameter("on_conflict"))
        assertEquals("resolution=merge-duplicates,return=representation", playlist.getHeader("Prefer"))
        val payload = Json.parseToJsonElement(playlist.body.readUtf8()).jsonArray.single().jsonObject
        assertEquals("owner", payload.getValue("user_id").jsonPrimitive.content)
        assertEquals("Cumbia", payload.getValue("name").jsonPrimitive.content)
        val like = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonArray.single().jsonObject
        assertEquals("owner", like.getValue("user_id").jsonPrimitive.content)
    }

    @Test fun readsUntilTheEndEvenWhenTheServerUsesASmallerPageSize() = testClient { server, client ->
        server.enqueue(MockResponse().setBody("""[{"created_at":21,"name":"Una"}]"""))
        server.enqueue(MockResponse().setBody("""[{"created_at":22,"name":"Dos"}]"""))
        server.enqueue(MockResponse().setBody("[]"))
        assertEquals(listOf("Una", "Dos"), client.playlists("owner").map { it.name })
        for (offset in 0..2) {
            val url = server.takeRequest().requestUrl!!
            assertEquals("eq.owner", url.queryParameter("user_id"))
            assertEquals(offset.toString(), url.queryParameter("offset"))
            assertEquals("created_at.asc", url.queryParameter("order"))
        }
    }

    @Test fun anUnacknowledgedWriteRemainsAnError() = testClient { server, client ->
        server.enqueue(MockResponse().setBody("[]"))
        val result = runCatching {
            client.upsertPlaylists("owner", listOf(CloudPlaylist(createdAt = 42, name = "Pendiente")))
        }
        assertTrue(result.exceptionOrNull() is SyncException)
    }

    private fun testClient(block: suspend (MockWebServer, SupabaseLibraryClient) -> Unit) = runBlocking {
        MockWebServer().use { server ->
            val scope = CoroutineScope(Dispatchers.Unconfined)
            try {
                val url = server.url("/").toString()
                val http = OkHttpClient()
                val tokens = MemoryTokenStore().apply { save(Json.encodeToString(SessionTokens("access", "refresh", Long.MAX_VALUE, "owner"))) }
                val auth = SupabaseAuth(http, url, "public", Session(), Verifier(), scope, tokens)
                block(server, SupabaseLibraryClient(http, url, "public", auth))
            } finally {
                scope.cancel()
            }
        }
    }

    private class Verifier : VerifierStore {
        override fun load(): String? = null
        override fun save(value: String?) = Unit
    }

    private class Session : SessionManager {
        override val isLoggedIn = MutableStateFlow(true)
        override val isReady = MutableStateFlow(true)
        override val email = MutableStateFlow<String?>(null)
        override val displayName = MutableStateFlow<String?>(null)
        override val photoUrl = MutableStateFlow<String?>(null)
        override suspend fun logIn(email: String) = Unit
        override suspend fun logInWithGoogle(displayName: String, email: String, photoUrl: String?) = Unit
        override suspend fun logOut() = Unit
    }
}
