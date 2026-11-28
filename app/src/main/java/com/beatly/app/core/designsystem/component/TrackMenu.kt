package com.beatly.app.core.designsystem.component

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.beatly.app.core.domain.model.Track

/** Opens the options sheet of a song; provided by the main screen. */
val LocalTrackMenu = staticCompositionLocalOf<(Track) -> Unit> { {} }

/** Id of the song that is loaded in the player, to highlight it in lists. */
val LocalNowPlayingId = compositionLocalOf<String?> { null }
