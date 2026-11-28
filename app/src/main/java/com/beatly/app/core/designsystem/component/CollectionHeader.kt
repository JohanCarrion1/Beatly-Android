package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant

/** Header of an album or playlist: centred cover, names, and shuffle / play buttons. */
@Composable
fun CollectionHeader(
    coverUrl: String?,
    title: String,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    details: String? = null,
    onSubtitleClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(artworkPlaceholderPalette(title).first().copy(alpha = 0.35f), Color.Transparent),
                ),
            )
            .padding(Dimens.SpaceMd),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            url = coverUrl,
            contentDescription = title,
            modifier = Modifier.size(232.dp),
            cornerRadius = 8.dp,
            iconSize = Dimens.IconLg,
            seed = title,
        )
        Spacer(Modifier.height(Dimens.SpaceMd))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                modifier = Modifier
                    .padding(top = Dimens.SpaceXs)
                    .then(if (onSubtitleClick != null) Modifier.clickable(onClick = onSubtitleClick) else Modifier),
            )
        }
        if (!details.isNullOrBlank()) {
            Text(text = details, style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant)
        }
        Spacer(Modifier.height(Dimens.SpaceMd))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceLg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleButton(Icons.Filled.Shuffle, "Aleatorio", onShuffle)
            CircleButton(Icons.Filled.PlayArrow, "Reproducir todo", onPlay, size = 64.dp, filled = true)
        }
    }
}
