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
fun AlbumScreen(
    albumId: String,
    onBack: () -> Unit,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AlbumViewModel = koinViewModel(),
) {
    LaunchedEffect(albumId) { viewModel.load(albumId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val album = state.album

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

            album == null -> EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "No se pudo cargar el álbum",
                subtitle = state.error,
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
            ) {
                item(key = "header") {
                    CollectionHeader(
                        coverUrl = album.coverUrl,
                        title = album.title,
                        subtitle = album.artistName,
                        details = if (album.trackCount > 0) "Álbum • ${album.trackCount} canciones" else "Álbum",
                        onSubtitleClick = album.artistId?.let { id -> { onArtistClick(id) } },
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
