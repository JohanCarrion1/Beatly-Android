package com.beatly.app.feature.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Actions of the options sheet shared by every song list. */
class TrackMenuViewModel(
    private val playerConnection: PlayerConnection,
    private val likeRepository: LikeRepository,
    private val playlistRepository: PlaylistRepository,
    private val downloadManager: DownloadManager,
) : ViewModel() {

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedIds: StateFlow<Set<String>> = likeRepository.observeLikedIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun startRadio(track: Track) = playerConnection.startRadio(track)

    fun playNext(track: Track) = playerConnection.playNext(track)

    fun addToQueue(track: Track) = playerConnection.addToQueue(track)

    fun toggleLike(track: Track) {
        viewModelScope.launch { likeRepository.toggleLike(track) }
    }

    fun addToPlaylist(playlistId: Long, track: Track) {
        viewModelScope.launch { playlistRepository.addTrack(playlistId, track) }
    }

    fun createPlaylistAndAdd(name: String, track: Track) {
        viewModelScope.launch {
            val playlistId = playlistRepository.createPlaylist(name)
            playlistRepository.addTrack(playlistId, track)
        }
    }

    fun download(track: Track, type: DownloadType) = downloadManager.download(track, type)

    fun cancelDownload(trackId: String) = downloadManager.cancel(trackId)

    fun removeDownload(trackId: String) = downloadManager.remove(trackId)

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
