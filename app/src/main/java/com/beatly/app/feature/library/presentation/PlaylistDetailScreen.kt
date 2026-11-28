package com.beatly.app.feature.library.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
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
    modifier: Modifier = Modifier,
    viewModel: PlaylistDetailViewModel = koinViewModel(),
) {
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()

    LaunchedEffect(playlistId) {
        viewModel.start(playlistId)
    }

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(
            title = "",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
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
