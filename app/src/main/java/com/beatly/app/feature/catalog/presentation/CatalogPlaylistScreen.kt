package com.beatly.app.feature.catalog.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlyButton
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.CatalogPlaylist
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
            title = playlist?.title.orEmpty(),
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
                    PlaylistHeader(playlist = playlist, onPlayAll = viewModel::playAll)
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

@Composable
private fun PlaylistHeader(
    playlist: CatalogPlaylist,
    onPlayAll: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Dimens.SpaceMd),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            url = playlist.coverUrl,
            contentDescription = playlist.title,
            modifier = Modifier.size(200.dp),
            cornerRadius = Dimens.RadiusLg,
            iconSize = Dimens.IconLg,
            seed = playlist.title,
        )
        Spacer(Modifier.height(Dimens.SpaceMd))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        playlist.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
            Spacer(Modifier.height(Dimens.SpaceXs))
            Text(
                text = owner,
                style = MaterialTheme.typography.bodyLarge,
                color = OnSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Dimens.SpaceMd))
        BeatlyButton(
            text = "Reproducir todo",
            onClick = onPlayAll,
            icon = Icons.Filled.PlayArrow,
        )
    }
}
