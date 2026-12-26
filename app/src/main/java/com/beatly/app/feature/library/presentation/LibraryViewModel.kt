package com.beatly.app.feature.library.presentation

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.data.repository.PlaylistArchive
import com.beatly.app.core.data.source.NewPipeSource
import com.beatly.app.core.data.source.NzikPlaylistCsv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.beatly.app.core.domain.util.YouTubeLink
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.beatly.app.core.domain.model.DownloadType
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
    private val youtube: NewPipeSource,
    private val context: Context,
) : ViewModel() {

    data class ImportState(val importing: Boolean = false, val playlistId: Long? = null, val error: String? = null)

    private val _importState = MutableStateFlow(ImportState())
    val importState = _importState.asStateFlow()

    fun importPlaylist(link: String) {
        if (_importState.value.importing) return
        val id = YouTubeLink.parse(link)?.playlistId
        if (id == null) {
            _importState.value = ImportState(error = "Pega un enlace a una playlist pública de YouTube.")
            return
        }
        _importState.value = ImportState(importing = true)
        viewModelScope.launch {
            val saved = networkResult {
                val playlist = youtube.importPlaylist(id) ?: return@networkResult null
                playlistRepository.importPlaylist(playlist.name, playlist.tracks)
            }
            _importState.value = if (saved == null) {
                ImportState(error = "No se pudo importar la playlist. Revisa el enlace y la conexión.")
            } else ImportState(playlistId = saved)
        }
    }

    fun importNzikCsv(uri: Uri) {
        if (_importState.value.importing) return
        _importState.value = ImportState(importing = true)
        viewModelScope.launch {
            val result = networkResult {
                val playlists = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use(NzikPlaylistCsv::read)
                } ?: return@networkResult null
                playlistRepository.importPlaylists(playlists.map { it.name to it.tracks }).firstOrNull()
            }
            _importState.value = if (result == null) {
                ImportState(error = "No se pudo abrir el CSV. Usa un archivo de playlists de N-Zik con canciones de YouTube.")
            } else ImportState(playlistId = result)
        }
    }

    fun restorePlaylist(uri: Uri) {
        if (_importState.value.importing) return
        _importState.value = ImportState(importing = true)
        viewModelScope.launch {
            val saved = networkResult {
                val (name, tracks) = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use(PlaylistArchive::read)
                } ?: return@networkResult null
                playlistRepository.importPlaylist(name, tracks)
            }
            _importState.value = if (saved == null) ImportState(error = "El archivo no es una copia de playlist válida.")
            else ImportState(playlistId = saved)
        }
    }

    fun dismissImport() {
        if (!_importState.value.importing) _importState.value = ImportState()
    }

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

    internal val favoritesDownloadProgress = downloadManager.favoritesDownloadProgress

    internal fun downloadFavorites(tracks: List<Track>, type: DownloadType) =
        downloadManager.downloadLocalFavorites(tracks, type)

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
