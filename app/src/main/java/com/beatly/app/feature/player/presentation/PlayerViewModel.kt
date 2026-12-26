package com.beatly.app.feature.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.player.PlaySource
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.SleepTimer
import com.beatly.app.core.recommendation.RecommendationEngine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class PlayerViewModel(
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val likeRepository: LikeRepository,
    private val sleepTimer: SleepTimer,
    private val recommendations: RecommendationEngine,
    userPreferences: UserPreferences,
) : ViewModel() {

    val state: StateFlow<PlayerUiState> = playerConnection.state
    val sleepTimerState = sleepTimer.state
    val artworkColorsEnabled = userPreferences.artworkColorsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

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

    fun setPlaybackSpeed(speed: Float) = playerConnection.setPlaybackSpeed(speed)

    suspend fun relatedSongs(track: Track): List<Track> = withTimeoutOrNull(15_000L) {
        networkResult {
            recommendations.recommend(listOf(track), exclude = listOf(track), count = 20, fast = true)
                .distinctBy { it.id }
        }
    }.orEmpty()

    fun playRelated(track: Track, songs: List<Track>) =
        playerConnection.playTrack(track, songs, PlaySource("similares", state.value.title ?: track.title))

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

    fun download(track: Track, type: DownloadType) = downloadManager.download(track, type)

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
