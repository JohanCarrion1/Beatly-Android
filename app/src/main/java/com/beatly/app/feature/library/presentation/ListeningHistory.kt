package com.beatly.app.feature.library.presentation

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track

@Composable
internal fun ListeningHistory(
    history: List<RecentTrack>,
    onPlay: (List<Track>, Track) -> Unit,
    onClear: () -> Unit,
) {
    if (history.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.History,
            title = "Aún no hay escuchas",
            subtitle = "Las canciones que escuches aparecerán aquí.",
        )
        return
    }

    val queue = remember(history) { history.map { it.toTrack() } }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            TextButton(
                onClick = { showClearDialog = true },
                modifier = Modifier.padding(horizontal = Dimens.SpaceSm),
            ) {
                Text("Borrar historial")
            }
        }
        items(history, key = { it.id }) { entry ->
            val track = entry.toTrack()
            TrackListItem(
                track = track,
                onClick = { onPlay(queue, track) },
                trailing = if (entry.lastPlayedAt > 0L) {
                    {
                        Column(
                            modifier = Modifier.padding(start = Dimens.SpaceSm),
                            horizontalAlignment = Alignment.End,
                        ) {
                            val lastPlayed = DateUtils.getRelativeTimeSpanString(
                                entry.lastPlayedAt,
                                System.currentTimeMillis(),
                                DateUtils.MINUTE_IN_MILLIS,
                            )
                            Text(lastPlayed.toString(), style = MaterialTheme.typography.labelSmall)
                            Text(
                                if (entry.playCount == 1) "1 escucha" else "${entry.playCount} escuchas",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                } else {
                    null
                },
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("¿Borrar el historial?") },
            text = { Text("Se eliminarán las escuchas de este dispositivo y se reiniciará tu mix de repetición.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    onClear()
                }) { Text("Borrar") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancelar") }
            },
        )
    }
}
