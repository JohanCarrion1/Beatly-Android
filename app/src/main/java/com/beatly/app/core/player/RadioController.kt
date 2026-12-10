package com.beatly.app.core.player

import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.beatly.app.core.data.preferences.UserPreferences
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.networkResult
import com.beatly.app.core.recommendation.RecommendationEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Autoplay: when the queue is about to run out, appends songs similar to what is playing. Lives in
 * the playback service so it keeps working with the screen off. Also feeds the taste profile.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RadioController(
    private val player: Player,
    private val scope: CoroutineScope,
    private val engine: RecommendationEngine,
    private val preferences: UserPreferences,
    private val registry: TrackRegistry,
) : Player.Listener {

    private var job: Job? = null
    private var emptyFor: String? = null
    private var advanceWhenReady = false
    private var emptyRetries = 0

    /** True while autoplay is on: "next" may then wait for the radio instead of being unavailable. */
    @Volatile
    var autoplayOn = true
        private set

    /** "Next" at the end of the queue: fetch similar songs right now and jump to the first one. */
    fun skipToNext() {
        advanceWhenReady = true
        emptyFor = null
        emptyRetries = 0
        extendIfNeeded(force = true)
    }

    /** Songs this radio queued, and the last song the listener picked, which steers it. */
    private val addedByRadio = HashSet<String>()
    private var anchor: Track? = null

    /** Set while the service skips a broken song, so it does not count as the user disliking it. */
    var ignoreNextSkip = false

    init {
        scope.launch {
            preferences.autoplayEnabled.collect { enabled ->
                autoplayOn = enabled
                if (enabled) extendIfNeeded()
            }
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
            // The listener started something else.
            addedByRadio.clear()
            anchor = null
        }
        extendIfNeeded()
    }

    override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) extendIfNeeded()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = extendIfNeeded()

    override fun onRepeatModeChanged(repeatMode: Int) = extendIfNeeded()

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_ENDED) return
        // The last song finished: learn from it and continue with the radio.
        player.currentMediaItem?.let { learn(it, 1.0) }
        emptyFor = null
        extendIfNeeded()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        val old = oldPosition.mediaItem ?: return
        if (old.mediaId == newPosition.mediaItem?.mediaId) return
        when (reason) {
            Player.DISCONTINUITY_REASON_AUTO_TRANSITION -> learn(old, 1.0)
            Player.DISCONTINUITY_REASON_SEEK -> {
                if (ignoreNextSkip) {
                    ignoreNextSkip = false
                    return
                }
                val seconds = trackOf(old)?.durationSeconds?.takeIf { it > 0 } ?: return
                learn(old, (oldPosition.positionMs / (seconds * 1000.0)).coerceIn(0.0, 1.0))
            }
        }
    }

    private fun learn(item: MediaItem, listened: Double) {
        val track = trackOf(item) ?: return
        scope.launch { networkResult { engine.recordPlay(track, listened) } }
    }

    private fun trackOf(item: MediaItem): Track? =
        registry[item.mediaId] ?: item.localConfiguration?.uri?.toString()?.let(PlaybackRequest::decode)

    private fun extendIfNeeded(force: Boolean = false) {
        if (job?.isActive == true || (!force && !needsMore())) return
        job = scope.launch {
            if (!preferences.autoplayEnabled.first()) return@launch
            val current = player.currentMediaItem ?: return@launch
            val key = current.mediaId + "#" + player.mediaItemCount
            if (key == emptyFor) return@launch

            val index = player.currentMediaItemIndex
            val seeds = (maxOf(0, index - 2)..index).mapNotNull { trackOf(player.getMediaItemAt(it)) }
            if (seeds.isEmpty()) return@launch
            val queued = (0 until player.mediaItemCount).mapNotNull { trackOf(player.getMediaItemAt(it)) }
            val heard = preferences.recentTracks.first().map { it.toTrack() }

            (index downTo 0).asSequence().map { player.getMediaItemAt(it) }
                .firstOrNull { it.mediaId !in addedByRadio }
                ?.let(::trackOf)?.let { anchor = it }
            val chosen = anchor

            // The very first batch of a new radio is the quick one, so the queue fills at once.
            val quick = addedByRadio.isEmpty()
            val next = withTimeoutOrNull(TIMEOUT_MS) {
                networkResult {
                    if (quick) engine.recommend(seeds, queued + heard, count = QUICK_COUNT, anchor = chosen, fast = true)
                    else engine.recommend(seeds, queued + heard, anchor = chosen)
                }
            }.orEmpty()

            // The listener may have started something else while we were looking.
            val stillQueued = (0 until player.mediaItemCount).any {
                player.getMediaItemAt(it).mediaId == current.mediaId
            }
            if (!stillQueued) {
                job = null
                extendIfNeeded()
                return@launch
            }
            if (!needsMore() && !advanceWhenReady) return@launch
            val known = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
            val fresh = next.filter { it.id !in known }
            if (fresh.isEmpty()) {
                emptyFor = key
                Log.d(TAG, "Sin recomendaciones por ahora")
                // Often just a bad moment of the connection: try again a few times before giving up.
                if (emptyRetries++ < MAX_EMPTY_RETRIES) {
                    delay(RETRY_DELAY_MS)
                    emptyFor = null
                    job = null
                    extendIfNeeded(force = advanceWhenReady)
                } else {
                    advanceWhenReady = false
                }
                return@launch
            }
            emptyRetries = 0
            registry.register(fresh)
            addedByRadio.addAll(fresh.map { it.id })
            val ended = player.playbackState == Player.STATE_ENDED
            val firstNew = player.mediaItemCount
            player.addMediaItems(fresh.map { it.toMediaItem() })
            if (advanceWhenReady) {
                advanceWhenReady = false
                player.seekTo(firstNew, 0L)
                player.prepare()
                player.play()
            } else if (ended && player.playWhenReady) {
                player.seekTo(firstNew, 0L)
                player.prepare()
                player.play()
            }
            trimPlayed()
        }
    }

    private fun needsMore(): Boolean {
        if (player.mediaItemCount == 0 || player.repeatMode != Player.REPEAT_MODE_OFF) return false
        // Do not spend data on a restored queue that is still paused.
        if (!player.playWhenReady) return false
        val timeline = player.currentTimeline
        var index = player.currentMediaItemIndex
        var upcoming = 0
        while (upcoming <= LOW_WATER) {
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == androidx.media3.common.C.INDEX_UNSET) break
            upcoming++
        }
        return upcoming <= LOW_WATER
    }

    /** An endless radio must not grow the queue forever. */
    private fun trimPlayed() {
        val excess = player.currentMediaItemIndex - KEEP_PLAYED
        if (excess > 0 && !player.shuffleModeEnabled) player.removeMediaItems(0, excess)
    }

    private companion object {
        const val TAG = "BeatlyRadio"
        const val LOW_WATER = 2
        const val MAX_EMPTY_RETRIES = 3
        const val RETRY_DELAY_MS = 4_000L
        const val QUICK_COUNT = 10
        const val KEEP_PLAYED = 50
        const val TIMEOUT_MS = 45_000L
    }
}
