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

    fun load(artistId: String) {
        if (loadedId == artistId) return
        loadedId = artistId
        _uiState.value = ArtistUiState(isLoading = true)

        viewModelScope.launch {
            val artist = runCatching { catalogRepository.artist(artistId) }.getOrNull()
            // Popular songs first so the page opens fast; the full discography follows.
            val popular = networkResult { catalogRepository.artistTopTracks(artistId) }.orEmpty()
            if (loadedId != artistId) return@launch
            var first = popular
            if (artist != null) {
                if (popular.isNotEmpty()) showSongs(artist, popular)
                // The same matches the search screen shows, so the profile never looks emptier.
                val matches = networkResult { catalogRepository.searchTracks(artist.name) }.orEmpty()
                    .filter { ArtistFilter.belongsTo(it, artist.name, artist.id) }
                if (loadedId != artistId) return@launch
                first = merge(popular, matches)
                showSongs(artist, first)
            }
            val everything = networkResult { catalogRepository.artistSongs(artistId) }.orEmpty()
            val topTracks = merge(first, everything)
            val albums = runCatching { catalogRepository.artistAlbums(artistId) }
                .getOrDefault(emptyList())
            val related = runCatching { catalogRepository.artistRelated(artistId) }
                .getOrDefault(emptyList())

            if (loadedId != artistId) return@launch
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoadingSongs = false,
                    artist = artist,
                    topTracks = topTracks,
                    albums = albums,
                    related = related,
                    error = if (artist == null) "No se pudo cargar el artista" else null,
                )
            }

            loadVideos(artist?.name)
        }
    }

    private fun showSongs(artist: Artist, songs: List<Track>) {
        _uiState.update {
            it.copy(isLoading = false, isLoadingSongs = true, artist = artist, topTracks = songs)
        }
    }

    private fun merge(first: List<Track>, more: List<Track>): List<Track> =
        (first + more).distinctBy { TrackMatcher.dedupeKey(it.title, "") }.distinctBy { it.id }

    /** Best-effort music videos via the YouTube sources; hidden when nothing comes back. */
    private fun loadVideos(artistName: String?) {
        if (artistName.isNullOrBlank()) return
        viewModelScope.launch {
            val results = runCatching { musicRepository.search("$artistName video") }
                .getOrDefault(emptyList())
            val videos = results
                .filter { it.source == TrackSource.INVIDIOUS && ArtistFilter.belongsTo(it, artistName) }
                .take(MAX_VIDEOS)
            if (videos.isNotEmpty()) {
                _uiState.update { it.copy(videos = videos) }
            }
        }
    }

    fun play(track: Track, queue: List<Track>) {
        val source = queue.ifEmpty { listOf(track) }
        val index = source.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(source, index)
    }

    /** Botón "Reproducir" del artista (estilo YouTube Music): lanza todas sus canciones. */
    fun playAll(queue: List<Track>) {
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, 0)
    }

    /** Botón "Aleatorio": arranca la discografía completa en una canción al azar. */
    fun shuffleAll(queue: List<Track>) {
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, queue.indices.random())
    }

    private companion object {
        const val MAX_VIDEOS = 10
    }
}
