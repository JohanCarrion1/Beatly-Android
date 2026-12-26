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
import com.beatly.app.core.domain.util.ArtistFilter
import com.beatly.app.core.domain.util.CatalogArtwork
import com.beatly.app.core.domain.util.SearchRanker
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.core.domain.util.YouTubeLink
import com.beatly.app.core.domain.util.networkResult
import kotlin.coroutines.cancellation.CancellationException
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlaySource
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
    private var moreJob: Job? = null

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        moreJob?.cancel()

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

        // Results of the previous query must never linger under the new one.
        _uiState.update {
            it.copy(
                isLoading = true, isLoadingMore = false, tracks = emptyList(), artists = emptyList(),
                albums = emptyList(), playlists = emptyList(), heroArtist = null,
                heroSongs = emptyList(), error = null, page = 1, endReached = false,
            )
        }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            runSearch(query)
        }
    }

    fun retry() {
        val query = _uiState.value.query
        if (query.isBlank()) return
        searchJob?.cancel()
        moreJob?.cancel()
        searchJob = viewModelScope.launch { runSearch(query) }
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
        moreJob = viewModelScope.launch { runNextPage(state.query, state.page + 1) }
    }

    fun play(track: Track) {
        // Resolution happens inside PlayerConnection so playback starts on the very first tap.
        val state = _uiState.value
        val queue = state.visibleTracks.ifEmpty { listOf(track) }
        val origin = PlaySource("Buscar", "\"${state.query.trim()}\" en Buscar")
        if (state.heroArtist != null) {
            // Artist search: keep playing that artist; autoplay takes over afterwards.
            playerConnection.playArtist(track, queue, origin)
        } else {
            // A single song: continue with similar music, not with unrelated search results.
            playerConnection.playRadio(track, queue, origin)
        }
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

    private suspend fun runSearch(query: String) {
        _uiState.update { it.copy(isLoading = true, error = null, endReached = false) }
        try {
            YouTubeLink.parse(query)?.let { link ->
                val tracks = if (link.videoId == null) emptyList() else musicRepository.search(query, 1)
                _uiState.update { state ->
                    if (state.query != query) return@update state
                    state.copy(
                        tracks = tracks,
                        isLoading = false,
                        endReached = true,
                        error = when {
                            link.videoId == null -> "Importa este enlace desde Biblioteca → Playlists."
                            tracks.isEmpty() -> "No se pudo abrir esta canción de YouTube."
                            else -> null
                        },
                    )
                }
                return
            }
            supervisorScope {
                val sources = async {
                    networkResult { musicRepository.search(query, 1) }.orEmpty()
                }
                val artists = async { networkResult { catalogRepository.searchArtists(query, 1) }.orEmpty() }
                val catalog = async { networkResult { catalogRepository.searchTracks(query, 1) }.orEmpty() }
                val albums = async { networkResult { catalogRepository.searchAlbums(query, 1) }.orEmpty() }
                val playlists = async { networkResult { catalogRepository.searchPlaylists(query, 1) }.orEmpty() }

                val catalogTracks = catalog.await()
                val earlySongs = rankSongs(query, catalogTracks)
                if (earlySongs.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.query != query) return@update state
                        state.copy(tracks = earlySongs, isLoading = false, isLoadingMore = true)
                    }
                }
                val foundArtists = artists.await()
                val results = sources.await()
                val merged = rankSongs(query, catalogTracks + results)
                val foundAlbums = albums.await()
                val foundPlaylists = SearchRanker.relevant(query, playlists.await(), CatalogPlaylist::title)
                // Song results from every provider count before an artist can take over the page.
                val hero = ArtistFilter.artistForQuery(query, foundArtists, merged)
                if (hero != null) {
                    showArtist(query, hero, foundArtists, catalogTracks, foundAlbums, foundPlaylists, results)
                } else {
                    val wanted = ArtistFilter.key(query)
                    val byName = merged.filter { ArtistFilter.key(it.artist.removeSuffix(" - Topic")) == wanted }
                    val onlyArtist = byName.size >= MIN_NAME_MATCHES &&
                        merged.none { SearchRanker.isExactSong(query, it) }
                    _uiState.update { state ->
                        if (state.query != query) return@update state
                        state.copy(
                            isLoading = false,
                            isLoadingMore = false,
                            tracks = if (onlyArtist) byName else merged,
                            artists = SearchRanker.relevant(query, foundArtists, Artist::name),
                            albums = SearchRanker.relevant(query, foundAlbums) { "${it.title} ${it.artistName.orEmpty()}" },
                            playlists = SearchRanker.relevant(query, foundPlaylists, CatalogPlaylist::title),
                            page = 1,
                            endReached = onlyArtist || results.isEmpty(),
                        )
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _uiState.update {
                if (it.query != query) return@update it
                it.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = "No se pudo completar la búsqueda. Inténtalo de nuevo.",
                )
            }
            android.util.Log.e("BeatlySearch", "Search failed for query='$query'", error)
        }
    }

    /**
     * Artist search: ONLY songs performed by that artist, first the popular ones and then the
     * whole discography. The generic sources are used only when the catalogue has nothing.
     */
    private suspend fun showArtist(
        query: String,
        hero: Artist,
        artists: List<Artist>,
        catalogTracks: List<Track>,
        albums: List<Album>,
        playlists: List<CatalogPlaylist>,
        otherSources: List<Track>,
    ) {
        val top = networkResult { catalogRepository.artistTopTracks(hero.id) }.orEmpty()
        val first = (top + ArtistFilter.songsOf(hero, catalogTracks))
            .distinctBy { TrackMatcher.dedupeKey(it.title, "") }
        _uiState.update {
            if (it.query != query) return@update it
            it.copy(
                isLoading = false,
                // Blocks pagination while the discography is on its way.
                isLoadingMore = true,
                endReached = true,
                tracks = first,
                heroSongs = first,
                heroArtist = hero,
                artists = artists,
                albums = albums.filter { album -> album.artistId == hero.id },
                playlists = playlists,
                page = 1,
            )
        }
        val everything = networkResult { catalogRepository.artistSongs(hero.id) }.orEmpty()
        var songs = (first + everything).distinctBy { TrackMatcher.dedupeKey(it.title, "") }
        if (songs.isEmpty()) {
            songs = otherSources.filter { ArtistFilter.belongsTo(it, hero.name) }.distinctSongs()
        }
        if (_uiState.value.query != query) return
        _uiState.update { it.copy(isLoadingMore = false, tracks = songs, heroSongs = songs) }
    }

    private suspend fun runNextPage(query: String, page: Int) {
        _uiState.update { it.copy(isLoadingMore = true) }
        val results = networkResult { musicRepository.search(query, page) }.orEmpty()
        _uiState.update { state ->
            if (state.query != query) return@update state
            val oldIds = state.tracks.mapTo(HashSet()) { it.id }
            val merged = rankSongs(query, state.tracks + results)
            state.copy(
                isLoadingMore = false,
                tracks = merged,
                page = page,
                endReached = merged.none { it.id !in oldIds },
            )
        }
    }

    private fun rankSongs(query: String, tracks: List<Track>): List<Track> =
        SearchRanker.dropShadowedUploads(SearchRanker.rank(query, CatalogArtwork.enrich(tracks))).distinctSongs()

    /** The same song coming from two sources counts once; list keys must also stay unique. */
    private fun List<Track>.distinctSongs(): List<Track> =
        distinctBy { TrackMatcher.dedupeKey(it.title, it.artist) }.distinctBy { it.id }

    /** Reproduce TODAS las canciones del artista encontrado (como YouTube Music). */
    fun playArtist() {
        val queue = _uiState.value.heroSongs.ifEmpty { _uiState.value.tracks }
        if (queue.isEmpty()) return
        playerConnection.setQueue(queue, 0)
    }

    /** Igual que el botón "Aleatorio" de YouTube Music: arranca en una canción al azar. */
    fun shuffleArtist() {
        val queue = _uiState.value.heroSongs.ifEmpty { _uiState.value.tracks }
        playerConnection.setQueue(queue.shuffled())
    }

    private companion object {
        const val DEBOUNCE_MS = 400L
        const val STOP_TIMEOUT_MS = 5_000L
        const val MIN_NAME_MATCHES = 3
    }
}
