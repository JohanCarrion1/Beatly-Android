package com.beatly.app.core.player

import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand

/**
 * The two extra buttons of the media notification and lock screen, next to previous and next:
 * like (saved in "Tus me gusta") and shuffle.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object NotificationButtons {
    const val ACTION_TOGGLE_LIKE = "com.beatly.app.TOGGLE_LIKE"
    const val ACTION_TOGGLE_SHUFFLE = "com.beatly.app.TOGGLE_SHUFFLE"

    private val like = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)
    private val shuffle = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)

    /** Lets the system controls send our two commands. */
    fun connectionResult(session: MediaSession): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(
                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(like)
                    .add(shuffle)
                    .build(),
            )
            .build()

    /**
     * Overflow slots keep previous, play and next where they are; the system places these two
     * after them (on Android 13+, in the extra places of the media card).
     */
    fun build(liked: Boolean, shuffleEnabled: Boolean): List<CommandButton> = listOf(
        CommandButton.Builder(
            if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED,
        )
            .setDisplayName(if (liked) "Quitar de Me gusta" else "Me gusta")
            .setSessionCommand(like)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
        CommandButton.Builder(
            if (shuffleEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
        )
            .setDisplayName(if (shuffleEnabled) "Desactivar aleatorio" else "Activar aleatorio")
            .setSessionCommand(shuffle)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build(),
    )
}
