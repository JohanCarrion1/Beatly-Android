package com.beatly.app.feature.catalog.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogPlaylistUiState(
    val isLoading: Boolean = false,
    val playlist: CatalogPlaylist? = null,
    val tracks: List<Track> = emptyList(),
    val error: String? = null,
)

class CatalogPlaylistViewModel(
    private val catalogRepository: CatalogRepository,
    private val playerConnection: PlayerConnection,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CatalogPlaylistUiState())
    val uiState: StateFlow<CatalogPlaylistUiState> = _uiState.asStateFlow()

    private var loadedId: String? = null

    fun load(playlistId: String) {
        if (loadedId == playlistId) return
        loadedId = playlistId
        _uiState.value = CatalogPlaylistUiState(isLoading = true)

        viewModelScope.launch {
            val playlist = runCatching { catalogRepository.playlist(playlistId) }.getOrNull()
            val tracks = runCatching { catalogRepository.playlistTracks(playlistId) }
                .getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    isLoading = false,
                    playlist = playlist,
                    tracks = tracks,
                    error = if (playlist == null) "No se pudo cargar la playlist" else null,
                )
            }
        }
    }

    fun playTrack(track: Track) {
        val queue = _uiState.value.tracks.ifEmpty { listOf(track) }
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(queue, index)
    }

    fun playAll() {
        val tracks = _uiState.value.tracks
        if (tracks.isNotEmpty()) playerConnection.setQueue(tracks, 0)
    }

    fun shuffle() = playerConnection.setQueue(_uiState.value.tracks.shuffled())
}
