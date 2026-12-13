package com.beatly.app.core.player

import android.content.ComponentName
import android.content.Context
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
import com.beatly.app.core.domain.util.ArtistFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class PlayerConnection(
    private val context: Context,
    private val userPreferences: UserPreferences,
    private val registry: TrackRegistry,
    private val recovery: PlaybackRecovery,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var connecting = false
    private var pendingAction: ((MediaController) -> Unit)? = null
    private var savedQueue: PersistedQueue? = null
    private var autoplay = true
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        scope.launch {
            userPreferences.autoplayEnabled.collect { enabled ->
                autoplay = enabled
                _state.update { it.copy(autoplayEnabled = enabled) }
            }
        }
        scope.launch {
            recovery.state.collect { controller?.let(::syncPosition) }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState(player)
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_IS_PLAYING_CHANGED,
                )
            ) {
                persistQueue(player)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _state.update { it.copy(errorMessage = null) }
            mediaItem?.mediaId?.let { registry[it] }?.let(::rememberRecent)
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Error de reproducción: ${error.errorCodeName} - ${error.message}", error)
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

    fun playTrack(track: Track, queue: List<Track> = listOf(track), origin: PlaySource? = null) {
        val source = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        withController { mediaController ->
            setQueueInternal(mediaController, source, source.indexOfFirst { it.id == track.id }, origin)
        }
    }

    fun setQueue(tracks: List<Track>, startIndex: Int = 0, origin: PlaySource? = null) {
        if (tracks.isEmpty()) return
        withController { mediaController ->
            setQueueInternal(mediaController, tracks, startIndex, origin)
        }
    }

    /**
     * Plays [songs] of one artist from [track] and then wraps around to the earlier ones, so the
     * whole list is heard before autoplay brings in similar artists.
     */
    fun playArtist(track: Track, songs: List<Track>, origin: PlaySource? = null) {
        val start = songs.indexOfFirst { it.id == track.id }
        setQueue(if (start < 0) listOf(track) + songs else songs.drop(start) + songs.take(start), 0, origin)
    }

    /**
     * Spotify-style tap on a single song: play it and let autoplay continue with similar music.
     * With autoplay off, [fallbackQueue] is played as before.
     */
    fun playRadio(track: Track, fallbackQueue: List<Track> = listOf(track), origin: PlaySource? = null) {
        if (autoplay) {
            // Other songs of the same artist found alongside are queued at once, so "next" works
            // right away while autoplay brings in the similar music.
            val artist = ArtistFilter.key(track.artist)
            val same = fallbackQueue.filter { it.id != track.id && ArtistFilter.key(it.artist) == artist }
                .distinctBy { it.id }.take(SAME_ARTIST_AT_ONCE)
            setQueue(listOf(track) + same, 0, origin)
        } else {
            playTrack(track, fallbackQueue, origin)
        }
    }

    /** Plays [track] and follows it with similar music, turning autoplay on. */
    fun startRadio(track: Track) {
        autoplay = true
        scope.launch { userPreferences.setAutoplay(true) }
        withController { mediaController ->
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF) {
                mediaController.repeatMode = Player.REPEAT_MODE_OFF
                scope.launch { userPreferences.setRepeat(Player.REPEAT_MODE_OFF) }
            }
            setQueueInternal(mediaController, listOf(track), 0)
        }
    }

    /** Queues [track] right after the current song. */
    fun playNext(track: Track) {
        withController { mediaController ->
            if (mediaController.mediaItemCount == 0) {
                setQueueInternal(mediaController, listOf(track), 0)
            } else {
                registerTracks(listOf(track))
                mediaController.addMediaItem(mediaController.currentMediaItemIndex + 1, track.toMediaItem())
            }
        }
    }

    /** Replaces what comes next with songs similar to the current one. */
    fun startRadioFromCurrent() {
        val mediaController = controller ?: return
        scope.launch {
            userPreferences.setAutoplay(true)
            val current = mediaController.currentMediaItemIndex
            if (mediaController.repeatMode != Player.REPEAT_MODE_OFF) {
                mediaController.repeatMode = Player.REPEAT_MODE_OFF
                userPreferences.setRepeat(Player.REPEAT_MODE_OFF)
            }
            if (current + 1 < mediaController.mediaItemCount) {
                mediaController.removeMediaItems(current + 1, mediaController.mediaItemCount)
            }
            // In shuffle mode earlier rows can still come next, so the radio replaces them too.
            if (mediaController.shuffleModeEnabled && current > 0) mediaController.removeMediaItems(0, current)
            mediaController.play()
        }
    }

    fun setAutoplay(enabled: Boolean) {
        scope.launch { userPreferences.setAutoplay(enabled) }
    }

    fun addToQueue(track: Track) {
        withController { mediaController ->
            registerTracks(listOf(track))
            mediaController.addMediaItem(track.toMediaItem())
        }
    }

    /** Queue stable descriptors immediately; Media3 resolves each song when it actually loads. */
    private fun setQueueInternal(
        mediaController: MediaController,
        tracks: List<Track>,
        startIndex: Int,
        origin: PlaySource? = null,
    ) {
        _state.update { it.copy(errorMessage = null, source = origin) }
        registerTracks(tracks)
        mediaController.setMediaItems(tracks.map { it.toMediaItem() }, startIndex.coerceIn(0, tracks.lastIndex), 0L)
        mediaController.prepare()
        mediaController.play()
    }

    private fun registerTracks(tracks: List<Track>) = registry.register(tracks)

    private fun rememberRecent(track: Track) {
        scope.launch { userPreferences.addRecentTrack(RecentTrack.from(track)) }
    }

    fun playPause() {
        val mediaController = controller ?: return
        when {
            state.value.isRecovering -> mediaController.playWhenReady = !mediaController.playWhenReady
            mediaController.playbackState == Player.STATE_IDLE -> {
                recovery.state.value = null
                mediaController.prepare()
                mediaController.play()
            }
            mediaController.playbackState == Player.STATE_ENDED -> {
                mediaController.seekToDefaultPosition()
                mediaController.play()
            }
            mediaController.playWhenReady -> mediaController.pause()
            else -> mediaController.play()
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

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite() || speed !in 0.5f..2f) return
        controller?.setPlaybackSpeed(speed)
        scope.launch { userPreferences.setPlaybackSpeed(speed) }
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
                controller?.let { player ->
                    syncPosition(player)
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
            mediaController.setPlaybackSpeed(userPreferences.playbackSpeed.first().coerceIn(0.5f, 2f))
        }
    }

    private fun syncState(player: Player) {
        val mediaItem = player.currentMediaItem
        val metadata = mediaItem?.mediaMetadata
        val status = recovery.state.value?.takeIf { it.trackId == mediaItem?.mediaId }
        val recovering = status != null && status.failure == null
        _state.update {
            it.copy(
                mediaId = mediaItem?.mediaId,
                title = metadata?.title?.toString(),
                artist = metadata?.artist?.toString(),
                artworkUrl = metadata?.artworkUri?.toString(),
                currentTrack = mediaItem?.mediaId?.let { id -> registry[id] },
                errorMessage = status?.failure,
                isPlaying = player.isPlaying,
                isBuffering = recovering || player.playbackState == Player.STATE_BUFFERING,
                isRecovering = recovering,
                playWhenReady = player.playWhenReady,
                positionMs = player.currentPosition.coerceAtLeast(0L),
                durationMs = player.duration.toUsableDuration(),
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                playbackSpeed = player.playbackParameters.speed,
                shuffleEnabled = player.shuffleModeEnabled,
                repeatMode = player.repeatMode.toRepeatMode(),
                // "Next" always works: shuffle's order, the end of the queue (autoplay fetches more) and repeat-all included.
                hasNext = player.hasNextMediaItem() || player.currentMediaItemIndex < player.mediaItemCount - 1 ||
                    (player.mediaItemCount > 0 && player.repeatMode == Player.REPEAT_MODE_ALL) ||
                    (player.mediaItemCount > 0 && autoplay && player.repeatMode == Player.REPEAT_MODE_OFF),
                hasPrevious = player.hasPreviousMediaItem() || player.currentMediaItemIndex > 0,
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
        val count = player.mediaItemCount
        if (count == 0) {
            if (savedQueue != null) {
                savedQueue = null
                scope.launch { userPreferences.setLastQueue(null) }
            }
            return
        }

        val items = ArrayList<PersistedTrack>(count)
        var selectedIndex = 0
        for (index in 0 until count) {
            val item = player.getMediaItemAt(index)
            val metadata = item.mediaMetadata
            val known = registry[item.mediaId]
            // Songs appended by the service may reach this controller without their URI.
            val uri = item.localConfiguration?.uri?.toString()
                ?: known?.let { it.localUri?.takeIf(String::isNotBlank) ?: PlaybackRequest.encode(it) }
                ?: continue
            if (index == player.currentMediaItemIndex) selectedIndex = items.size
            items += PersistedTrack(
                id = item.mediaId,
                title = metadata.title?.toString().orEmpty(),
                artist = metadata.artist?.toString().orEmpty(),
                uri = uri,
                artwork = metadata.artworkUri?.toString(),
                track = known ?: PlaybackRequest.decode(uri),
            )
        }
        if (items.isEmpty()) return

        val snapshot = PersistedQueue(
            items = items,
            index = selectedIndex,
            positionMs = player.currentPosition.coerceAtLeast(0L),
        )
        if (snapshot == savedQueue) return
        savedQueue = snapshot
        scope.launch { userPreferences.setLastQueue(json.encodeToString(snapshot)) }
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

            val restored = persisted.items.map { row ->
                row.track ?: PlaybackRequest.decode(row.uri) ?: PlaybackRequest.restoreLegacy(
                    row.id, row.title, row.artist, row.uri, row.artwork,
                )
            }
            registerTracks(restored)
            val items = restored.map { it.toMediaItem() }
            val startIndex = persisted.index.coerceIn(0, items.size - 1)
            savedQueue = persisted
            mediaController.setMediaItems(items, startIndex, persisted.positionMs.coerceAtLeast(0L))
            mediaController.pause()
            mediaController.prepare()
        }
    }

    private fun syncPosition(player: Player) {
        val status = recovery.state.value?.takeIf { it.trackId == player.currentMediaItem?.mediaId }
        val recovering = status != null && status.failure == null
        _state.update {
            it.copy(
                errorMessage = status?.failure,
                isPlaying = player.isPlaying,
                isBuffering = recovering || player.playbackState == Player.STATE_BUFFERING,
                isRecovering = recovering,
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
        const val SAME_ARTIST_AT_ONCE = 10
        const val POSITION_INTERVAL_MS = 500L
        const val SAVE_POSITION_INTERVAL_MS = 5_000L
    }
}

private fun Int.toRepeatMode(): RepeatMode = when (this) {
    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
    else -> RepeatMode.OFF
}

@Serializable
internal data class PersistedTrack(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String,
    val artwork: String? = null,
    val track: Track? = null,
)

@Serializable
internal data class PersistedQueue(
    val items: List<PersistedTrack>,
    val index: Int,
    val positionMs: Long = 0L,
)
