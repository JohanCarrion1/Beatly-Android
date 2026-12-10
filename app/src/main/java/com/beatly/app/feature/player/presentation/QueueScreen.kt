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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.filled.Radio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Overlay
import com.beatly.app.core.designsystem.component.PillButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
    onAutoplayChange: (Boolean) -> Unit,
    onStartRadio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .navigationBarsPadding(),
    ) {
        BeatlyTopBar(
            title = "A continuación",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reproducción automática",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Sigue con música parecida al terminar la cola",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
            Switch(checked = state.autoplayEnabled, onCheckedChange = onAutoplayChange)
        }
        if (state.queue.isNotEmpty()) {
            PillButton(
                text = "Iniciar radio de esta canción",
                onClick = onStartRadio,
                icon = Icons.Filled.Radio,
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
            )
        }

        if (state.queue.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.MusicNote,
                title = "Cola vacía",
                subtitle = "Reproduce una canción para llenar la cola.",
            )
        } else {
            if (state.shuffleEnabled) {
                Text(
                    "Aleatorio activo. La cola muestra el orden de la lista.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
                )
            }
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = (state.currentIndex - 1).coerceAtLeast(0),
            )
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(state.queue) { index, item ->
                    val isCurrent = index == state.currentIndex
                    var showActions by remember(item) { mutableStateOf(false) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isCurrent) Overlay else Color.Transparent)
                            .clickable { onItemClick(index) }
                            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ArtworkImage(
                            url = item.artworkUrl,
                            contentDescription = item.title,
                            modifier = Modifier.size(Dimens.ArtworkSm),
                            cornerRadius = 4.dp,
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
                                Icon(Icons.Filled.MoreVert, "Acciones para " + item.title.orEmpty())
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
