package com.beatly.app.core.player

import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player

/**
 * The player seen by the app, the notification and the lock screen. Plain ExoPlayer refuses "next"
 * when the song is last in the shuffle order or when the queue is about to run out, even though
 * more music is listed or on its way. Here "next" always does something:
 * the next song of the list when shuffle's order has run out, the start when repeating the whole
 * queue, or — with autoplay — the first of the similar songs the radio is fetching right now.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RadioAwarePlayer(
    player: Player,
    private val radio: () -> RadioController?,
) : ForwardingPlayer(player) {

    private val wrapped get() = wrappedPlayer

    private fun canAdvanceLater(): Boolean =
        wrapped.mediaItemCount > 0 && wrapped.repeatMode == Player.REPEAT_MODE_OFF &&
            radio()?.autoplayOn == true

    override fun getAvailableCommands(): Player.Commands {
        val commands = super.getAvailableCommands()
        if (wrapped.mediaItemCount == 0) return commands
        return commands.buildUpon()
            .addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            .build()
    }

    override fun isCommandAvailable(command: Int): Boolean = availableCommands.contains(command)

    override fun hasNextMediaItem(): Boolean =
        wrapped.hasNextMediaItem() || wrapped.currentMediaItemIndex < wrapped.mediaItemCount - 1 ||
            canAdvanceLater() || (wrapped.repeatMode == Player.REPEAT_MODE_ALL && wrapped.mediaItemCount > 0)

    override fun hasPreviousMediaItem(): Boolean =
        wrapped.hasPreviousMediaItem() || wrapped.currentMediaItemIndex > 0

    override fun seekToNext() = seekToNextMediaItem()

    override fun seekToNextMediaItem() {
        val index = wrapped.currentMediaItemIndex
        when {
            wrapped.hasNextMediaItem() -> wrapped.seekToNextMediaItem()
            index < wrapped.mediaItemCount - 1 -> wrapped.seekTo(index + 1, 0L)
            wrapped.repeatMode == Player.REPEAT_MODE_ALL && wrapped.mediaItemCount > 0 -> wrapped.seekTo(0, 0L)
            canAdvanceLater() -> {
                radio()?.skipToNext()
                return
            }
            else -> return
        }
        if (wrapped.playbackState == Player.STATE_IDLE) wrapped.prepare()
        wrapped.play()
    }

    override fun seekToPreviousMediaItem() {
        val index = wrapped.currentMediaItemIndex
        when {
            wrapped.hasPreviousMediaItem() -> wrapped.seekToPreviousMediaItem()
            index > 0 -> wrapped.seekTo(index - 1, 0L)
            else -> return
        }
        if (wrapped.playbackState == Player.STATE_IDLE) wrapped.prepare()
    }

    override fun seekToPrevious() {
        // Like every player: after a few seconds "previous" restarts the song.
        if (wrapped.currentPosition > RESTART_AFTER_MS || !hasPreviousMediaItem()) {
            wrapped.seekTo(0L)
        } else {
            seekToPreviousMediaItem()
        }
    }

    private companion object {
        const val RESTART_AFTER_MS = 3_000L
    }
}
