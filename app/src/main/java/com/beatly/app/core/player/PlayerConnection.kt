package com.beatly.app.core.player

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.repository.DownloadRepository
import com.beatly.app.core.domain.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PlayerConnection(
    private val context: Context,
    private val userPreferences: UserPreferences,
    private val musicRepository: MusicRepository,
    private val downloads: DownloadRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var autoSkipJob: Job? = null
    private var queueLoadJob: Job? = null
    private var queueRestoreJob: Job? = null
    private var queueResolveJob: Job? = null
    private var connecting = false
    private val pendingActions = ArrayDeque<(MediaController) -> Unit>()
    private var savedQueue: PersistedQueue? = null
    private val knownTracks = HashMap<String, Track>()
    private val listeningProgress = ListeningProgress()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState(player)
            updateListening(player, events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                )
            ) {
                persistQueue(player)
            }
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
        val failedIndex = mediaController.currentMediaItemIndex
        val failedItem = mediaController.currentMediaItem?.mediaId
        autoSkipJob?.cancel()
        autoSkipJob = scope.launch {
            delay(AUTO_SKIP_DELAY_MS)
            _state.update { it.copy(errorMessage = null) }
            if (mediaController.playWhenReady && mediaController.hasNextMediaItem() &&
                mediaController.currentMediaItemIndex == failedIndex &&
                mediaController.currentMediaItem?.mediaId == failedItem &&
                mediaController.playerError != null
            ) {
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

                    while (pendingActions.isNotEmpty()) pendingActions.removeFirst()(mediaController)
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
        pendingActions.addLast(action)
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

    fun addToQueue(track: Track, onAdded: (Boolean) -> Unit) {
        withController { mediaController ->
            scope.launch {
                queueRestoreJob?.join()
                while (queueLoadJob?.isActive == true) queueLoadJob?.join()
                if (controller !== mediaController) return@launch
                if (mediaController.findTrackIndex(track.id) != null) {
                    onAdded(false)
                    return@launch
                }
                val loadedQueue = queueLoadJob
                registerTracks(listOf(track))
                mediaController.addMediaItem(track.toMediaItem())
                onAdded(true)

                val resolved = resolveIfNeeded(track, Semaphore(1))
                if (queueLoadJob === loadedQueue && controller === mediaController) {
                    replaceResolvedTrack(mediaController, track, resolved)
                }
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
        queueRestoreJob?.cancel()
        queueLoadJob?.cancel()
        queueResolveJob?.cancel()
        queueLoadJob = scope.launch {
            val index = startIndex.coerceIn(0, tracks.size - 1)
            val start = resolveIfNeeded(tracks[index], Semaphore(1))
            val items = tracks.toMutableList().apply { this[index] = start }
            knownTracks.clear()
            registerTracks(items)

            mediaController.setMediaItems(items.map { it.toMediaItem() }, index, 0L)
            mediaController.prepare()
            mediaController.play()
            queueResolveJob = scope.launch { resolveQueueInBackground(mediaController, items, index) }
        }
    }

    /** Resolves the remaining queue items and swaps them in as each one becomes playable. */
    private suspend fun resolveQueueInBackground(
        mediaController: MediaController,
        tracks: List<Track>,
        skipIndex: Int,
    ) = coroutineScope {
        val semaphore = Semaphore(RESOLVE_CONCURRENCY)
        tracks.filterIndexed { index, _ -> index != skipIndex }.map { track ->
            async {
                val resolved = resolveIfNeeded(track, semaphore)
                replaceResolvedTrack(mediaController, track, resolved)
            }
        }.awaitAll()
    }

    private fun replaceResolvedTrack(mediaController: MediaController, original: Track, resolved: Track) {
        if (resolved == original || (resolved.audioUrl.isBlank() && resolved.localUri.isNullOrBlank())) return
        val index = mediaController.findTrackIndex(resolved.id) ?: return
        if (knownTracks[resolved.id] != original) return
        knownTracks[resolved.id] = resolved
        mediaController.replaceMediaItem(index, resolved.toMediaItem())
        if (index == mediaController.currentMediaItemIndex && mediaController.playWhenReady &&
            mediaController.playbackState == Player.STATE_IDLE
        ) {
            mediaController.prepare()
        }
        persistQueue(mediaController)
    }

    private fun Player.findTrackIndex(id: String): Int? =
        (0 until mediaItemCount).firstOrNull { getMediaItemAt(it).mediaId == id }

    private suspend fun resolveIfNeeded(track: Track, semaphore: Semaphore): Track {
        if (track.localUri?.isNotBlank() == true) return track

        return semaphore.withPermit {
            val downloaded = runCatching { downloads.observeDownload(track.id).first() }.getOrNull()
            currentCoroutineContext().ensureActive()
            val localUri = downloaded?.localUri?.takeIf { it.isNotBlank() }
            if (localUri != null) return@withPermit track.copy(localUri = localUri)
            if (track.audioUrl.isNotBlank() && !track.previewOnly) return@withPermit track

            val resolved = runCatching { musicRepository.resolvePlayable(track) }.getOrDefault(track)
            currentCoroutineContext().ensureActive()
            Log.d(
                TAG,
                "Resolución de ${track.id}: ${resolved.source}",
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

    private fun updateListening(player: Player, transitioned: Boolean = false) {
        val track = player.currentMediaItem?.mediaId?.let(knownTracks::get)
        val heard = listeningProgress.update(track, player.isPlaying, SystemClock.elapsedRealtime(), transitioned)
            ?: return
        val playedAt = System.currentTimeMillis()
        scope.launch { userPreferences.recordListen(RecentTrack.from(heard), playedAt) }
    }

    fun playPause() {
        val mediaController = controller ?: return
        if (mediaController.playWhenReady && mediaController.playbackState != Player.STATE_ENDED &&
            mediaController.playerError == null
        ) {
            mediaController.pause()
        } else {
            if (mediaController.playbackState == Player.STATE_IDLE) mediaController.prepare()
            if (mediaController.playbackState == Player.STATE_ENDED) {
                mediaController.seekToDefaultPosition()
            }
            mediaController.play()
        }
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
            if (mediaController.playbackState == Player.STATE_IDLE) mediaController.prepare()
            mediaController.play()
        }
    }

    fun removeFromQueue(index: Int) {
        val mediaController = controller ?: return
        if (index in 0 until mediaController.mediaItemCount) {
            mediaController.removeMediaItem(index)
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val mediaController = controller ?: return
        val indices = 0 until mediaController.mediaItemCount
        if (from in indices && to in indices && from != to) mediaController.moveMediaItem(from, to)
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
        controller?.let(::persistQueue)
        queueRestoreJob?.cancel()
        queueLoadJob?.cancel()
        queueResolveJob?.cancel()
        autoSkipJob?.cancel()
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
                controller?.let { player ->
                    syncPosition(player)
                    updateListening(player)
                    val saved = savedQueue
                    if (player.isPlaying && saved != null &&
                        player.currentPosition - saved.positionMs >= SAVE_POSITION_INTERVAL_MS
                    ) {
                        persistQueue(player)
                    }
                }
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

    private fun persistQueue(player: Player) {
        if (player.mediaItemCount == 0) {
            if (savedQueue != null) {
                savedQueue = null
                scope.launch { userPreferences.setLastQueue(null) }
            }
            return
        }
        val items = List(player.mediaItemCount) { index ->
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            val track = knownTracks[item.mediaId]
            PersistedTrack(
                id = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                uri = track?.localUri ?: track?.audioUrl ?: item.localConfiguration?.uri?.toString().orEmpty(),
                artwork = metadata.artworkUri?.toString(),
                track = track?.let { RecentTrack.from(it) },
            )
        }
        val snapshot = PersistedQueue(
            items = items,
            index = player.currentMediaItemIndex.coerceIn(items.indices),
            positionMs = player.currentPosition.coerceAtLeast(0L),
        )
        if (snapshot == savedQueue) return
        savedQueue = snapshot
        scope.launch { userPreferences.setLastQueue(json.encodeToString(snapshot)) }
    }

    private fun restorePersistedQueue(mediaController: MediaController) {
        if (mediaController.mediaItemCount > 0) return
        queueRestoreJob = scope.launch {
            val raw = userPreferences.lastQueue.first()
            if (raw.isNullOrBlank()) return@launch
            val persisted = runCatching {
                json.decodeFromString(PersistedQueue.serializer(), raw)
            }.getOrNull() ?: return@launch
            if (persisted.items.isEmpty() || mediaController.mediaItemCount > 0 ||
                queueLoadJob?.isActive == true || controller !== mediaController
            ) return@launch

            val tracks = persisted.items.map(PersistedTrack::toTrack)
            registerTracks(tracks)
            savedQueue = persisted
            val startIndex = persisted.index.coerceIn(tracks.indices)
            mediaController.setMediaItems(
                tracks.map { it.toMediaItem() },
                startIndex,
                persisted.positionMs.coerceAtLeast(0L),
            )
            mediaController.pause()
            val current = tracks[startIndex]
            if (current.audioUrl.isNotBlank() || !current.localUri.isNullOrBlank()) mediaController.prepare()
            val unresolved = tracks.filter { it.audioUrl.isBlank() && it.localUri.isNullOrBlank() }
            if (unresolved.isNotEmpty()) {
                queueResolveJob = scope.launch { resolveQueueInBackground(mediaController, unresolved, -1) }
            }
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
        const val SAVE_POSITION_INTERVAL_MS = 5_000L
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
