package com.beatly.app.core.data.auth

import android.content.Context

/** Sobrevive si Android cierra la app mientras el usuario inicia sesión en el navegador. */
class PrefsVerifierStore(context: Context) : VerifierStore {
    private val prefs = context.getSharedPreferences("beatly_auth", Context.MODE_PRIVATE)

    override fun load(): String? = prefs.getString(KEY, null)

    override fun save(value: String?) {
        prefs.edit().apply { if (value == null) remove(KEY) else putString(KEY, value) }.apply()
    }

    private companion object {
        const val KEY = "pkce_verifier"
    }
}
