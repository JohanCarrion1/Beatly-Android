package com.beatly.app.feature.catalog.presentation

import androidx.compose.foundation.clickable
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
import com.beatly.app.core.domain.model.Album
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
            title = album?.title.orEmpty(),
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
                    AlbumHeader(
                        album = album,
                        onPlayAll = viewModel::playAll,
                        onArtistClick = onArtistClick,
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

@Composable
private fun AlbumHeader(
    album: Album,
    onPlayAll: () -> Unit,
    onArtistClick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(Dimens.SpaceMd),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            url = album.coverUrl,
            contentDescription = album.title,
            modifier = Modifier.size(200.dp),
            cornerRadius = Dimens.RadiusLg,
            iconSize = Dimens.IconLg,
            seed = album.title,
        )
        Spacer(Modifier.height(Dimens.SpaceMd))
        Text(
            text = album.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        album.artistName?.takeIf { it.isNotBlank() }?.let { artist ->
            Spacer(Modifier.height(Dimens.SpaceXs))
            Text(
                text = artist,
                style = MaterialTheme.typography.bodyLarge,
                color = OnSurfaceVariant,
                modifier = Modifier.clickable {
                    album.artistId?.let(onArtistClick)
                },
            )
        }
        if (album.trackCount > 0) {
            Spacer(Modifier.height(Dimens.SpaceXs))
            Text(
                text = "${album.trackCount} canciones",
                style = MaterialTheme.typography.bodyMedium,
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
