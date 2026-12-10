package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.player.PlayerUiState

@Composable
fun QueueScreen(
    state: PlayerUiState,
    onBack: () -> Unit,
    onItemClick: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background),
    ) {
        BeatlyTopBar(
            title = "Cola de reproducción",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
        )

        if (state.queue.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.MusicNote,
                title = "Cola vacía",
                subtitle = "Reproduce una canción para llenar la cola.",
            )
        } else {
            if (state.shuffleEnabled) {
                Text(
                    text = "Aleatorio activo. La cola muestra el orden de la lista.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                itemsIndexed(state.queue) { index, item ->
                    val isCurrent = index == state.currentIndex
                    var showActions by remember(item) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onItemClick(index) }
                            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(
                            url = item.artworkUrl,
                            contentDescription = item.title,
                            modifier = Modifier.size(Dimens.ArtworkSm),
                            cornerRadius = Dimens.RadiusSm,
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = Dimens.SpaceMd),
                        ) {
                            Text(
                                text = item.title.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isCurrent) Primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!item.artist.isNullOrBlank()) {
                                Text(
                                    text = item.artist,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = OnSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box {
                            IconButton(onClick = { showActions = true }) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "Acciones para ${item.title.orEmpty()}",
                                    tint = OnSurfaceVariant,
                                )
                            }
                            DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                                DropdownMenuItem(
                                    text = { Text("Mover arriba") },
                                    enabled = index > 0,
                                    onClick = {
                                        showActions = false
                                        onMove(index, index - 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Mover abajo") },
                                    enabled = index < state.queue.lastIndex,
                                    onClick = {
                                        showActions = false
                                        onMove(index, index + 1)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Quitar de la cola") },
                                    onClick = {
                                        showActions = false
                                        onRemove(index)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
