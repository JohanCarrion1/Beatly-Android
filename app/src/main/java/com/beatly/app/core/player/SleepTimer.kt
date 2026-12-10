package com.beatly.app.core.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data object EndOfTrack : SleepTimerState
    data class Countdown(val secondsRemaining: Int) : SleepTimerState
}

@OptIn(UnstableApi::class)
class SleepTimer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state = _state.asStateFlow()

    private var player: ExoPlayer? = null
    private var countdown: Job? = null
    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                finishTrackTimer()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) finishTrackTimer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (_state.value == SleepTimerState.EndOfTrack &&
                (mediaItem == null || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            ) {
                cancel()
            }
        }
    }

    fun attach(player: ExoPlayer) {
        this.player = player
        player.addListener(listener)
    }

    fun detach() {
        player?.removeListener(listener)
        cancel()
        player = null
    }

    fun start(minutes: Int) {
        val activePlayer = player ?: return
        require(minutes > 0)
        cancel()
        val deadline = SystemClock.elapsedRealtime() + minutes * 60_000L
        countdown = scope.launch {
            var remaining = deadline - SystemClock.elapsedRealtime()
            while (remaining > 0) {
                _state.value = SleepTimerState.Countdown(((remaining + 999L) / 1_000L).toInt())
                delay((remaining - 1L) % 1_000L + 1L)
                remaining = deadline - SystemClock.elapsedRealtime()
            }
            _state.value = SleepTimerState.Off
            activePlayer.pause()
        }
    }

    fun stopAtEndOfTrack() {
        val activePlayer = player ?: return
        if (activePlayer.currentMediaItem == null || activePlayer.playbackState == Player.STATE_ENDED) return
        cancel()
        _state.value = SleepTimerState.EndOfTrack
        activePlayer.setPauseAtEndOfMediaItems(true)
    }

    fun cancel() {
        countdown?.cancel()
        countdown = null
        if (_state.value == SleepTimerState.EndOfTrack) player?.setPauseAtEndOfMediaItems(false)
        _state.value = SleepTimerState.Off
    }

    private fun finishTrackTimer() {
        if (_state.value != SleepTimerState.EndOfTrack) return
        cancel()
        player?.pause()
    }
}
