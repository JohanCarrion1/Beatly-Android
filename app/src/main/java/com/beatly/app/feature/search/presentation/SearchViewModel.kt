package com.beatly.app.feature.search.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.model.TrackSource
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.player.PlayerConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import java.text.Normalizer
import java.util.Locale

class SearchViewModel(
    private val musicRepository: MusicRepository,
    private val catalogRepository: CatalogRepository,
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val likeRepository: LikeRepository,
    private val playlistRepository: PlaylistRepository,
    private val userPreferences: UserPreferences,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedIds: StateFlow<Set<String>> = likeRepository.observeLikedIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val recentTracks = userPreferences.recentTracks
        .map { recents -> recents.map { it.toTrack() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val recentSearches = userPreferences.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    tracks = emptyList(),
                    artists = emptyList(),
                    albums = emptyList(),
                    playlists = emptyList(),
                    heroArtist = null,
                    heroSongs = emptyList(),
                    error = null,
                    page = 1,
                    endReached = false,
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            runSearch(query, page = 1, reset = true)
        }
    }

    fun retry() {
        val query = _uiState.value.query
        if (query.isBlank()) return
        viewModelScope.launch { runSearch(query, page = 1, reset = true) }
    }

    fun submitQuery() {
        val query = _uiState.value.query.trim()
        if (query.isBlank()) return
        viewModelScope.launch { userPreferences.addSearchQuery(query) }
    }

    fun chooseRecentQuery(query: String) {
        onQueryChange(query)
        submitQuery()
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.query.isBlank() || state.isLoading || state.isLoadingMore || state.endReached) return
        viewModelScope.launch { runSearch(state.query, page = state.page + 1, reset = false) }
    }

    fun play(track: Track) {
        // Resolution happens inside PlayerConnection so playback starts on the very first tap.
        val queue = _uiState.value.tracks.ifEmpty { listOf(track) }
        val index = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(queue, index)
    }

    fun toggleSource(source: TrackSource) {
        _uiState.update { state ->
            val current = state.selectedSources
            state.copy(
                selectedSources = if (source in current) current - source else current + source,
            )
        }
    }

    fun download(track: Track, type: DownloadType) = downloadManager.download(track, type)

    fun cancelDownload(trackId: String) = downloadManager.cancel(trackId)

    fun removeDownload(trackId: String) = downloadManager.remove(trackId)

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

    private suspend fun runSearch(query: String, page: Int, reset: Boolean) {
        if (reset) {
            _uiState.update { it.copy(isLoading = true, error = null, endReached = false) }
        } else {
            _uiState.update { it.copy(isLoadingMore = true) }
        }

        runCatching {
            supervisorScope {
                val tracksDeferred = async {
                    runCatching { musicRepository.search(query, page) }
                        .onFailure { android.util.Log.e("BeatlySearch", "Track search failed", it) }
                        .getOrDefault(emptyList())
                }
                val catalogDeferred = if (reset) {
                    async {
                        CatalogBundle(
                            artists = runCatching { catalogRepository.searchArtists(query, 1) }
                                .getOrDefault(emptyList()),
                            albums = runCatching { catalogRepository.searchAlbums(query, 1) }
                                .getOrDefault(emptyList()),
                            playlists = runCatching { catalogRepository.searchPlaylists(query, 1) }
                                .getOrDefault(emptyList()),
                            tracks = runCatching { catalogRepository.searchTracks(query, 1) }
                                .getOrDefault(emptyList()),
                        )
                    }
                } else {
                    null
                }
                tracksDeferred.await() to catalogDeferred?.await()
            }
        }
            .onSuccess { (results, catalog) ->
                _uiState.update { state ->
                    // Deezer's catalog tracks go first (clean metadata of the artist's own
                    // songs, Spotify-style); results from the audio sources are appended and
                    // deduped.
                    val merged = if (reset) {
                        (catalog?.tracks.orEmpty() + results).distinctBy { it.songKey() }
                    } else {
                        (state.tracks + results).distinctBy { it.songKey() }
                    }
                    state.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        tracks = merged,
                        heroSongs = if (reset) emptyList() else state.heroSongs,
                        heroArtist = if (reset) catalog?.artists.orEmpty().bestArtistFor(query) else state.heroArtist,
                        artists = catalog?.artists ?: state.artists,
                        albums = catalog?.albums ?: state.albums,
                        playlists = catalog?.playlists ?: state.playlists,
                        error = null,
                        page = page,
                        endReached = results.isEmpty(),
                    )
                }

                // Como YouTube Music: si la búsqueda corresponde a un artista, se traen TODAS
                // sus canciones (discografía completa) y se colocan juntas al inicio de la lista.
                val hero = catalog?.artists.orEmpty().bestArtistFor(query)
                if (reset && hero != null) {
                    viewModelScope.launch {
                        val songs = runCatching { catalogRepository.artistSongs(hero.id) }
                            .getOrDefault(emptyList())
                        if (songs.isEmpty()) return@launch
                        _uiState.update { state ->
                            if (state.heroArtist?.id != hero.id) {
                                state
                            } else {
                                state.copy(
                                    heroSongs = songs,
                                    tracks = (songs + state.tracks).distinctBy { it.songKey() },
                                )
                            }
                        }
                    }
                }
            }
            .onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = "No se pudo completar la búsqueda. Inténtalo de nuevo.",
                    )
                }
                android.util.Log.e("BeatlySearch", "Search failed for query='$query'", error)
            }
    }

    /** Reproduce TODAS las canciones del artista encontrado (como YouTube Music). */
    fun playArtist() {
        val queue = _uiState.value.heroSongs.ifEmpty { _uiState.value.tracks }
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, 0)
    }

    /** Igual que el botón "Aleatorio" de YouTube Music: arranca en una canción al azar. */
    fun shuffleArtist() {
        val queue = _uiState.value.heroSongs.ifEmpty { _uiState.value.tracks }
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, queue.indices.random())
    }

    /**
     * The same song found by both Deezer's catalog and the audio sources counts once.
     * [TrackMatcher.dedupeKey] normalizes the title ("Song (Official Video)" == "Song"), so
     * variants of the same track no longer appear separated in the results.
     */
    private fun Track.songKey(): String = TrackMatcher.dedupeKey(title, artist)

    /** Only promote a catalog artist when the typed query names that artist. */
    private fun List<Artist>.bestArtistFor(query: String): Artist? {
        val normalizedQuery = query.searchKey()
        return asSequence()
            .filter { candidate ->
                val name = candidate.name.searchKey()
                name.isNotBlank() && (normalizedQuery.contains(name) || name.contains(normalizedQuery))
            }
            .sortedWith(compareByDescending<Artist> { it.name.searchKey() == normalizedQuery }.thenByDescending { it.fanCount })
            .firstOrNull()
    }

    private fun String.searchKey(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)
        .replace(Regex("[^a-z0-9 ]"), " ")
        .trim()

    private data class CatalogBundle(
        val artists: List<Artist>,
        val albums: List<Album>,
        val playlists: List<CatalogPlaylist>,
        val tracks: List<Track>,
    )

    private companion object {
        const val DEBOUNCE_MS = 400L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
