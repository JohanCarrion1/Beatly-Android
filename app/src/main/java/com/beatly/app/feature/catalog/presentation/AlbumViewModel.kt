package com.beatly.app.feature.catalog.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlbumUiState(
    val isLoading: Boolean = false,
    val album: Album? = null,
    val tracks: List<Track> = emptyList(),
    val error: String? = null,
)

class AlbumViewModel(
    private val catalogRepository: CatalogRepository,
    private val playerConnection: PlayerConnection,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AlbumUiState())
    val uiState: StateFlow<AlbumUiState> = _uiState.asStateFlow()

    private var loadedId: String? = null

    fun load(albumId: String) {
        if (loadedId == albumId) return
        loadedId = albumId
        _uiState.value = AlbumUiState(isLoading = true)

        viewModelScope.launch {
            val album = runCatching { catalogRepository.album(albumId) }.getOrNull()
            val tracks = runCatching { catalogRepository.albumTracks(albumId) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    isLoading = false,
                    album = album,
                    tracks = tracks.map { track ->
                        track.copy(
                            artworkUrl = track.artworkUrl?.takeIf { it.isNotBlank() } ?: album?.coverUrl,
                            album = track.album?.takeIf { it.isNotBlank() } ?: album?.title,
                            albumId = track.albumId ?: albumId,
                        )
                    },
                    error = if (album == null) "No se pudo cargar el álbum" else null,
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
