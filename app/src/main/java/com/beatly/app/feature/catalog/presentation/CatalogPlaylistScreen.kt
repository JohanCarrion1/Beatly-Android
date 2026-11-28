package com.beatly.app.feature.catalog.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.CollectionHeader
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import org.koin.androidx.compose.koinViewModel

@Composable
fun CatalogPlaylistScreen(
    playlistId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CatalogPlaylistViewModel = koinViewModel(),
) {
    LaunchedEffect(playlistId) { viewModel.load(playlistId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playlist = state.playlist

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(
            title = "",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
        )

        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Primary)
            }

            playlist == null -> EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "No se pudo cargar la playlist",
                subtitle = state.error,
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
            ) {
                item(key = "header") {
                    CollectionHeader(
                        coverUrl = playlist.coverUrl,
                        title = playlist.title,
                        subtitle = playlist.ownerName,
                        details = "Playlist • ${state.tracks.size} canciones",
                        onPlay = viewModel::playAll,
                        onShuffle = viewModel::shuffle,
                    )
                }
                items(state.tracks, key = { it.id }) { track ->
                    TrackListItem(
                        track = track,
                        onClick = { viewModel.playTrack(track) },
                    )
                }
            }
        }
    }
}
