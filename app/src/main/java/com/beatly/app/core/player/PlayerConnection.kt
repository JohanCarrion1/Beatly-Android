package com.beatly.app.core.player

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PlayerConnection(
    private val context: Context,
    private val userPreferences: UserPreferences,
    private val musicRepository: MusicRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var autoSkipJob: Job? = null
    private var connecting = false
    private var pendingAction: ((MediaController) -> Unit)? = null
    private var lastQueueSignature: String? = null
    private val knownTracks = HashMap<String, Track>()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState(player)
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Error de reproducción: ${error.errorCodeName} - ${error.message}", error)
            _state.update { it.copy(errorMessage = PLAYBACK_ERROR_MESSAGE) }
            scheduleAutoSkip()
        }
    }

    /**
     * When a track cannot be played (bad/empty URL, HTTP error, codec issue...) we show a short
     * message and jump to the next item so playback never gets stuck at 0:00 forever.
     */
    private fun scheduleAutoSkip() {
        val mediaController = controller ?: return
        autoSkipJob?.cancel()
        autoSkipJob = scope.launch {
            delay(AUTO_SKIP_DELAY_MS)
            _state.update { it.copy(errorMessage = null) }
            if (mediaController.hasNextMediaItem()) {
                mediaController.seekToNextMediaItem()
                mediaController.prepare()
                mediaController.play()
            }
        }
    }

    fun connect() {
        if (controller != null || connecting) return
        connecting = true

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()

        future.addListener(
            {
                connecting = false
                try {
                    val mediaController = future.get()
                    if (controller != null) {
                        mediaController.release()
                        return@addListener
                    }
                    controller = mediaController
                    mediaController.addListener(listener)
                    syncState(mediaController)
                    startPositionUpdates()
                    restorePersistedModes(mediaController)
                    restorePersistedQueue(mediaController)

                    val pending = pendingAction
                    pendingAction = null
                    pending?.invoke(mediaController)
                } catch (error: Throwable) {
                    Log.e(TAG, "No se pudo conectar con el reproductor", error)
                    // The queued action stays pending so the next play/queue call retries connect().
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    /**
     * Runs [action] as soon as a [MediaController] is available. If the service is not connected yet
     * (or a previous connection attempt failed), the action is stored and executed after connecting,
     * so playback started from a tap is never silently dropped.
     */
    private fun withController(action: (MediaController) -> Unit) {
        val mediaController = controller
        if (mediaController != null) {
            action(mediaController)
            return
        }
        pendingAction = { action(it) }
        connect()
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track)) {
        val source = queue.ifEmpty { listOf(track) }
        withController { mediaController ->
            setQueueInternal(mediaController, source, source.indexOfFirst { it.id == track.id })
        }
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        withController { mediaController ->
            setQueueInternal(mediaController, tracks, startIndex)
        }
    }

    fun addToQueue(track: Track) {
        withController { mediaController ->
            scope.launch {
                val resolved = resolveIfNeeded(track, Semaphore(1))
                registerTracks(listOf(resolved))
                mediaController.addMediaItem(resolved.toMediaItem())
            }
        }
    }

    /**
     * The user taps Play and audio starts as soon as the *tapped* track is resolved; the rest of
     * the queue is handed to the player immediately and upgraded in the background. This avoids a
     * long silent wait while every item of a 20-track queue is looked up.
     */
    private fun setQueueInternal(mediaController: MediaController, tracks: List<Track>, startIndex: Int) {
        autoSkipJob?.cancel()
        _state.update { it.copy(errorMessage = null) }
        Log.d(TAG, "Play solicitado: ${tracks.getOrNull(startIndex)?.title} - ${tracks.getOrNull(startIndex)?.artist}")
        scope.launch {
            val index = startIndex.coerceIn(0, tracks.size - 1)
            val start = resolveIfNeeded(tracks[index], Semaphore(1))
            val items = tracks.toMutableList().apply { this[index] = start }
            registerTracks(items)

            mediaController.setMediaItems(items.map { it.toMediaItem() }, index, 0L)
            mediaController.prepare()
            mediaController.play()
            start.takeIf { it.audioUrl.isNotBlank() }?.let(::rememberRecent)

            resolveQueueInBackground(mediaController, items, index)
        }
    }

    /** Resolves the remaining queue items and swaps them in as each one becomes playable. */
    private fun resolveQueueInBackground(mediaController: MediaController, tracks: List<Track>, skipIndex: Int) {
        scope.launch {
            val semaphore = Semaphore(RESOLVE_CONCURRENCY)
            coroutineScope {
                tracks.mapIndexed { index, track ->
                    async {
                        if (index == skipIndex) return@async
                        val resolved = resolveIfNeeded(track, semaphore)
                        if (resolved.audioUrl.isBlank()) return@async
                        knownTracks[resolved.id] = resolved
                        // Guard against the queue having changed under us (reorder/remove).
                        if (index < mediaController.mediaItemCount &&
                            mediaController.getMediaItemAt(index).mediaId == resolved.id
                        ) {
                            runCatching { mediaController.replaceMediaItem(index, resolved.toMediaItem()) }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    private suspend fun resolveIfNeeded(track: Track, semaphore: Semaphore): Track {
        if (track.localUri?.isNotBlank() == true) return track
        if (track.audioUrl.isNotBlank() && !track.previewOnly) return track

        return semaphore.withPermit {
            val resolved = runCatching { musicRepository.resolvePlayable(track) }.getOrDefault(track)
            Log.d(
                TAG,
                "queue resolve \"${track.artist} - ${track.title}\": " +
                    "${track.audioUrl.ifBlank { "<sin url>" }} -> " +
                    "${resolved.audioUrl.ifBlank { "<sin url>" }} (${resolved.source})",
            )
            if (resolved.audioUrl.isBlank()) {
                Log.w(TAG, "¡ATENCIÓN! \"${track.title}\" se queda sin URL de audio")
            }
            resolved
        }
    }

    private fun registerTracks(tracks: List<Track>) {
        tracks.forEach { knownTracks[it.id] = it }
    }

    private fun rememberRecent(track: Track) {
        scope.launch { userPreferences.addRecentTrack(RecentTrack.from(track)) }
    }

    fun playPause() {
        val mediaController = controller ?: return
        if (mediaController.isPlaying) mediaController.pause() else mediaController.play()
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun playAt(index: Int) {
        val mediaController = controller ?: return
        if (index in 0 until mediaController.mediaItemCount) {
            mediaController.seekTo(index, 0L)
            mediaController.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val mediaController = controller ?: return
        if (index in 0 until mediaController.mediaItemCount) {
            mediaController.removeMediaItem(index)
        }
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun setShuffle(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
        scope.launch { userPreferences.setShuffle(enabled) }
    }

    fun toggleRepeat() {
        val mediaController = controller ?: return
        val next = when (mediaController.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mediaController.repeatMode = next
        scope.launch { userPreferences.setRepeat(next) }
    }

    fun release() {
        positionJob?.cancel()
        positionJob = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    private fun startPositionUpdates() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                controller?.let(::syncPosition)
                delay(POSITION_INTERVAL_MS)
            }
        }
    }

    private fun restorePersistedModes(mediaController: MediaController) {
        scope.launch {
            val shuffle = userPreferences.shuffleEnabled.first()
            val repeat = userPreferences.repeatMode.first()
            mediaController.shuffleModeEnabled = shuffle
            mediaController.repeatMode = repeat
        }
    }

    private fun syncState(player: Player) {
        val mediaItem = player.currentMediaItem
        val metadata = mediaItem?.mediaMetadata
        _state.update {
            it.copy(
                mediaId = mediaItem?.mediaId,
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                artworkUrl = metadata?.artworkUri?.toString(),
                currentTrack = mediaItem?.mediaId?.let(knownTracks::get),
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.toUsableDuration(),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode.toRepeatMode(),
                hasNext = player.hasNextMediaItem(),
                hasPrevious = player.hasPreviousMediaItem(),
                queue = buildQueue(player),
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            )
        }
        persistQueueIfChanged(player)
    }

    private fun buildQueue(player: Player): List<QueueItem> = buildList {
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            add(
                QueueItem(
                    mediaId = item.mediaId,
                    title = metadata.title?.toString(),
                    artist = metadata.artist?.toString(),
                    artworkUrl = metadata.artworkUri?.toString(),
                ),
            )
        }
    }

    private fun persistQueueIfChanged(player: Player) {
        val count = player.mediaItemCount
        if (count == 0) return

        val items = ArrayList<PersistedTrack>(count)
        for (index in 0 until count) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            val uri = item.localConfiguration?.uri?.toString() ?: continue
            items += PersistedTrack(
                id = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                uri = uri,
                artwork = metadata.artworkUri?.toString(),
            )
        }
        if (items.isEmpty()) return

        val index = player.currentMediaItemIndex.coerceIn(0, items.size - 1)
        val signature = items.joinToString("|") { it.id } + "#" + index
        if (signature == lastQueueSignature) return
        lastQueueSignature = signature

        scope.launch {
            val encoded = json.encodeToString(
                PersistedQueue.serializer(),
                PersistedQueue(items = items, index = index),
            )
            userPreferences.setLastQueue(encoded)
        }
    }

    private fun restorePersistedQueue(mediaController: MediaController) {
        if (mediaController.mediaItemCount > 0) return
        scope.launch {
            val raw = userPreferences.lastQueue.first()
            if (raw.isNullOrBlank()) return@launch
            val persisted = runCatching {
                json.decodeFromString(PersistedQueue.serializer(), raw)
            }.getOrNull() ?: return@launch
            if (persisted.items.isEmpty() || mediaController.mediaItemCount > 0) return@launch

            val items = persisted.items.map { track ->
                MediaItem.Builder()
                    .setMediaId(track.id)
                    .setUri(track.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artist)
                            .apply {
                                track.artwork?.takeIf { it.isNotBlank() }?.let { setArtworkUri(it.toUri()) }
                            }
                            .build(),
                    )
                    .build()
            }
            val startIndex = persisted.index.coerceIn(0, items.size - 1)
            mediaController.setMediaItems(items, startIndex, 0L)
            mediaController.prepare()
        }
    }

    private fun syncPosition(player: Player) {
        _state.update {
            it.copy(
                isPlaying = player.isPlaying,
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.toUsableDuration(),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
            )
        }
    }

    private fun Long.toUsableDuration(): Long =
        if (this == C.TIME_UNSET || this < 0L) 0L else this

    private companion object {
        const val TAG = "BeatlyPlayer"
        const val POSITION_INTERVAL_MS = 500L
        const val RESOLVE_CONCURRENCY = 2
        const val AUTO_SKIP_DELAY_MS = 3_000L
        const val PLAYBACK_ERROR_MESSAGE = "No se pudo reproducir. Intenta con otra canción"
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

@Serializable
private data class PersistedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val artwork: String? = null,
)

@Serializable
private data class PersistedQueue(
    val items: List<PersistedTrack>,
    val index: Int,
)
