package com.beatly.app.feature.player.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.player.PlayerConnection
import com.beatly.app.core.player.PlaySource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Lo que aparece al hacer scroll en el reproductor: artista, biografía, créditos y más del artista. */
data class PlayerInfo(
    val trackId: String? = null,
    val loading: Boolean = false,
    val artist: Artist? = null,
    val bio: String? = null,
    val album: Album? = null,
    val moreFromArtist: List<Track> = emptyList(),
)

class PlayerInfoViewModel(
    private val catalog: CatalogRepository,
    private val http: OkHttpClient,
    private val json: Json,
    private val player: PlayerConnection,
) : ViewModel() {
    private val _info = MutableStateFlow(PlayerInfo())
    val info: StateFlow<PlayerInfo> = _info.asStateFlow()
    private var job: Job? = null

    fun load(track: Track?) {
        if (track == null || _info.value.trackId == track.id) return
        job?.cancel()
        _info.value = PlayerInfo(trackId = track.id, loading = true)
        job = viewModelScope.launch {
            val result = withTimeoutOrNull(LOAD_TIMEOUT_MS) { fetch(track) }
            _info.value = (result ?: PlayerInfo()).copy(trackId = track.id, loading = false)
        }
    }

    private suspend fun fetch(track: Track): PlayerInfo = coroutineScope {
        val artistId = track.artistId
            ?: networkResult { catalog.searchArtists(track.artist).firstOrNull { sameName(it.name, track.artist) } }?.id
        val artistDeferred = async { artistId?.let { networkResult { catalog.artist(it) } } }
        val topDeferred = async { artistId?.let { networkResult { catalog.artistTopTracks(it) } }.orEmpty() }
        val albumDeferred = async { track.albumId?.let { networkResult { catalog.album(it) } } }
        val artist = artistDeferred.await()
        val bio = artist?.let { biography(it.name) }
        PlayerInfo(
            artist = artist,
            bio = bio,
            album = albumDeferred.await(),
            moreFromArtist = topDeferred.await().filter { it.id != track.id }.take(8),
        )
    }

    /** Resumen de Wikipedia (es, luego en). Solo se acepta si realmente habla de música. */
    private suspend fun biography(name: String): String? = withContext(Dispatchers.IO) {
        for (lang in listOf("es", "en")) {
            val text = networkResult { summary(lang, name) }
            if (!text.isNullOrBlank()) return@withContext text
        }
        null
    }

    private fun summary(lang: String, name: String): String? {
        val url = "https://$lang.wikipedia.org/api/rest_v1/page/summary/".toHttpUrl().newBuilder()
            .addPathSegment(name.replace(' ', '_')).build()
        val request = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", "Beatly/1.0 (Android)").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val obj = json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject
            if (obj["type"]?.jsonPrimitive?.contentOrNull == "disambiguation") return null
            val extract = obj["extract"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            return extract.takeIf { it.length >= MIN_BIO && MUSIC_WORDS.containsMatchIn(it) }
        }
    }

    fun playMore(track: Track, songs: List<Track>, artistName: String) =
        player.playTrack(track, songs, PlaySource("artista", artistName))

    private fun sameName(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    private companion object {
        const val LOAD_TIMEOUT_MS = 12_000L
        const val MIN_BIO = 60
        val MUSIC_WORDS = Regex(
            "music|músic|cantante|singer|rapper|raper|banda|band\\b|compositor|songwriter|dj\\b|grupo|trío|duo|dúo|reggaeton|trap|rock|pop",
            RegexOption.IGNORE_CASE,
        )
    }
}
