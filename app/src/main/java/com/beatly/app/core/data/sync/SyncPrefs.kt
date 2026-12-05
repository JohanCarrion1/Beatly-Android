package com.beatly.app.core.data.sync

import android.content.Context
import com.beatly.app.core.data.auth.TokenStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Lo sincronizado la última vez, para saber qué se borró en cada lado. */
@Serializable
data class SyncBase(
    val userId: String? = null,
    val likes: Map<String, String> = emptyMap(),
    val playlists: Map<String, String> = emptyMap(),
)

interface SyncBaseStore {
    fun load(): SyncBase
    fun save(base: SyncBase)
}

class PrefsTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("beatly_session", Context.MODE_PRIVATE)
    override fun load(): String? = prefs.getString("tokens", null)
    override fun save(value: String?) {
        prefs.edit().apply { if (value == null) remove("tokens") else putString("tokens", value) }.apply()
    }
}

class PrefsSyncBaseStore(context: Context) : SyncBaseStore {
    private val prefs = context.getSharedPreferences("beatly_sync", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(): SyncBase =
        prefs.getString("base", null)?.let { runCatching { json.decodeFromString<SyncBase>(it) }.getOrNull() }
            ?: SyncBase()

    override fun save(base: SyncBase) {
        prefs.edit().putString("base", json.encodeToString(base)).apply()
    }
}
