package com.beatly.app.core.player

import kotlinx.coroutines.flow.MutableStateFlow

/** Shared by the playback service and controller, which run in the same app process. */
class PlaybackRecovery {
    val state = MutableStateFlow<Status?>(null)

    data class Status(val trackId: String, val failure: String? = null)
}
