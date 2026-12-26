package com.beatly.app.feature.catalog.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtistUiState(
    val isLoading: Boolean = false,
    /** The page is already visible while the rest of the songs arrive. */
    val isLoadingSongs: Boolean = false,
    val artist: Artist? = null,
    val topTracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val related: List<Artist> = emptyList(),
    val videos: List<Track> = emptyList(),
    val error: String? = null,
)

class ArtistViewModel(
    private val catalogRepository: CatalogRepository,
    private val musicRepository: MusicRepository,
    private val playerConnection: PlayerConnection,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArtistUiState())
    val uiState: StateFlow<ArtistUiState> = _uiState.asStateFlow()

    private var loadedId: String? = null
    private var loadJob: Job? = null

    fun load(artistId: String) {
        if (loadedId == artistId) return
        loadedId = artistId
        loadJob?.cancel()
        _uiState.value = ArtistUiState(isLoading = true)

        loadJob = viewModelScope.launch {
            val artist = networkResult { catalogRepository.artist(artistId) }
            if (artist == null) {
                loadedId = null
                _uiState.value = ArtistUiState(error = "No se pudo cargar el artista")
                return@launch
            }
            _uiState.value = ArtistUiState(artist = artist, isLoadingSongs = true)
            val songs = async { networkResult { catalogRepository.artistSongs(artistId) }.orEmpty() }
            val releases = async { networkResult { catalogRepository.artistAlbums(artistId) }.orEmpty() }
            val related = async { networkResult { catalogRepository.artistRelated(artistId) }.orEmpty() }
            val popular = networkResult { catalogRepository.artistHighlights(artist) }.orEmpty()
            _uiState.update { it.copy(topTracks = popular) }
            val confirmed = songs.await().ifEmpty { popular }
            _uiState.update { it.copy(topTracks = confirmed, isLoadingSongs = false) }
            val videos = async { findVideos(artist, confirmed) }
            val albums = releases.await()
            val artists = related.await()
            _uiState.update { it.copy(albums = albums, related = artists) }
            val matchingVideos = videos.await()
            _uiState.update { it.copy(videos = matchingVideos) }
        }
    }

    private suspend fun findVideos(artist: Artist, songs: List<Track>): List<Track> {
        if (songs.isEmpty()) return emptyList()
        val results = networkResult { musicRepository.search("${artist.name} video") }.orEmpty()
        return results.asSequence().filter { video ->
            video.source == TrackSource.INVIDIOUS && ArtistFilter.belongsTo(video, artist.name) &&
                songs.any { song ->
                    TrackMatcher.isMatch(song.title, video.title, song.artist, video.artist) &&
                        TrackMatcher.acceptsDuration(song.durationSeconds, video.durationSeconds, song.artist, video.artist)
                }
        }.distinctBy(Track::id).take(MAX_VIDEOS).toList()
    }

    /** All of the artist's songs play, starting at [track], before anything else is added. */
    fun play(track: Track, queue: List<Track>) = playerConnection.playArtist(track, queue)

    /** Botón "Reproducir" del artista (estilo YouTube Music): lanza todas sus canciones. */
    fun playAll(queue: List<Track>) {
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, 0)
    }

    /** Botón "Aleatorio": toda la discografía en orden al azar. */
    fun shuffleAll(queue: List<Track>) = playerConnection.setQueue(queue.shuffled())

    private companion object {
        const val MAX_VIDEOS = 10
    }
}
