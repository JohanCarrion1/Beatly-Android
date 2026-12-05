package com.beatly.app.core.data.auth

import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
) {
    private val baseUrl = baseUrl.trim().trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }
    private val _status = MutableStateFlow<AuthStatus>(AuthStatus.Idle)
    val status: StateFlow<AuthStatus> = _status.asStateFlow()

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
                    val account = withContext(Dispatchers.IO) { exchange(code, verifier) }
                    sessionManager.logInWithGoogle(account.displayName, account.email, account.photoUrl)
                    _status.value = AuthStatus.Idle
                } catch (failure: AuthException) {
                    _status.value = AuthStatus.Failed(failure.message.orEmpty())
                } catch (failure: java.io.IOException) {
                    _status.value = AuthStatus.Failed("Sin conexión. Revisa tu internet e inténtalo de nuevo")
                }
            }
        }
    }

    class AuthException(message: String) : Exception(message)

    data class Account(val displayName: String, val email: String, val photoUrl: String?)

    private fun exchange(code: String, verifier: String): Account {
        val body = JsonObject(
            mapOf("auth_code" to JsonPrimitive(code), "code_verifier" to JsonPrimitive(verifier)),
        ).toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url("$baseUrl/auth/v1/token?grant_type=pkce")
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
            return parseAccount(text) ?: throw AuthException("La cuenta de Google no trae un correo")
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
