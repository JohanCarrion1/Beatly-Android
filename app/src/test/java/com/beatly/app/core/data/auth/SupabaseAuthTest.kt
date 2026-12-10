package com.beatly.app.core.data.auth

import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseAuthTest {
    private class Store : VerifierStore {
        var value: String? = null
        override fun load() = value
        override fun save(value: String?) { this.value = value }
    }

    private class Session(loggedIn: Boolean = false) : SessionManager {
        var google: Triple<String, String, String?>? = null
        override val isLoggedIn: StateFlow<Boolean> = MutableStateFlow(loggedIn)
        override val isReady: StateFlow<Boolean> = MutableStateFlow(true)
        override val email: StateFlow<String?> = MutableStateFlow(null)
        override val displayName: StateFlow<String?> = MutableStateFlow(null)
        override val photoUrl: StateFlow<String?> = MutableStateFlow(null)
        override suspend fun logIn(email: String) = Unit
        override suspend fun logInWithGoogle(displayName: String, email: String, photoUrl: String?) {
            google = Triple(displayName, email, photoUrl)
        }
        override suspend fun logOut() = Unit
    }

    private fun auth(url: String, store: Store, session: Session) = SupabaseAuth(
        OkHttpClient(), url, "clave-publica", session, store, CoroutineScope(Dispatchers.Unconfined),
    )

    @Test fun challengeMatchesTheRfc7636Example() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            SupabaseAuth.challengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test fun startUrlAsksSupabaseForGoogleWithPkceAndStoresTheSecret() {
        val store = Store()
        val url = auth("https://abc.supabase.co/", store, Session()).startUrl()!!
        val params = SupabaseAuth.paramsOf(url)
        assertTrue(url.startsWith("https://abc.supabase.co/auth/v1/authorize?"))
        assertEquals("google", params["provider"])
        assertEquals("beatly://auth-callback", params["redirect_to"])
        assertEquals("s256", params["code_challenge_method"])
        assertEquals(SupabaseAuth.challengeFor(store.value!!), params["code_challenge"])
    }

    @Test fun notConfiguredExplainsItself() {
        val a = SupabaseAuth(OkHttpClient(), "", "", Session(), Store(), CoroutineScope(Dispatchers.Unconfined))
        assertNull(a.startUrl())
        assertTrue(a.status.value is AuthStatus.Failed)
    }

    @Test fun callbackCodeIsExchangedAndTheAccountSignsIn() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"x","refresh_token":"r","expires_in":3600,"user":{"id":"u-1","email":"juan@gmail.com","user_metadata":
                    {"full_name":"Juan Pérez","avatar_url":"https://lh3.googleusercontent.com/a"}}}""",
                ),
            )
            val store = Store().apply { value = "secreto" }
            val session = Session()
            // MockWebServer habla http: el intercambio no exige https, solo startUrl().
            val http = SupabaseAuth(OkHttpClient(), server.url("/").toString(), "clave", session, store, CoroutineScope(Dispatchers.Unconfined))
            http.complete("beatly://auth-callback?code=abc123")

            val request = server.takeRequest()
            assertEquals("/auth/v1/token?grant_type=pkce", request.path)
            assertEquals("clave", request.getHeader("apikey"))
            assertTrue(request.body.readUtf8().let { "\"auth_code\":\"abc123\"" in it && "\"code_verifier\":\"secreto\"" in it })
            assertEquals(Triple("Juan Pérez", "juan@gmail.com", "https://lh3.googleusercontent.com/a"), session.google)
            assertNull(store.value)
        }
    }

    @Test fun cancelledOrBrokenCallbacksShowAReadableError() = runBlocking {
        val session = Session()
        val store = Store().apply { value = "v" }
        val a = auth("https://abc.supabase.co", store, session)
        a.complete("beatly://auth-callback?error=access_denied&error_description=User+denied")
        assertEquals(AuthStatus.Failed("Cancelaste el inicio de sesión"), a.status.value)
        a.complete("beatly://auth-callback")
        assertTrue(a.status.value is AuthStatus.Failed)
        assertNull(session.google)
    }

    @Test fun accountWithoutPhotoOrNameFallsBackSensibly() {
        val account = SupabaseAuth.parseAccount("""{"user":{"email":"ana@gmail.com"}}""")!!
        assertEquals("ana", account.displayName)
        assertNull(account.photoUrl)
        assertNull(SupabaseAuth.parseAccount("""{"user":{}}"""))
    }

    @Test fun tokensAreParsedAndRefreshedWhenAboutToExpire() = runBlocking {
        val body = """{"access_token":"a1","refresh_token":"r1","expires_in":3600,"user":{"id":"u-1","email":"ana@gmail.com"}}"""
        val parsed = SupabaseAuth.parseTokens(body, 1_000)!!
        assertEquals(SessionTokens("a1", "r1", 1_000 + 3_600_000, "u-1"), parsed)
        assertNull(SupabaseAuth.parseTokens("""{"access_token":"a1"}""", 0))

        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody("""{"access_token":"a2","refresh_token":"r2","expires_in":3600,"user":{"id":"u-1"}}"""),
            )
            var now = 1_000L
            val tokens = MemoryTokenStore().apply {
                save("""{"accessToken":"a1","refreshToken":"r1","expiresAtMs":3601000,"userId":"u-1"}""")
            }
            val a = SupabaseAuth(
                OkHttpClient(), server.url("/").toString(), "clave", Session(loggedIn = true), Store(),
                CoroutineScope(Dispatchers.Unconfined), tokens, { now },
            )
            assertEquals("u-1", a.userId)
            assertEquals("a1", a.accessToken())          // todavía vale: no se pide nada
            assertEquals(0, server.requestCount)
            now = 3_600_000                               // a punto de caducar
            assertEquals("a2", a.accessToken())
            val request = server.takeRequest()
            assertEquals("/auth/v1/token?grant_type=refresh_token", request.path)
            assertTrue("\"refresh_token\":\"r1\"" in request.body.readUtf8())
            assertEquals("a2", a.accessToken())          // ya renovado
        }
    }

    @Test fun nativeIdTokenIsExchangedForASession() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"a1","refresh_token":"r1","expires_in":3600,
                    "user":{"id":"u-9","email":"juan@gmail.com","user_metadata":{"full_name":"Juan"}}}""",
                ),
            )
            val session = Session()
            val tokens = MemoryTokenStore()
            val a = SupabaseAuth(
                OkHttpClient(), server.url("/").toString(), "clave", session, Store(),
                CoroutineScope(Dispatchers.Unconfined), tokens,
            )
            a.signInWithIdToken("el-id-token", "el-nonce")
            val request = server.takeRequest()
            assertEquals("/auth/v1/token?grant_type=id_token", request.path)
            val sent = request.body.readUtf8()
            assertTrue("\"provider\":\"google\"" in sent && "\"id_token\":\"el-id-token\"" in sent && "\"nonce\":\"el-nonce\"" in sent)
            assertEquals("Juan", session.google?.first)
            assertEquals("u-9", a.userId)
        }
    }
}
