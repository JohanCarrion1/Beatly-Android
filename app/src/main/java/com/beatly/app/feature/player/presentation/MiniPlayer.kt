package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Divider
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.Overlay
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.player.PlayerUiState

@Composable
fun MiniPlayer(
    state: PlayerUiState?,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state == null || !state.hasCurrent) return

    val progress = if (state.durationMs > 0L) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = SurfaceVariant,
        border = BorderStroke(1.dp, Divider),
    ) {
        Column {
            // Hairline progress along the top edge.
            Box(Modifier.fillMaxWidth().height(2.dp)) {
                Surface(Modifier.fillMaxWidth().height(2.dp), color = Overlay) {}
                Surface(Modifier.fillMaxWidth(progress).height(2.dp), color = Primary) {}
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(Dimens.MiniPlayerHeight)
                    .clickable(onClick = onClick)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    url = state.artworkUrl,
                    contentDescription = state.title,
                    modifier = Modifier.size(Dimens.ArtworkSm),
                    cornerRadius = 11.dp,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = state.title.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onPlayPause) {
                    if (state.isBuffering) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = Primary, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pausar" else "Reproducir",
                            tint = Primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                IconButton(onClick = onNext, enabled = state.hasNext) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Siguiente",
                        tint = Secondary.copy(alpha = if (state.hasNext) 1f else 0.4f),
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }
}
