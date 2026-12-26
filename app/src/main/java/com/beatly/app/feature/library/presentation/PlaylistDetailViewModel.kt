package com.beatly.app.feature.library.presentation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.repository.PlaylistArchive
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailViewModel(
    private val playlistRepository: PlaylistRepository,
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val context: Context,
) : ViewModel() {

    private val playlistId = MutableStateFlow<Long?>(null)

    val tracks: StateFlow<List<Track>> = playlistId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else playlistRepository.observePlaylistTracks(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val playlist: StateFlow<Playlist?> = playlistId
        .flatMapLatest { id ->
            if (id == null) {
                flowOf(null)
            } else {
                playlistRepository.observePlaylists().map { list -> list.firstOrNull { it.id == id } }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val downloads = downloadManager.states
    val activePlaylists = downloadManager.activePlaylists
    val backupResult = MutableStateFlow<String?>(null)

    fun exportPlaylist(uri: Uri) {
        val selected = playlist.value ?: return
        viewModelScope.launch {
            val result = networkResult {
                val currentTracks = playlistRepository.observePlaylistTracks(selected.id).first()
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "wt") ?: error("Archivo no disponible")
                    output.use { PlaylistArchive.write(it, selected.name, currentTracks) }
                }
            }
            backupResult.value = if (result == null) "No se pudo guardar la copia" else "Copia de playlist guardada"
        }
    }

    fun clearBackupResult() { backupResult.value = null }

    fun downloadAll() {
        val id = playlistId.value ?: return
        downloadManager.downloadPlaylist(id, tracks.value)
    }

    fun start(id: Long) {
        if (playlistId.value != id) playlistId.value = id
    }

    fun play(track: Track) {
        val queue = tracks.value
        if (queue.isEmpty()) return
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(queue, index)
    }

    fun playAll() = playerConnection.setQueue(tracks.value)

    fun shuffle() = playerConnection.setQueue(tracks.value.shuffled())

    fun removeTrack(trackId: String) {
        val id = playlistId.value ?: return
        viewModelScope.launch { playlistRepository.removeTrack(id, trackId) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
