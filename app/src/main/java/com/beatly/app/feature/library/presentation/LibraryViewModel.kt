package com.beatly.app.feature.library.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val downloadRepository: DownloadRepository,
    private val likeRepository: LikeRepository,
    private val playlistRepository: PlaylistRepository,
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    val downloads: StateFlow<List<Track>> = downloadRepository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val likes: StateFlow<List<Track>> = likeRepository.observeLiked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun observePlaylistTracks(playlistId: Long) = playlistRepository.observePlaylistTracks(playlistId)

    val listeningHistory = userPreferences.listeningHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    fun clearListeningHistory() {
        viewModelScope.launch { userPreferences.clearListeningHistory() }
    }

    fun play(collection: List<Track>, track: Track) {
        if (collection.isEmpty()) return
        val index = collection.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(collection, index)
    }

    fun unlike(track: Track) {
        viewModelScope.launch { likeRepository.toggleLike(track) }
    }

    fun removeDownload(trackId: String) = downloadManager.remove(trackId)

    fun createPlaylist(name: String) {
        viewModelScope.launch { playlistRepository.createPlaylist(name) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlistId) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
