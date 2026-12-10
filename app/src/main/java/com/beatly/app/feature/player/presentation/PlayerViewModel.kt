package com.beatly.app.feature.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.connectivity.AudioConnectivityChecker
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.SleepTimer
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val likeRepository: LikeRepository,
    connectivityChecker: AudioConnectivityChecker,
    private val sleepTimer: SleepTimer,
) : ViewModel() {

    val state: StateFlow<PlayerUiState> = playerConnection.state
    val sleepTimerState = sleepTimer.state

    val audioConnectivity: StateFlow<AudioConnectivityChecker.Status?> = connectivityChecker.status

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedIds: StateFlow<Set<String>> = likeRepository.observeLikedIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    fun connect() = playerConnection.connect()

    fun playPause() = playerConnection.playPause()

    fun next() = playerConnection.next()

    fun previous() = playerConnection.previous()

    fun playAt(index: Int) = playerConnection.playAt(index)

    fun removeFromQueue(index: Int) = playerConnection.removeFromQueue(index)

    fun moveInQueue(from: Int, to: Int) = playerConnection.moveQueueItem(from, to)

    fun startSleepTimer(minutes: Int) = sleepTimer.start(minutes)

    fun sleepAtEndOfTrack() = sleepTimer.stopAtEndOfTrack()

    fun cancelSleepTimer() = sleepTimer.cancel()

    fun toggleShuffle() = playerConnection.setShuffle(!playerConnection.state.value.shuffleEnabled)

    fun toggleRepeat() = playerConnection.toggleRepeat()

    fun setAutoplay(enabled: Boolean) = playerConnection.setAutoplay(enabled)

    fun startRadio() = playerConnection.startRadioFromCurrent()

    fun seekToFraction(fraction: Float) {
        val duration = playerConnection.state.value.durationMs
        if (duration > 0L) {
            playerConnection.seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
        }
    }

    fun toggleLike() {
        val track = playerConnection.state.value.currentTrack ?: return
        viewModelScope.launch { likeRepository.toggleLike(track) }
    }

    fun download(type: DownloadType) {
        playerConnection.state.value.currentTrack?.let { downloadManager.download(it, type) }
    }

    fun cancelDownload() {
        playerConnection.state.value.currentTrack?.let { downloadManager.cancel(it.id) }
    }

    fun removeDownload() {
        playerConnection.state.value.currentTrack?.let { downloadManager.remove(it.id) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
