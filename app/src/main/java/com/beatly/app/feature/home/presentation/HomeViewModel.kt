package com.beatly.app.feature.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.recommendation.RecommendationEngine
import com.beatly.app.core.domain.util.networkResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

data class HomeSection(
    val title: String,
    val tracks: List<Track>,
)

data class HomeUiState(
    val isLoading: Boolean = false,
    val greeting: String = "",
    val sections: List<HomeSection> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val mixes: List<CatalogPlaylist> = emptyList(),
    val error: String? = null,
    /** Chip chosen at the top of the home screen, with the music found for it. */
    val mood: String? = null,
    val moodTracks: List<Track> = emptyList(),
    val moodPlaylists: List<CatalogPlaylist> = emptyList(),
    val isLoadingMood: Boolean = false,
) {
    val hasContent: Boolean get() = sections.any { it.tracks.isNotEmpty() } || artists.isNotEmpty() || albums.isNotEmpty() || mixes.isNotEmpty()

    val showsError: Boolean get() = error != null && !hasContent

    val quickAccessTracks: List<Track> get() = sections.firstOrNull()?.tracks.orEmpty()
}

class HomeViewModel(
    private val musicRepository: MusicRepository,
    private val catalogRepository: CatalogRepository,
    private val playerConnection: PlayerConnection,
    private val downloadManager: DownloadManager,
    private val likeRepository: LikeRepository,
    private val playlistRepository: PlaylistRepository,
    userPreferences: UserPreferences,
    private val recommendationEngine: RecommendationEngine,
) : ViewModel() {

    private var moodJob: Job? = null

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val downloads: StateFlow<Map<String, TrackDownloadUi>> = downloadManager.states

    val likedIds: StateFlow<Set<String>> = likeRepository.observeLikedIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptySet())

    val likedTracks: StateFlow<List<Track>> = likeRepository.observeLiked()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val recentTracks: StateFlow<List<Track>> = userPreferences.recentTracks
        .map { recents -> recents.map { it.toTrack() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val replayMix: StateFlow<List<Track>> = userPreferences.listeningHistory
        .map { history ->
            history.sortedWith(
                compareByDescending<RecentTrack> { it.playCount }.thenByDescending { it.lastPlayedAt },
            ).take(20).map { it.toTrack() }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    init {
        load()
        viewModelScope.launch {
            userPreferences.recentTracks
                .map { rows -> rows.take(8).map { it.toTrack() } }
                // Refresh when the listener moves to another artist, not after every song.
                .distinctUntilChanged { old, new -> old.firstOrNull()?.artist == new.firstOrNull()?.artist }
                .collectLatest { history -> loadRecommendations(history) }
        }
    }

    private suspend fun loadRecommendations(history: List<Track>) {
        val latest = history.firstOrNull() ?: return
        val personal = ArrayList<HomeSection>()
        val forYou = networkResult {
            // Seeds go oldest first: the last one defines the genre.
            recommendationEngine.recommend(history.take(3).reversed(), history, count = 20)
        }.orEmpty()
        if (forYou.isNotEmpty()) personal += HomeSection("Porque escuchas ${latest.artist}", forYou)

        val genre = networkResult { recommendationEngine.favouriteGenre() }
        if (genre != null) {
            val shown = forYou.map { it.id }.toSet()
            val mix = networkResult { catalogRepository.genreChart(genre.id) }.orEmpty()
                .filterNot { it.id in shown }.shuffled().take(20)
            if (mix.isNotEmpty()) personal += HomeSection("Tu mix de ${genre.name}", mix)
        }
        if (personal.isNotEmpty()) {
            _uiState.update {
                it.copy(sections = personal + it.sections.filterNot { section -> section.isPersonal() })
            }
        }
        val candidates = networkResult { catalogRepository.searchArtists(latest.artist) }.orEmpty()
        val artist = com.beatly.app.core.domain.util.ArtistFilter.artistForQuery(latest.artist, candidates, history)
        val albums = networkResult { catalogRepository.searchAlbums(latest.artist) }.orEmpty().filter {
            com.beatly.app.core.domain.util.ArtistFilter.key(it.artistName.orEmpty()) ==
                com.beatly.app.core.domain.util.ArtistFilter.key(latest.artist)
        }
        val mixes = networkResult { catalogRepository.searchPlaylists(latest.artist) }.orEmpty()
        _uiState.update { it.copy(artists = listOfNotNull(artist), albums = albums, mixes = mixes) }
    }

    private fun HomeSection.isPersonal() =
        title.startsWith("Porque escuchas ") || title.startsWith("Tu mix de ")

    fun load() {
        _uiState.update {
            it.copy(isLoading = true, error = null, greeting = greetingForCurrentHour())
        }
        viewModelScope.launch {
            val discovery = async {
                val mixes = async { catalogRepository.searchPlaylists("pop latino") }
                val albums = async { catalogRepository.searchAlbums("pop") }
                mixes.await() to albums.await()
            }
            val sections = coroutineScope {
                val semaphore = Semaphore(MAX_HOME_SECTIONS)
                SECTION_QUERIES
                    .map { (title, query) ->
                        async {
                            semaphore.withPermit {
                                buildSection(title, query)
                            }
                        }
                    }
                    .awaitAll()
            }.filter { it.tracks.isNotEmpty() }

            val (mixes, albums) = discovery.await()
            _uiState.update {
                it.copy(
                    mixes = it.mixes.ifEmpty { mixes },
                    albums = it.albums.ifEmpty { albums },
                    isLoading = false,
                    sections = it.sections.filter { section -> section.isPersonal() } + sections,
                    error = if (sections.isEmpty()) "No se pudo cargar. Revisa tu conexión." else null,
                )
            }
        }
    }

    /** Shows music for a mood chip; choosing the same chip again goes back to the home feed. */
    fun selectMood(label: String) {
        moodJob?.cancel()
        val query = MOODS[label]
        if (query == null || _uiState.value.mood == label) {
            _uiState.update {
                it.copy(mood = null, moodTracks = emptyList(), moodPlaylists = emptyList(), isLoadingMood = false)
            }
            return
        }
        _uiState.update {
            it.copy(mood = label, moodTracks = emptyList(), moodPlaylists = emptyList(), isLoadingMood = true)
        }
        moodJob = viewModelScope.launch {
            val playlists = networkResult { catalogRepository.searchPlaylists(query) }.orEmpty()
            _uiState.update { it.copy(moodPlaylists = playlists) }
            val tracks = playlists.firstOrNull()
                ?.let { first -> networkResult { catalogRepository.playlistTracks(first.id) } }
                .orEmpty()
                .ifEmpty { networkResult { catalogRepository.searchTracks(query) }.orEmpty() }
            _uiState.update { it.copy(moodTracks = tracks.take(MAX_MOOD_TRACKS), isLoadingMood = false) }
        }
    }

    fun play(track: Track, queue: List<Track>) {
        // Home rows mix unrelated artists: continue with music like the chosen song instead.
        // With autoplay off the row is played as it is.
        playerConnection.playRadio(track, queue.ifEmpty { listOf(track) }.distinctBy { it.id })
    }

    fun playAll(tracks: List<Track>) {
        if (tracks.isNotEmpty()) playerConnection.setQueue(tracks, 0)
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

    private suspend fun safeSearch(query: String): List<Track> =
        runCatching { musicRepository.search(query, page = 1) }.getOrDefault(emptyList())

    /**
     * Las fuentes de audio públicas (Piped/Invidious) mueren con frecuencia y dejan el Inicio en
     * blanco con "No se pudo cargar". El catálogo de Deezer siempre responde, así que si las
     * fuentes de audio no traen nada, la sección se llena con Deezer: Inicio NUNCA queda vacío.
     */
    private suspend fun buildSection(title: String, query: String): HomeSection {
        val online = safeSearch(query)
        if (online.isNotEmpty()) return HomeSection(title, online)
        val catalog = runCatching { catalogRepository.searchTracks(query, 1) }
            .getOrDefault(emptyList())
        return HomeSection(title, catalog)
    }

    private fun greetingForCurrentHour(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Buenos días"
            in 12..18 -> "Buenas tardes"
            else -> "Buenas noches"
        }
    }

    companion object {
        /** Chip label to catalogue search. */
        val MOODS = linkedMapOf(
            "Para entrenar" to "entrenamiento gym",
            "Relajación" to "relax en español",
            "Para sentirte bien" to "buen rollo exitos",
            "Fiesta" to "fiesta latina",
            "Romance" to "romanticas en español",
            "Concentración" to "concentracion instrumental",
            "Tristeza" to "desamor",
        )
        private const val MAX_MOOD_TRACKS = 40

        private val SECTION_QUERIES = listOf(
            "Tendencias globales" to "top hits 2026",
            "Nuevos lanzamientos" to "new music 2026",
            "Populares ahora" to "popular songs 2026",
        )
        private const val MAX_HOME_SECTIONS = 2
        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
