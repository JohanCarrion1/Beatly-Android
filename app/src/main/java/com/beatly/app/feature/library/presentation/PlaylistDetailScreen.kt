package com.beatly.app.feature.library.presentation

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import com.beatly.app.core.data.download.TrackDownloadUi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.CollectionHeader
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import org.koin.androidx.compose.koinViewModel

@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    onBack: () -> Unit,
    onDownloadRequested: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlaylistDetailViewModel = koinViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()

    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val activePlaylists by viewModel.activePlaylists.collectAsStateWithLifecycle()
    val downloaded = tracks.count { downloads[it.id] is TrackDownloadUi.Downloaded }
    val isDownloading = playlistId in activePlaylists
    val result by viewModel.backupResult.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val savePlaylist = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportPlaylist)
    }

    LaunchedEffect(result) {
        result?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        viewModel.clearBackupResult()
    }

    LaunchedEffect(playlistId) {
        viewModel.start(playlistId)
    }

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(
            title = "",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
            actions = {
                TextButton(enabled = playlist != null, onClick = { savePlaylist.launch("playlist-beatly.json") }) {
                    Text("Guardar copia")
                }
            },
        )

        if (tracks.isEmpty()) {
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
                title = "Playlist vacía",
                subtitle = "Añade canciones desde Inicio o Búsqueda.",
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "header") {
                    CollectionHeader(
                        coverUrl = tracks.firstOrNull()?.artworkUrl,
                        title = playlist?.name ?: "Playlist",
                        details = "Tu playlist • ${tracks.size} canciones",
                        onPlay = viewModel::playAll,
                        onShuffle = viewModel::shuffle,
                    )
                }
                item(key = "offline") {
                    OutlinedButton(
                        onClick = {
                            onDownloadRequested()
                            viewModel.downloadAll()
                        },
                        enabled = !isDownloading && downloaded < tracks.size,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(when {
                            downloaded == tracks.size -> "Disponible sin conexión"
                            isDownloading -> "Descargando $downloaded de ${tracks.size}"
                            downloaded > 0 -> "Descargar restantes · $downloaded de ${tracks.size}"
                            else -> "Descargar playlist"
                        })
                    }
                }
                items(tracks, key = { it.id }) { track ->
                    TrackListItem(
                        track = track,
                        onClick = { viewModel.play(track) },
                        trailing = {
                            IconButton(onClick = { viewModel.removeTrack(track.id) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Quitar de la playlist",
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
