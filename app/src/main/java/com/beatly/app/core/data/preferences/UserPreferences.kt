package com.beatly.app.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.beatly.app.core.domain.model.TrackSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class UserPreferences(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json { ignoreUnknownKeys = true }

    val email: Flow<String?> = dataStore.data.map { it[KEY_EMAIL] }

    val displayName: Flow<String?> = dataStore.data.map { it[KEY_DISPLAY_NAME] }

    val photoUrl: Flow<String?> = dataStore.data.map { it[KEY_PHOTO_URL] }

    val shuffleEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_SHUFFLE] ?: false }

    val repeatMode: Flow<Int> = dataStore.data.map { it[KEY_REPEAT] ?: 0 }

    val lastQueue: Flow<String?> = dataStore.data.map { it[KEY_LAST_QUEUE] }

    val recentTracks: Flow<List<RecentTrack>> = dataStore.data
        .map { it[KEY_RECENT] }
        .distinctUntilChanged()
        .map { it.toRecentTracks() }

    /** Music sources the user has enabled. Defaults to all sources. */
    val enabledSources: Flow<Set<TrackSource>> = dataStore.data.map { prefs ->
        prefs[KEY_ENABLED_SOURCES].toSourceSet()
    }

    val invidiousInstances: Flow<String> =
        dataStore.data.map { it[KEY_INVIDIOUS_INSTANCES].orEmpty() }

    val jamendoClientId: Flow<String> = dataStore.data.map { it[KEY_JAMENDO_CLIENT_ID].orEmpty() }

    /** Result of the last connectivity probe against the full-audio providers. */
    val audiusReachable: Flow<Boolean> = dataStore.data.map { it[KEY_AUDIUS_OK] ?: true }

    val pipedReachable: Flow<Boolean> = dataStore.data.map { it[KEY_PIPED_OK] ?: true }

    val newPipeReachable: Flow<Boolean> = dataStore.data.map { it[KEY_NEWPIPE_OK] ?: true }

    suspend fun setAudioSourceStatus(audiusOk: Boolean, pipedOk: Boolean, newPipeOk: Boolean) {
        dataStore.edit {
            it[KEY_AUDIUS_OK] = audiusOk
            it[KEY_PIPED_OK] = pipedOk
            it[KEY_NEWPIPE_OK] = newPipeOk
        }
    }

    suspend fun enabledSourcesSnapshot(): Set<TrackSource> = enabledSources.first()

    suspend fun invidiousInstancesSnapshot(): String = invidiousInstances.first()

    suspend fun jamendoClientIdSnapshot(): String = jamendoClientId.first()

    suspend fun setShuffle(enabled: Boolean) {
        dataStore.edit { it[KEY_SHUFFLE] = enabled }
    }

    suspend fun setRepeat(mode: Int) {
        dataStore.edit { it[KEY_REPEAT] = mode }
    }

    suspend fun setLastQueue(value: String?) {
        dataStore.edit {
            if (value.isNullOrBlank()) it.remove(KEY_LAST_QUEUE) else it[KEY_LAST_QUEUE] = value
        }
    }

    suspend fun recordListen(track: RecentTrack, playedAt: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_RECENT].toRecentTracks()
            val previous = current.firstOrNull { it.id == track.id }
            val count = previous?.playCount?.coerceAtMost(Int.MAX_VALUE - 1) ?: 0
            val entry = track.copy(lastPlayedAt = playedAt, playCount = count + 1)
            val updated = (listOf(entry) + current.filterNot { it.id == track.id }).take(MAX_RECENT)
            prefs[KEY_RECENT] = json.encodeToString(updated)
        }
    }

    suspend fun clearListeningHistory() {
        dataStore.edit { it.remove(KEY_RECENT) }
    }

    private fun String?.toRecentTracks(): List<RecentTrack> =
        this?.let {
            runCatching { json.decodeFromString<List<RecentTrack>>(it) }.getOrDefault(emptyList())
        } ?: emptyList()

    private fun String?.toSourceSet(): Set<TrackSource> {
        if (isNullOrBlank()) return TrackSource.entries.toSet()
        return split(",")
            .mapNotNull { name -> TrackSource.entries.firstOrNull { it.name == name.trim() } }
            .toSet()
    }

    suspend fun setSourceEnabled(source: TrackSource, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_ENABLED_SOURCES].toSourceSet()
            val updated = if (enabled) current + source else current - source
            prefs[KEY_ENABLED_SOURCES] = updated.joinToString(",") { it.name }
        }
    }

    suspend fun setInvidiousInstances(value: String) {
        dataStore.edit { it[KEY_INVIDIOUS_INSTANCES] = value.trim() }
    }

    suspend fun setJamendoClientId(value: String) {
        dataStore.edit { it[KEY_JAMENDO_CLIENT_ID] = value.trim() }
    }

    private companion object {
        val KEY_EMAIL = stringPreferencesKey("auth_email")
        val KEY_DISPLAY_NAME = stringPreferencesKey("auth_display_name")
        val KEY_PHOTO_URL = stringPreferencesKey("auth_photo_url")
        val KEY_SHUFFLE = booleanPreferencesKey("player_shuffle")
        val KEY_REPEAT = intPreferencesKey("player_repeat")
        val KEY_LAST_QUEUE = stringPreferencesKey("player_last_queue")
        val KEY_RECENT = stringPreferencesKey("player_recent")
        val KEY_ENABLED_SOURCES = stringPreferencesKey("sources_enabled")
        val KEY_AUDIUS_OK = booleanPreferencesKey("audio_source_audius_ok")
        val KEY_PIPED_OK = booleanPreferencesKey("audio_source_piped_ok")
        val KEY_NEWPIPE_OK = booleanPreferencesKey("audio_source_newpipe_ok")
        val KEY_INVIDIOUS_INSTANCES = stringPreferencesKey("source_invidious_instances")
        val KEY_JAMENDO_CLIENT_ID = stringPreferencesKey("source_jamendo_client_id")
        const val MAX_RECENT = 100
    }
}
