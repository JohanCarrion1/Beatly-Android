package com.beatly.app.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.beatly.app.core.domain.model.AudioQuality
import com.beatly.app.core.domain.model.AutomaticDownload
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

    /** Display name for the signed-in account (Google sessions only; email logins derive it). */
    val displayName: Flow<String?> = dataStore.data.map { it[KEY_DISPLAY_NAME] }

    /** Profile picture URL for the signed-in account, when the provider supplies one. */
    val photoUrl: Flow<String?> = dataStore.data.map { it[KEY_PHOTO_URL] }

    val authProvider: Flow<String?> = dataStore.data.map { it[KEY_AUTH_PROVIDER] }

    val isLoggedIn: Flow<Boolean> = dataStore.data.map { it[KEY_LOGGED_IN] ?: false }

    val shuffleEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_SHUFFLE] ?: false }

    val repeatMode: Flow<Int> = dataStore.data.map { it[KEY_REPEAT] ?: 0 }
    val playbackSpeed: Flow<Float> = dataStore.data.map { it[KEY_PLAYBACK_SPEED] ?: 1f }

    /** Keep playing similar music when the queue runs out. */
    val autoplayEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_AUTOPLAY] ?: true }

    val skipSilenceEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_SKIP_SILENCE] ?: false }

    val prefetchEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_PREFETCH] ?: true }

    val artworkColorsEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_ARTWORK_COLORS] ?: true }

    suspend fun setSkipSilence(enabled: Boolean) {
        dataStore.edit { it[KEY_SKIP_SILENCE] = enabled }
    }

    suspend fun setPrefetchEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_PREFETCH] = enabled }
    }

    suspend fun setArtworkColorsEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_ARTWORK_COLORS] = enabled }
    }

    val automaticDownload: Flow<AutomaticDownload> = dataStore.data.map { prefs ->
        AutomaticDownload.entries.firstOrNull { it.name == prefs[KEY_AUTOMATIC_DOWNLOAD] }
            ?: AutomaticDownload.INTERNAL
    }

    suspend fun setAutomaticDownload(mode: AutomaticDownload) {
        dataStore.edit { it[KEY_AUTOMATIC_DOWNLOAD] = mode.name }
    }

    val downloadQuality: Flow<AudioQuality> = dataStore.data.map { prefs ->
        AudioQuality.entries.firstOrNull { it.name == prefs[KEY_DOWNLOAD_QUALITY] } ?: AudioQuality.AUTO
    }

    suspend fun setDownloadQuality(quality: AudioQuality) {
        dataStore.edit { it[KEY_DOWNLOAD_QUALITY] = quality.name }
    }

    val tasteProfile: Flow<String?> = dataStore.data.map { it[KEY_TASTE] }

    suspend fun setAutoplay(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTOPLAY] = enabled }
    }

    suspend fun updateTasteProfile(change: (String?) -> String) {
        dataStore.edit { it[KEY_TASTE] = change(it[KEY_TASTE]) }
    }

    val lastQueue: Flow<String?> = dataStore.data.map { it[KEY_LAST_QUEUE] }

    val recentTracks: Flow<List<RecentTrack>> = dataStore.data.map { prefs ->
        prefs[KEY_RECENT].toRecentTracks()
    }

    val listeningHistory: Flow<List<RecentTrack>> = dataStore.data
        .map { it[KEY_LISTENING_HISTORY] }
        .distinctUntilChanged()
        .map { it.toRecentTracks() }

    val recentSearches: Flow<List<String>> = dataStore.data.map { prefs ->
        prefs[KEY_SEARCH_HISTORY].toSearchHistory()
    }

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

    suspend fun setSession(email: String) {
        dataStore.edit {
            it[KEY_EMAIL] = email
            it[KEY_LOGGED_IN] = true
            it.remove(KEY_DISPLAY_NAME)
            it.remove(KEY_PHOTO_URL)
            it[KEY_AUTH_PROVIDER] = PROVIDER_PASSWORD
        }
    }

    /**
     * Stores a simulated Google session: the display name and picture come straight from the chosen
     * account so the whole app (drawer, home avatar) can render them without any OAuth round-trip.
     */
    suspend fun setGoogleSession(displayName: String, email: String, photoUrl: String?) {
        dataStore.edit {
            it[KEY_EMAIL] = email
            it[KEY_LOGGED_IN] = true
            it[KEY_DISPLAY_NAME] = displayName
            if (photoUrl.isNullOrBlank()) it.remove(KEY_PHOTO_URL) else it[KEY_PHOTO_URL] = photoUrl
            it[KEY_AUTH_PROVIDER] = PROVIDER_GOOGLE
        }
    }

    suspend fun clearSession() {
        dataStore.edit {
            it.remove(KEY_EMAIL)
            it.remove(KEY_DISPLAY_NAME)
            it.remove(KEY_PHOTO_URL)
            it.remove(KEY_AUTH_PROVIDER)
            it[KEY_LOGGED_IN] = false
        }
    }

    suspend fun setShuffle(enabled: Boolean) {
        dataStore.edit { it[KEY_SHUFFLE] = enabled }
    }

    suspend fun setRepeat(mode: Int) {
        dataStore.edit { it[KEY_REPEAT] = mode }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        dataStore.edit { it[KEY_PLAYBACK_SPEED] = speed }
    }

    suspend fun setLastQueue(value: String?) {
        dataStore.edit {
            if (value.isNullOrBlank()) it.remove(KEY_LAST_QUEUE) else it[KEY_LAST_QUEUE] = value
        }
    }

    suspend fun recordListen(track: RecentTrack, playedAt: Long) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_LISTENING_HISTORY].toRecentTracks()
            val count = current.firstOrNull { it.id == track.id }?.playCount ?: 0
            val entry = track.copy(lastPlayedAt = playedAt, playCount = count.coerceAtMost(Int.MAX_VALUE - 1) + 1)
            prefs[KEY_LISTENING_HISTORY] = json.encodeToString(
                (listOf(entry) + current.filterNot { it.id == track.id }).take(MAX_HISTORY),
            )
        }
    }

    suspend fun clearListeningHistory() {
        dataStore.edit { it.remove(KEY_LISTENING_HISTORY) }
    }

    suspend fun addRecentTrack(track: RecentTrack) {
        dataStore.edit { prefs ->
            val current = prefs[KEY_RECENT].toRecentTracks()
            val updated = (listOf(track) + current.filterNot { it.id == track.id }).take(MAX_RECENT)
            prefs[KEY_RECENT] = json.encodeToString(updated)
        }
    }

    suspend fun addSearchQuery(query: String) {
        val value = query.trim().takeIf { it.isNotBlank() } ?: return
        dataStore.edit { prefs ->
            val current = prefs[KEY_SEARCH_HISTORY].toSearchHistory()
            val updated = (listOf(value) + current.filterNot { it.equals(value, ignoreCase = true) })
                .take(MAX_SEARCH_HISTORY)
            prefs[KEY_SEARCH_HISTORY] = json.encodeToString(updated)
        }
    }

    private fun String?.toRecentTracks(): List<RecentTrack> =
        this?.let {
            runCatching { json.decodeFromString<List<RecentTrack>>(it) }.getOrDefault(emptyList())
        } ?: emptyList()

    private fun String?.toSearchHistory(): List<String> =
        this?.let {
            runCatching { json.decodeFromString<List<String>>(it) }.getOrDefault(emptyList())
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
        val KEY_LOGGED_IN = booleanPreferencesKey("auth_logged_in")
        val KEY_DISPLAY_NAME = stringPreferencesKey("auth_display_name")
        val KEY_PHOTO_URL = stringPreferencesKey("auth_photo_url")
        val KEY_AUTH_PROVIDER = stringPreferencesKey("auth_provider")
        val KEY_SHUFFLE = booleanPreferencesKey("player_shuffle")
        val KEY_REPEAT = intPreferencesKey("player_repeat")
        val KEY_PLAYBACK_SPEED = floatPreferencesKey("player_speed")
        val KEY_LAST_QUEUE = stringPreferencesKey("player_last_queue")
        val KEY_AUTOMATIC_DOWNLOAD = stringPreferencesKey("automatic_download")
        val KEY_DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val KEY_AUTOPLAY = booleanPreferencesKey("player_autoplay")
        val KEY_SKIP_SILENCE = booleanPreferencesKey("player_skip_silence")
        val KEY_PREFETCH = booleanPreferencesKey("player_prefetch_unmetered")
        val KEY_ARTWORK_COLORS = booleanPreferencesKey("player_artwork_colors")
        val KEY_TASTE = stringPreferencesKey("taste_profile")
        val KEY_RECENT = stringPreferencesKey("player_recent")
        val KEY_LISTENING_HISTORY = stringPreferencesKey("listening_history")
        val KEY_SEARCH_HISTORY = stringPreferencesKey("search_history")
        val KEY_ENABLED_SOURCES = stringPreferencesKey("sources_enabled")
        val KEY_AUDIUS_OK = booleanPreferencesKey("audio_source_audius_ok")
        val KEY_PIPED_OK = booleanPreferencesKey("audio_source_piped_ok")
        val KEY_NEWPIPE_OK = booleanPreferencesKey("audio_source_newpipe_ok")
        val KEY_INVIDIOUS_INSTANCES = stringPreferencesKey("source_invidious_instances")
        val KEY_JAMENDO_CLIENT_ID = stringPreferencesKey("source_jamendo_client_id")
        const val MAX_RECENT = 12
        const val MAX_HISTORY = 100
        const val MAX_SEARCH_HISTORY = 12
        const val PROVIDER_PASSWORD = "password"
        const val PROVIDER_GOOGLE = "google"
    }
}
