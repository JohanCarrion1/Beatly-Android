package com.beatly.app.core.recommendation

import com.beatly.app.core.data.preferences.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class DataStoreTasteStore(private val preferences: UserPreferences) : TasteStore {
    private val json = Json { ignoreUnknownKeys = true }

    override val profile: Flow<TasteProfile> = preferences.tasteProfile.map(::decode)

    override suspend fun update(change: (TasteProfile) -> TasteProfile) {
        preferences.updateTasteProfile { json.encodeToString(change(decode(it))) }
    }

    private fun decode(raw: String?): TasteProfile =
        raw?.let { runCatching { json.decodeFromString<TasteProfile>(it) }.getOrNull() } ?: TasteProfile()
}
