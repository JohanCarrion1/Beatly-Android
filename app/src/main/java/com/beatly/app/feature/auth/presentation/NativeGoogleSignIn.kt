package com.beatly.app.feature.auth.presentation

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.beatly.app.core.data.auth.SupabaseAuth
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest

sealed interface NativeGoogleResult {
    data class Token(val idToken: String, val rawNonce: String) : NativeGoogleResult
    data object Cancelled : NativeGoogleResult

    /** El inicio nativo no está disponible o no está bien configurado: se usa el del navegador. */
    data object Unavailable : NativeGoogleResult
}

/** El selector de cuentas de Google dentro de la app (Credential Manager), sin abrir el navegador. */
object NativeGoogleSignIn {

    suspend fun request(context: Context, webClientId: String): NativeGoogleResult {
        if (webClientId.isBlank()) return NativeGoogleResult.Unavailable
        val rawNonce = SupabaseAuth.randomVerifier()
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            // Google recibe el nonce con SHA-256 (hex); Supabase recibe el original y los compara.
            .setNonce(sha256Hex(rawNonce))
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(context).getCredential(context, request).credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                NativeGoogleResult.Token(GoogleIdTokenCredential.createFrom(credential.data).idToken, rawNonce)
            } else {
                NativeGoogleResult.Unavailable
            }
        } catch (cancelled: GetCredentialCancellationException) {
            NativeGoogleResult.Cancelled
        } catch (other: GetCredentialException) {
            NativeGoogleResult.Unavailable
        } catch (other: RuntimeException) {
            NativeGoogleResult.Unavailable
        }
    }

    internal fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
