package com.beatly.app.feature.youtubemusic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.data.youtube.YoutubeLibraryApi
import com.beatly.app.core.data.youtube.YoutubeLibraryEntry
import com.beatly.app.core.data.youtube.YoutubeLibraryFailure
import com.beatly.app.core.data.youtube.hasYoutubeLibraryScope
import com.beatly.app.core.data.youtube.toYoutubeLibraryFailure
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

internal data class YoutubeLibraryState(
    val connected: Boolean = false,
    val authorizing: Boolean = false,
    val loading: Boolean = false,
    val title: String? = null,
    val entries: List<YoutubeLibraryEntry> = emptyList(),
    val more: Boolean = false,
    val error: String? = null,
    val configurationUrl: String? = null,
)

internal class YoutubeLibraryViewModel(
    private val api: YoutubeLibraryApi,
    private val session: SessionManager,
) : ViewModel() {
    private val mutableState = MutableStateFlow(YoutubeLibraryState())
    val state = mutableState.asStateFlow()

    private var accessToken: String? = null
    private var rejectedToken: String? = null
    private var request: Job? = null
    private var generation = 0
    private var playlist: YoutubeLibraryEntry? = null
    private var nextPage: String? = null
    private val seenPages = mutableSetOf<String>()

    init {
        viewModelScope.launch { session.isLoggedIn.collect { if (!it) disconnect() } }
    }

    fun beginAuthorization(): Boolean {
        if (!session.isLoggedIn.value || mutableState.value.authorizing) return false
        mutableState.update { it.copy(authorizing = true, error = null) }
        return true
    }

    fun authorize(token: String?, grantedScopes: Collection<String>) {
        if (!mutableState.value.authorizing || !session.isLoggedIn.value) return
        if (token.isNullOrBlank()) {
            authorizationFailed("Google no concedió acceso a las playlists.")
            return
        }
        if (!hasYoutubeLibraryScope(grantedScopes)) {
            rejectedToken = token
            authorizationFailed("Acepta el permiso de lectura de YouTube para consultar tus playlists.")
            return
        }
        accessToken = token
        showPlaylists()
    }

    fun authorizationFailed(message: String?) {
        if (mutableState.value.authorizing) mutableState.update { it.copy(authorizing = false, error = message) }
    }

    fun disconnect(): String? {
        val previous = accessToken ?: takeRejectedToken()
        accessToken = null
        rejectedToken = null
        resetRequests()
        playlist = null
        mutableState.value = YoutubeLibraryState()
        return previous
    }

    fun takeRejectedToken(): String? = rejectedToken.also { rejectedToken = null }

    fun showPlaylists() = open(null)

    fun showTracks(entry: YoutubeLibraryEntry) = open(entry)

    fun loadMore() {
        val page = nextPage ?: return
        if (!mutableState.value.loading) load(page)
    }

    fun retry() {
        if (mutableState.value.entries.isEmpty()) open(playlist) else loadMore()
    }

    private fun open(entry: YoutubeLibraryEntry?) {
        if (accessToken == null) return
        resetRequests()
        playlist = entry
        mutableState.value = YoutubeLibraryState(connected = true, title = entry?.title)
        load(null)
    }

    private fun resetRequests() {
        generation++
        request?.cancel()
        nextPage = null
        seenPages.clear()
    }

    private fun load(page: String?) {
        val token = accessToken ?: return
        val selected = playlist
        val currentGeneration = generation
        mutableState.update { it.copy(loading = true, error = null, configurationUrl = null) }
        request = viewModelScope.launch {
            try {
                val response = if (selected == null) api.playlists("Bearer $token", page)
                else api.tracks("Bearer $token", selected.id, page)
                if (currentGeneration != generation) return@launch
                if (page != null) seenPages.add(page)
                nextPage = response.nextPageToken?.takeIf { it.isNotBlank() && it !in seenPages }
                val found = response.items.mapNotNull { it.toEntry(playlist = selected == null) }
                mutableState.update {
                    it.copy(entries = (it.entries + found).distinctBy(YoutubeLibraryEntry::id), more = nextPage != null)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (currentGeneration != generation) return@launch
                val failure = (error as? HttpException)?.toYoutubeLibraryFailure()
                    ?: YoutubeLibraryFailure("No se pudo cargar la biblioteca. Inténtalo de nuevo.")
                if (failure.requiresReauthorization) rejectedToken = disconnect()
                mutableState.update {
                    it.copy(error = failure.message, configurationUrl = failure.configurationUrl)
                }
            } finally {
                if (currentGeneration == generation) mutableState.update { it.copy(loading = false) }
            }
        }
    }
}
