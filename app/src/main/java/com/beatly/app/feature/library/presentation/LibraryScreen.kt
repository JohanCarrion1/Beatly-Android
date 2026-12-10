package com.beatly.app.feature.library.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.ChipRow
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.designsystem.component.artworkPlaceholderPalette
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
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val tabs = LibraryTab.entries
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(tabs.indices)) }
    val likes by viewModel.likes.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val history by viewModel.listeningHistory.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Column(Modifier.fillMaxSize()) {
            Text(
                text = "Biblioteca",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = 12.dp),
            )
            ChipRow(
                options = tabs.map { it.title },
                selected = tabs[selectedTab].title,
                onSelect = { title -> selectedTab = tabs.indexOfFirst { it.title == title } },
                modifier = Modifier.padding(bottom = Dimens.SpaceSm),
            )

            when (tabs[selectedTab]) {
                LibraryTab.HISTORY -> ListeningHistory(
                    history = history,
                    onPlay = viewModel::play,
                    onClear = viewModel::clearListeningHistory,
                )

                LibraryTab.LIKES -> if (likes.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.FavoriteBorder,
                        title = "Aún no hay \"Me gusta\"",
                        subtitle = "Las canciones que marques aparecerán aquí.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
                    ) {
                        item(key = "actions") {
                            PlayActions(
                                onPlay = { viewModel.play(likes, likes.first()) },
                                onShuffle = { likes.shuffled().let { viewModel.play(it, it.first()) } },
                            )
                        }
                        items(likes, key = { it.id }) { track ->
                            TrackListItem(track = track, onClick = { viewModel.play(likes, track) })
                        }
                    }
                }

                LibraryTab.PLAYLISTS -> if (playlists.isEmpty()) {
                    EmptyState(
                        icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        title = "Sin playlists",
                        subtitle = "Crea tu primera playlist para empezar.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        // Room for the floating button.
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPlaylistClick(playlist.id) }
                                    .padding(start = Dimens.SpaceMd, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Brush.linearGradient(artworkPlaceholderPalette(playlist.name))),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.PlaylistPlay, null, tint = Color.White)
                                }
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text("Playlist", style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant)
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

                LibraryTab.DOWNLOADS -> if (downloads.isEmpty()) {
                    EmptyState(
                        icon = Icons.Outlined.LibraryMusic,
                        title = "Sin descargas",
                        subtitle = "Las canciones descargadas aparecerán aquí.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
                    ) {
                        item(key = "actions") {
                            PlayActions(
                                onPlay = { viewModel.play(downloads, downloads.first()) },
                                onShuffle = { downloads.shuffled().let { viewModel.play(it, it.first()) } },
                            )
                        }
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
            }
        }

        if (tabs[selectedTab] == LibraryTab.PLAYLISTS) {
            PillButton(
                text = "Nueva playlist",
                onClick = { showCreateDialog = true },
                icon = Icons.Outlined.Add,
                filled = true,
                modifier = Modifier.align(Alignment.BottomEnd).padding(Dimens.SpaceMd),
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
private fun PlayActions(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
    ) {
        PillButton("Reproducir", onPlay, Modifier.weight(1f), Icons.Filled.PlayArrow, filled = true)
        PillButton("Aleatorio", onShuffle, Modifier.weight(1f), Icons.Filled.Shuffle, outlined = true)
    }
}
