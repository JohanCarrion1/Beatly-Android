package com.beatly.app.core.data.connectivity

import android.util.Log
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.remote.api.AudiusApi
import com.beatly.app.core.data.remote.api.PipedApi
import com.beatly.app.core.data.source.AudiusSource
import com.beatly.app.core.data.source.NewPipeSource
import com.beatly.app.core.data.source.PipedSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Probes the full-audio back-ends at startup so the app knows which to prefer, and can warn the
 * user when none is reachable (only Deezer's 30s previews would work). The result is cached in
 * DataStore and re-checked on every launch.
 */
class AudioConnectivityChecker(
    private val audiusApi: AudiusApi,
    private val pipedApi: PipedApi,
    private val newPipeSource: NewPipeSource,
    private val userPreferences: UserPreferences,
) {
    data class Status(
        val audiusOk: Boolean,
        val pipedOk: Boolean,
        val newPipeOk: Boolean,
    ) {
        val anyFullAudioAvailable: Boolean get() = audiusOk || pipedOk || newPipeOk
    }

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()

    suspend fun check(): Status {
        val audiusOk = runCatching {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                audiusApi.search(PROBE_QUERY, 1, null, AudiusSource.APP_NAME)
            } != null
        }.getOrDefault(false)

        val pipedOk = runCatching {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                pipedApi.search("${PipedSource.DEFAULT_INSTANCES.substringBefore(',')}/search", PROBE_QUERY, "music_songs")
            } != null
        }.getOrDefault(false)

        // NewPipe runs on-device; a completed (even empty) search means YouTube is reachable here.
        val newPipeOk = runCatching {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                newPipeSource.search(PROBE_QUERY, 1)
            } != null
        }.getOrDefault(false)

        Log.d(TAG, "Conectividad de audio -> Audius=$audiusOk Piped=$pipedOk NewPipe=$newPipeOk")
        runCatching { userPreferences.setAudioSourceStatus(audiusOk, pipedOk, newPipeOk) }
        val result = Status(audiusOk, pipedOk, newPipeOk)
        _status.value = result
        return result
    }

    private companion object {
        const val TAG = "BeatlyConnectivity"
        const val PROBE_QUERY = "love"
        const val PROBE_TIMEOUT_MS = 5_000L
    }
}
