package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.BarBackground
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.player.PlayerUiState

/** Approximate 4cm x 1cm floating window. */
val FloatingMiniPlayerWidth = 150.dp
val FloatingMiniPlayerHeight = 48.dp

/**
 * Draggable, always-on-top mini player. It floats over every screen (the position/offset is owned
 * by the caller so it survives navigation). Dragging moves it; tapping the body opens the full
 * player; tapping the play/pause button toggles playback.
 */
@Composable
fun FloatingMiniPlayer(
    state: PlayerUiState?,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    onDrag: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == null || !state.hasCurrent) return

    val shape = RoundedCornerShape(Dimens.RadiusMd)

    Box(
        modifier = modifier
            .size(width = FloatingMiniPlayerWidth, height = FloatingMiniPlayerHeight)
            .clip(shape)
            .background(BarBackground.copy(alpha = 0.8f))
            .border(1.dp, Primary, shape)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount)
                }
            }
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(
                url = state.artworkUrl,
                contentDescription = state.title,
                modifier = Modifier.size(32.dp),
                cornerRadius = Dimens.RadiusSm,
                iconSize = Dimens.IconSm,
            )

            Spacer(Modifier.width(Dimens.SpaceSm))

            Text(
                text = state.title.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            Spacer(Modifier.width(Dimens.SpaceXs))

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPlayPause),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pausar" else "Reproducir",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
