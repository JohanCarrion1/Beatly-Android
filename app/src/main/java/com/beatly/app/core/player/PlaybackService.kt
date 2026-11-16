package com.beatly.app.core.player

import android.app.PendingIntent
import android.content.Intent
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
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.beatly.app.MainActivity
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.repository.MusicRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val musicRepository: MusicRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val resolvedUrls = ConcurrentHashMap<String, String>()
    private val retryCounts = ConcurrentHashMap<String, Int>()
    private var refreshJob: Job? = null
    private var playbackGeneration = 0L

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        // A browser-like User-Agent + cross-protocol redirects. Audius' CDN sits behind Cloudflare,
        // which can reject the default ExoPlayer UA — that made streams fail on-device even though
        // they work fine from a plain HTTP client.
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(NetworkConstants.USER_AGENT)
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "Accept-Language" to "es-ES,es;q=0.9,en;q=0.8",
                ),
            )
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
        val resolvingFactory = ResolvingDataSource.Factory(dataSourceFactory) { spec ->
            val track = PlaybackRequest.decode(spec.uri.toString())
            if (track == null) {
                spec
            } else {
                // Media3 invokes this on its loading thread, never the UI thread.
                val playable = runBlocking { musicRepository.resolvePlayable(track) }
                if (playable.audioUrl.isBlank() || playable.previewOnly) {
                    throw IOException("No hay audio completo verificado para " + track.artist + " — " + track.title)
                }
                resolvedUrls[track.id] = playable.audioUrl
                spec.withUri(playable.audioUrl.toUri())
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(resolvingFactory)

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
                    .setBufferDurationsMs(5_000, 15_000, 2_500, 3_000)
                    .build()
            )
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                playbackGeneration++
                refreshJob?.cancel()
                retryCounts.clear()
                resolvedUrls.clear()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!error.isRecoverableAudioError()) return
                val item = player.currentMediaItem ?: return
                val track = item.localConfiguration?.uri?.toString()?.let(PlaybackRequest::decode) ?: return
                val attempt = retryCounts.merge(track.id, 1, Int::plus) ?: return
                if (attempt > MAX_ALTERNATE_STREAMS) return
                val failedUrl = resolvedUrls.remove(track.id)
                val excluded = failedUrl?.let(::setOf).orEmpty()
                LogPlayback.retry(track, error, attempt)
                val position = player.currentPosition
                val generation = playbackGeneration
                refreshJob = scope.launch {
                    val playable = musicRepository.resolvePlayable(
                        track,
                        forceRefresh = true,
                        excludedAudioUrls = excluded,
                    )
                    if (playbackGeneration != generation || player.currentMediaItem?.mediaId != track.id ||
                        playable.audioUrl.isBlank()) return@launch
                    player.seekTo(position)
                    player.prepare()
                }
            }
        })

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPendingIntent())
            .build()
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
        scope.cancel()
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
    }
}
