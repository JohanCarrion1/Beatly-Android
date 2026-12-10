package com.beatly.app.core.data.auth

import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Guarda el código secreto del inicio de sesión mientras el usuario está en el navegador. */
interface VerifierStore {
    fun load(): String?
    fun save(value: String?)
}

/** Guarda la sesión de Supabase (tokens) para poder usar la base de datos sin volver a iniciar sesión. */
interface TokenStore {
    fun load(): String?
    fun save(value: String?)
}

class MemoryTokenStore : TokenStore {
    private var value: String? = null
    override fun load() = value
    override fun save(value: String?) { this.value = value }
}

@Serializable
data class SessionTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    val userId: String,
)

sealed interface AuthStatus {
    data object Idle : AuthStatus
    data object Working : AuthStatus
    data class Failed(val message: String) : AuthStatus
}

/**
 * Inicio de sesión con Google a través de Supabase (flujo OAuth con PKCE): se abre el navegador,
 * Google autentica, Supabase vuelve a la app con un código (`beatly://auth-callback?code=...`) y
 * ese código se cambia por los datos de la cuenta. La app no guarda contraseñas ni claves secretas.
 */
class SupabaseAuth(
    private val client: OkHttpClient,
    baseUrl: String,
    private val apiKey: String,
    private val sessionManager: SessionManager,
    private val verifiers: VerifierStore,
    private val scope: CoroutineScope,
    private val tokens: TokenStore = MemoryTokenStore(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }
    private val _status = MutableStateFlow<AuthStatus>(AuthStatus.Idle)
    val status: StateFlow<AuthStatus> = _status.asStateFlow()

    private val sessionLock = Mutex()
    private val _hasSession = MutableStateFlow(readTokens() != null)
    private val _activeUser = MutableStateFlow(readTokens()?.userId)
    val activeUser: StateFlow<String?> = _activeUser.asStateFlow()

    /** True cuando hay una sesión de Supabase guardada (iniciaste con Google en esta versión). */
    val hasSession: StateFlow<Boolean> = _hasSession.asStateFlow()

    val userId: String? get() = readTokens()?.userId

    init {
        // Al cerrar sesión se olvidan los tokens.
        scope.launch {
            combine(sessionManager.isReady, sessionManager.isLoggedIn) { ready, logged -> ready && !logged }
                .collect { loggedOut ->
                    if (loggedOut) sessionLock.withLock {
                        if (sessionManager.isReady.value && !sessionManager.isLoggedIn.value) storeTokens(null)
                    }
                }
        }
    }

    private fun readTokens(): SessionTokens? =
        tokens.load()?.let { runCatching { json.decodeFromString<SessionTokens>(it) }.getOrNull() }

    private fun storeTokens(value: SessionTokens?) {
        tokens.save(value?.let { json.encodeToString(it) })
        _hasSession.value = value != null
        _activeUser.value = value?.userId
    }

    /**
     * Un token de acceso válido para la base de datos (se renueva solo cuando va a caducar), o null
     * si no hay sesión, caducó del todo o no hay conexión para renovarla.
     */
    suspend fun accessToken(forceRefresh: Boolean = false, expectedUserId: String? = null): String? = sessionLock.withLock {
        val current = readTokens() ?: return null
        if (expectedUserId != null && current.userId != expectedUserId) return null
        if (!forceRefresh && current.expiresAtMs - 60_000 > clock()) return current.accessToken
        try {
            withContext(Dispatchers.IO) { refresh(current) }?.also { storeTokens(it) }?.accessToken
                ?: run { storeTokens(null); null }
        } catch (offline: java.io.IOException) {
            if (expectedUserId != null) throw offline
            null
        }
    }

    private fun refresh(current: SessionTokens): SessionTokens? {
        val body = JsonObject(mapOf("refresh_token" to JsonPrimitive(current.refreshToken)))
            .toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$baseUrl/auth/v1/token?grant_type=refresh_token")
            .header("apikey", apiKey).post(body).build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code in 400..403) return null
            if (!response.isSuccessful) throw java.io.IOException("Supabase ${response.code}")
            return parseTokens(text, clock())
        }
    }

    val isConfigured: Boolean get() = baseUrl.startsWith("https://") && apiKey.isNotBlank()

    fun reportFailure(message: String) {
        _status.value = AuthStatus.Failed(message)
    }

    /** La dirección que hay que abrir en el navegador, o null (con el motivo en [status]) si no se puede. */
    fun startUrl(): String? {
        if (!isConfigured) {
            reportFailure("El inicio de sesión con Google no está configurado en esta versión")
            return null
        }
        val verifier = randomVerifier()
        verifiers.save(verifier)
        _status.value = AuthStatus.Idle
        return "$baseUrl/auth/v1/authorize?provider=google" +
            "&redirect_to=${encode(REDIRECT_URL)}" +
            "&code_challenge=${challengeFor(verifier)}&code_challenge_method=s256"
    }

    fun isCallback(url: String?): Boolean = url != null && url.startsWith(REDIRECT_URL)

    /** Procesa la vuelta del navegador sin bloquear a quien la llama. */
    fun handleCallback(url: String) {
        scope.launch { complete(url) }
    }

    suspend fun complete(url: String) {
        val params = paramsOf(url)
        val error = params["error_description"] ?: params["error"]
        val denied = listOf(params["error"], params["error_code"], error).any { it?.contains("denied", true) == true }
        val code = params["code"]
        val verifier = verifiers.load()
        verifiers.save(null)
        when {
            error != null -> _status.value = AuthStatus.Failed(
                if (denied) "Cancelaste el inicio de sesión" else error.take(140),
            )
            code.isNullOrBlank() -> _status.value = AuthStatus.Failed("Google no devolvió un código de acceso")
            verifier == null -> _status.value = AuthStatus.Failed("La sesión caducó. Vuelve a tocar «Continuar con Google»")
            else -> {
                _status.value = AuthStatus.Working
                try {
                    finish(withContext(Dispatchers.IO) { exchange(code, verifier) })
                } catch (failure: AuthException) {
                    _status.value = AuthStatus.Failed(failure.message.orEmpty())
                } catch (failure: java.io.IOException) {
                    _status.value = AuthStatus.Failed("Sin conexión. Revisa tu internet e inténtalo de nuevo")
                }
            }
        }
    }

    /**
     * Inicio de sesión nativo: Google entrega un ID token (con [nonce] sin hashear) y Supabase lo
     * cambia por la sesión, igual que en el flujo del navegador.
     */
    suspend fun signInWithIdToken(idToken: String, nonce: String) {
        _status.value = AuthStatus.Working
        try {
            val body = JsonObject(
                mapOf(
                    "provider" to JsonPrimitive("google"),
                    "id_token" to JsonPrimitive(idToken),
                    "nonce" to JsonPrimitive(nonce),
                ),
            )
            finish(withContext(Dispatchers.IO) { tokenRequest("id_token", body) })
        } catch (failure: AuthException) {
            _status.value = AuthStatus.Failed(failure.message.orEmpty())
        } catch (failure: java.io.IOException) {
            _status.value = AuthStatus.Failed("Sin conexión. Revisa tu internet e inténtalo de nuevo")
        }
    }

    private suspend fun finish(result: Pair<Account, SessionTokens?>) {
        val (account, session) = result
        val valid = session ?: throw AuthException("Supabase no devolvió una sesión válida")
        sessionLock.withLock {
            sessionManager.logInWithGoogle(account.displayName, account.email, account.photoUrl)
            storeTokens(valid)
        }
        _status.value = AuthStatus.Idle
    }

    class AuthException(message: String) : Exception(message)

    data class Account(val displayName: String, val email: String, val photoUrl: String?)

    private fun exchange(code: String, verifier: String): Pair<Account, SessionTokens?> = tokenRequest(
        "pkce",
        JsonObject(mapOf("auth_code" to JsonPrimitive(code), "code_verifier" to JsonPrimitive(verifier))),
    )

    private fun tokenRequest(grantType: String, payload: JsonObject): Pair<Account, SessionTokens?> {
        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("$baseUrl/auth/v1/token?grant_type=$grantType")
            .header("apikey", apiKey)
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val reason = runCatching {
                    val root = json.parseToJsonElement(text).jsonObject
                    (root["msg"] ?: root["error_description"] ?: root["message"])?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                throw AuthException(reason?.take(140) ?: "Supabase rechazó el inicio de sesión (${response.code})")
            }
            val account = parseAccount(text) ?: throw AuthException("La cuenta de Google no trae un correo")
            return account to parseTokens(text, clock())
        }
    }

    companion object {
        const val REDIRECT_URL = "beatly://auth-callback"

        fun randomVerifier(): String {
            val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        }

        /** PKCE método S256: base64url(SHA-256(verifier)) sin relleno. */
        fun challengeFor(verifier: String): String = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

        /** Parámetros de `?a=b` y también de `#a=b`, que es donde Supabase puede ponerlos. */
        fun paramsOf(url: String): Map<String, String> {
            val uri = runCatching { URI(url) }.getOrNull() ?: return emptyMap()
            return listOfNotNull(uri.rawQuery, uri.rawFragment).flatMap { it.split('&') }
                .mapNotNull { pair ->
                    val index = pair.indexOf('=')
                    if (index <= 0) null else
                        decode(pair.substring(0, index)) to decode(pair.substring(index + 1))
                }.toMap()
        }

        fun parseTokens(responseBody: String, now: Long): SessionTokens? = runCatching {
            val root = Json.parseToJsonElement(responseBody).jsonObject
            fun text(key: String) = root[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            SessionTokens(
                accessToken = text("access_token")!!,
                refreshToken = text("refresh_token")!!,
                expiresAtMs = now + (root["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L) * 1000,
                userId = root["user"]!!.jsonObject["id"]!!.jsonPrimitive.content,
            )
        }.getOrNull()

        fun parseAccount(responseBody: String): Account? {
            val user = runCatching {
                Json.parseToJsonElement(responseBody).jsonObject["user"]?.jsonObject
            }.getOrNull() ?: return null
            val email = user["email"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } ?: return null
            val meta = user["user_metadata"] as? JsonObject
            fun meta(key: String) = meta?.get(key)?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            return Account(
                displayName = meta("full_name") ?: meta("name") ?: email.substringBefore('@'),
                email = email,
                photoUrl = (meta("avatar_url") ?: meta("picture"))?.takeIf { it.startsWith("https://") },
            )
        }

        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")
        private fun decode(text: String) = URLDecoder.decode(text, "UTF-8")
    }
}
