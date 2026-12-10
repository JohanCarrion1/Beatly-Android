package com.beatly.app.feature.library.presentation

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track
import org.koin.androidx.compose.koinViewModel

private enum class LibraryTab(val title: String) {
    LIKES("Me gusta"),
    PLAYLISTS("Playlists"),
    DOWNLOADS("Descargados"),
    HISTORY("Historial"),
}

@Composable
fun LibraryScreen(
    onPlaylistClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = LibraryTab.entries
    val likes by viewModel.likes.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val history by viewModel.listeningHistory.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(title = "Biblioteca")
        ScrollableTabRow(
            selectedTabIndex = selectedTab,
            containerColor = Background,
            contentColor = Primary,
            edgePadding = Dimens.SpaceSm,
        ) {
            tabs.forEachIndexed { index, tab ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                )
            }
        }

        when (tabs[selectedTab]) {
            LibraryTab.LIKES -> if (likes.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.FavoriteBorder,
                    title = "Aún no hay \"Me gusta\"",
                    subtitle = "Las canciones que marques aparecerán aquí.",
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(likes, key = { it.id }) { track ->
                        TrackListItem(
                            track = track,
                            onClick = { viewModel.play(likes, track) },
                            trailing = {
                                IconButton(onClick = { viewModel.unlike(track) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Favorite,
                                        contentDescription = "Quitar de Me gusta",
                                        tint = Primary,
                                    )
                                }
                            },
                        )
                    }
                }
            }

            LibraryTab.PLAYLISTS -> Column(modifier = Modifier.fillMaxSize()) {
                TextButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.padding(horizontal = Dimens.SpaceSm),
                ) {
                    Icon(imageVector = Icons.Outlined.Add, contentDescription = null)
                    Text(text = "Nueva playlist", color = Primary)
                }

                if (playlists.isEmpty()) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        title = "Sin playlists",
                        subtitle = "Crea tu primera playlist para empezar.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = Dimens.SpaceSm),
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlaylistClick(playlist.id) }
                                    .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceMd),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                                        contentDescription = null,
                                        tint = OnSurfaceVariant,
                                    )
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = Dimens.SpaceMd),
                                    )
                                }
                                IconButton(onClick = { viewModel.deletePlaylist(playlist.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Eliminar playlist",
                                        tint = OnSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibraryTab.DOWNLOADS -> if (downloads.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.LibraryMusic,
                    title = "Sin descargas",
                    subtitle = "Las canciones descargadas aparecerán aquí.",
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(downloads, key = { it.id }) { track ->
                        TrackListItem(
                            track = track,
                            onClick = { viewModel.play(downloads, track) },
                            trailing = {
                                IconButton(onClick = { viewModel.removeDownload(track.id) }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Eliminar descarga",
                                        tint = OnSurfaceVariant,
                                    )
                                }
                            },
                        )
                    }
                }
            }

            LibraryTab.HISTORY -> ListeningHistory(
                history = history,
                onPlay = viewModel::play,
                onClear = viewModel::clearListeningHistory,
            )
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@Composable
private fun ListeningHistory(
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
