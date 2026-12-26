package com.beatly.app.core.player

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import com.beatly.app.core.data.download.DownloadManager
import com.beatly.app.core.data.download.TrackCovers
import com.beatly.app.core.data.preferences.RecentTrack
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.core.net.toUri
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.beatly.app.MainActivity
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.repository.LikeRepository
import com.beatly.app.core.domain.repository.MusicRepository
import com.beatly.app.core.recommendation.RecommendationEngine
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val musicRepository: MusicRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioCache: AudioCache by inject()
    private val recovery: PlaybackRecovery by inject()
    private val downloads: DownloadManager by inject()
    private val trackCovers: TrackCovers by inject()
    private var coverJob: Job? = null
    private val resolvedUrls get() = audioCache.resolvedUrls
    private var cacheJob: Job? = null
    private val failedUrls = mutableSetOf<String>()
    private val retryCounts = ConcurrentHashMap<String, Int>()
    private var refreshJob: Job? = null
    private var playbackGeneration = 0L
    private val recommendations: RecommendationEngine by inject()
    private val preferences: UserPreferences by inject()
    private val registry: TrackRegistry by inject()
    private val sleepTimer: SleepTimer by inject()
    private val listening = ListeningProgress()
    private var listeningJob: Job? = null
    private var radio: RadioController? = null
    private val likes: LikeRepository by inject()
    private var likedIds: Set<String> = emptySet()

    override fun onCreate() {
        super.onCreate()

        setMediaNotificationProvider(
            androidx.media3.session.DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(com.beatly.app.R.drawable.ic_stat_beatly)
            },
        )
        val loadErrors = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
                if (generateSequence<Throwable>(loadErrorInfo.exception) { it.cause }.any {
                    it is NoAudioException || (
                        it is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException &&
                            it.responseCode in setOf(401, 403, 404, 410, 416)
                        )
                }) {
                    C.TIME_UNSET
                } else {
                    super.getRetryDelayMsFor(loadErrorInfo)
                }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(audioCache.factory)
            .setLoadErrorHandlingPolicy(loadErrors)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 120_000, 1_500, 3_000)
                    .build()
            )
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()

        sleepTimer.attach(player)
        scope.launch {
            preferences.skipSilenceEnabled.distinctUntilChanged().collect { enabled ->
                player.skipSilenceEnabled = enabled
            }
        }
        observeListening(player)
        radio = RadioController(player, scope, recommendations, preferences, registry)
            .also { player.addListener(it) }

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    recovery.state.value = null
                }
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                playbackGeneration++
                recovery.state.value = null
                audioCache.clearPlaybackOverrides()
                coverJob?.cancel()
                updateArtwork(player)
                refreshJob?.cancel()
                retryCounts.clear()
                failedUrls.clear()
                cacheJob?.cancel()
                cacheJob = null
                if (player.isPlaying) cacheCurrentTrack(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (coverJob?.isActive != true) updateArtwork(player)
                    cacheCurrentTrack(player)
                } else {
                    cacheJob?.cancel()
                    cacheJob = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val item = player.currentMediaItem ?: return
                val known = registry[item.mediaId]
                    ?: item.localConfiguration?.uri?.toString()?.let(PlaybackRequest::decode)
                val title = known?.title ?: item.mediaMetadata.title?.toString().orEmpty()
                val exhausted = generateSequence<Throwable>(error) { it.cause }.any { it is NoAudioException }
                if (!isOnline()) {
                    finishFailedPlayback(player, "Sin conexión. Puedes reintentar al volver a conectarte.")
                    return
                }
                // The resolver already tried all sources for this recording.
                if (exhausted || !error.isRecoverableAudioError() || known == null) {
                    android.util.Log.w("BeatlyPlayer", "No se pudo reproducir \"$title\": ${error.errorCodeName}")
                    finishFailedPlayback(player)
                    return
                }
                val track = known
                val attempt = retryCounts.merge(track.id, 1, Int::plus) ?: return
                if (attempt > MAX_ALTERNATE_STREAMS) {
                    finishFailedPlayback(player)
                    return
                }
                val failedUrl = resolvedUrls.remove(track.id)
                // A dropped connection says nothing about the link: try it once more first.
                val connectionDropped = attempt == 1 && failedUrl != null && error.errorCode in setOf(
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                )
                if (!connectionDropped) failedUrl?.let { failedUrls.add(it) }
                val excluded = failedUrls.toSet()
                LogPlayback.retry(track, error, attempt)
                val position = player.currentPosition
                val generation = playbackGeneration
                recovery.state.value = PlaybackRecovery.Status(track.id)
                refreshJob?.cancel()
                refreshJob = scope.launch {
                    cacheJob?.cancel()
                    withTimeoutOrNull(CACHE_STOP_TIMEOUT_MS) { cacheJob?.join() }
                    if (connectionDropped) delay(RECONNECT_DELAY_MS)
                    val playable = try {
                        musicRepository.resolvePlayable(
                            track,
                            forceRefresh = !connectionDropped,
                            excludedAudioUrls = excluded,
                        )
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.w("BeatlyPlayer", "Falló la búsqueda de otra fuente", error)
                        null
                    }
                    if (playbackGeneration != generation || player.currentMediaItem?.mediaId != track.id) {
                        return@launch
                    }
                    if (playable == null || playable.audioUrl.isBlank() && playable.localUri.isNullOrBlank()) {
                        finishFailedPlayback(player)
                        return@launch
                    }
                    // Keep what is already cached only when the very same link is being resumed.
                    if (!connectionDropped || playable.audioUrl != failedUrl) audioCache.invalidate(track.id)
                    audioCache.useForPlayback(playable)
                    player.seekTo(position)
                    player.prepare()
                }
            }
        })

        mediaSession = MediaSession.Builder(this, RadioAwarePlayer(player) { radio })
            .setSessionActivity(sessionActivityPendingIntent())
            .setCallback(sessionCallback)
            .setMediaButtonPreferences(NotificationButtons.build(liked = false, shuffleEnabled = false))
            .build()

        // The heart and shuffle icons follow the app: another song, a like made inside it, etc.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) =
                refreshNotificationButtons()

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
                refreshNotificationButtons()
        })
        scope.launch {
            likes.observeLikedIds().collect { ids ->
                likedIds = ids
                refreshNotificationButtons()
            }
        }
    }

    private fun cacheCurrentTrack(player: Player) {
        val track = currentTrack(player) ?: return
        if (cacheJob?.isActive == true) return
        cacheJob = scope.launch {
            val network = getSystemService(android.net.ConnectivityManager::class.java)
            combine(preferences.automaticDownload, preferences.prefetchEnabled, ::Pair)
                .distinctUntilChanged()
                .collectLatest { (mode, prefetchEnabled) ->
                    var prefetched = false
                    while (player.isPlaying && player.currentMediaItem?.mediaId == track.id) {
                        if (audioCache.isCached(track.id) || !track.localUri.isNullOrBlank()) {
                            mode.type?.let { downloads.saveFromPlayback(track, it) }
                            return@collectLatest
                        }

                        val canPrefetch = prefetchEnabled && network?.isActiveNetworkMetered == false
                        if ((!canPrefetch || prefetched) && mode.type == null) return@collectLatest
                        val remaining = (player.duration - player.currentPosition).coerceAtLeast(0L)
                        val buffered = player.bufferedPosition - player.currentPosition
                        if (canPrefetch && !prefetched && remaining > 0L && buffered >= minOf(remaining, 15_000L)) {
                            prefetched = true
                            try {
                                audioCache.prefetch(track)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                android.util.Log.d("BeatlyCache", "Audio parcial conservado: ${error.message}")
                            }
                        }
                        delay(1_000)
                    }
                }
        }
    }

    private fun updateArtwork(player: Player) {
        val item = player.currentMediaItem ?: return
        val track = currentTrack(player) ?: return
        coverJob = scope.launch {
            val saved = try {
                trackCovers.saveIfMissing(track)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                android.util.Log.w("BeatlyArtwork", "No se pudo guardar la portada de ${track.id}", error)
                return@launch
            } ?: return@launch
            val current = player.currentMediaItem ?: return@launch
            if (current.mediaId != item.mediaId || current.localConfiguration != item.localConfiguration) {
                return@launch
            }
            val uri = saved.toUri()
            if (current.mediaMetadata.artworkUri == uri && current.mediaMetadata.artworkData == null) {
                return@launch
            }
            val metadata = current.mediaMetadata.buildUpon().setArtworkData(null, null).setArtworkUri(uri).build()
            // A metadata-only update keeps the same media source and playback position.
            player.replaceMediaItem(player.currentMediaItemIndex, current.buildUpon().setMediaMetadata(metadata).build())
        }
    }

    private fun observeListening(player: Player) {
        fun sample(transitioned: Boolean = false) {
            val heard = listening.update(currentTrack(player), player.isPlaying, SystemClock.elapsedRealtime(), transitioned)
                ?: return
            val playedAt = System.currentTimeMillis()
            scope.launch { preferences.recordListen(RecentTrack.from(heard), playedAt) }
        }

        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                sample(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION))
                if (player.isPlaying && listeningJob?.isActive != true) {
                    listeningJob = scope.launch {
                        while (player.isPlaying) {
                            delay(1_000L)
                            sample()
                        }
                    }
                } else if (!player.isPlaying) {
                    listeningJob?.cancel()
                }
            }
        })
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult = NotificationButtons.connectionResult(session)

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val player = session.player
            when (customCommand.customAction) {
                NotificationButtons.ACTION_TOGGLE_LIKE -> {
                    val track = currentTrack(player)
                        ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    scope.launch { likes.toggleLike(track) }
                }

                NotificationButtons.ACTION_TOGGLE_SHUFFLE -> {
                    val enabled = !player.shuffleModeEnabled
                    player.shuffleModeEnabled = enabled
                    scope.launch { preferences.setShuffle(enabled) }
                }

                else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private fun currentTrack(player: Player): com.beatly.app.core.domain.model.Track? {
        val item = player.currentMediaItem ?: return null
        return registry[item.mediaId]
            ?: item.localConfiguration?.uri?.toString()?.let(PlaybackRequest::decode)
    }

    private fun refreshNotificationButtons() {
        val session = mediaSession ?: return
        val player = session.player
        session.setMediaButtonPreferences(
            NotificationButtons.build(
                liked = player.currentMediaItem?.mediaId?.let { it in likedIds } == true,
                shuffleEnabled = player.shuffleModeEnabled,
            ),
        )
    }

    private fun isOnline(): Boolean {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun finishFailedPlayback(
        player: Player,
        message: String = "No encontramos audio completo. Puedes reintentar esta canción.",
    ) {
        val trackId = player.currentMediaItem?.mediaId ?: return
        retryCounts.remove(trackId)
        failedUrls.clear()
        audioCache.clearPlaybackOverrides()
        player.pause()
        recovery.state.value = PlaybackRecovery.Status(trackId, message)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        sleepTimer.detach()
        scope.cancel()
        recovery.state.value = null
        audioCache.clearPlaybackOverrides()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun sessionActivityPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun PlaybackException.isRecoverableAudioError(): Boolean =
        errorCodeName.startsWith("ERROR_CODE_IO_") ||
            errorCodeName.startsWith("ERROR_CODE_PARSING_") || errorCode in setOf(
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        )

    private object LogPlayback {
        fun retry(track: com.beatly.app.core.domain.model.Track, error: PlaybackException, attempt: Int) {
            android.util.Log.w(
                "BeatlyPlayer",
                "Intento alterno $attempt para ${track.artist} - ${track.title}; " +
                    "error=${error.errorCodeName}, causa=${error.cause?.javaClass?.simpleName}",
            )
        }
    }

    private companion object {
        const val MAX_ALTERNATE_STREAMS = 3
        const val CACHE_STOP_TIMEOUT_MS = 3_000L
        const val RECONNECT_DELAY_MS = 1_500L
    }
}
