package com.beatly.app.feature.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackDownloadUi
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
) : ViewModel() {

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

    init {
        load()
        viewModelScope.launch {
            userPreferences.recentTracks
                .map { rows -> rows.take(8).map { it.toTrack() } }
                .distinctUntilChanged()
                .collectLatest { history ->
                    val seed = history.firstOrNull() ?: return@collectLatest
                    val artists = catalogRepository.searchArtists(seed.artist)
                    val artist = artists.firstOrNull {
                        com.beatly.app.core.domain.util.TrackMatcher.normalize(it.name) ==
                            com.beatly.app.core.domain.util.TrackMatcher.normalize(seed.artist)
                    } ?: return@collectLatest
                    val related = catalogRepository.artistRelated(artist.id).take(4)
                    val albums = catalogRepository.searchAlbums(seed.artist).filter {
                        com.beatly.app.core.domain.util.TrackMatcher.normalize(it.artistName.orEmpty()) ==
                            com.beatly.app.core.domain.util.TrackMatcher.normalize(seed.artist)
                    }
                    val mixes = catalogRepository.searchPlaylists(seed.artist)
                    _uiState.update { it.copy(artists = (listOf(artist) + related).distinctBy { row -> row.id }, albums = albums, mixes = mixes) }
                    val heard = history.map { com.beatly.app.core.domain.util.TrackMatcher.dedupeKey(it.title, it.artist) }.toSet()
                    val groups = coroutineScope {
                        (listOf(artist) + related).map { candidate -> async {
                            catalogRepository.artistTopTracks(candidate.id).take(10)
                        } }.awaitAll()
                    }
                    val recommendations = (0 until 10).flatMap { index -> groups.mapNotNull { it.getOrNull(index) } }
                        .distinctBy { com.beatly.app.core.domain.util.TrackMatcher.dedupeKey(it.title, it.artist) }
                        .filter { com.beatly.app.core.domain.util.TrackMatcher.dedupeKey(it.title, it.artist) !in heard }
                    if (recommendations.isNotEmpty()) _uiState.update {
                        it.copy(sections = listOf(HomeSection("Porque escuchas ${seed.artist}", recommendations)) +
                            it.sections.filterNot { section -> section.title.startsWith("Porque escuchas ") })
                    }
                }
        }
    }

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
                    sections = it.sections.filter { section -> section.title.startsWith("Porque escuchas ") } + sections,
                    error = if (sections.isEmpty()) "No se pudo cargar. Revisa tu conexión." else null,
                )
            }
        }
    }

    fun play(track: Track, queue: List<Track>) {
        // Resolution happens inside PlayerConnection so playback starts on the very first tap.
        val effective = queue.ifEmpty { listOf(track) }.distinctBy { it.id }
        val index = effective.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playerConnection.setQueue(effective, index)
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

    private companion object {
        val SECTION_QUERIES = listOf(
            "Hecho para ti" to "music",
            "Tendencias globales" to "top hits 2026",
            "Nuevos lanzamientos" to "new music 2026",
            "Populares ahora" to "popular songs 2026",
        )
        const val MAX_HOME_SECTIONS = 2
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
