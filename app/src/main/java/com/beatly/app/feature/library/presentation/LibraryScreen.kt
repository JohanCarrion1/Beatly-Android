package com.beatly.app.feature.library.presentation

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
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import org.koin.androidx.compose.koinViewModel

private enum class LibraryTab(val title: String) {
    LIKES("Me gusta"),
    PLAYLISTS("Playlists"),
    DOWNLOADS("Descargados"),
}

@Composable
fun LibraryScreen(
    onPlaylistClick: (Long) -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    val tabs = LibraryTab.entries
    val likes by viewModel.likes.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(title = "Biblioteca")
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = Background,
            contentColor = Primary,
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
