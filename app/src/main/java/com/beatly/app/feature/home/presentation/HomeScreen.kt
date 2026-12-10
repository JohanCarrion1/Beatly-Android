package com.beatly.app.feature.home.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.HomeTopRow
import com.beatly.app.core.domain.model.Track
import org.koin.androidx.compose.koinViewModel

private const val FILTER_ALL = "Todas"
private const val FILTER_MUSIC = "Música"
private const val FILTER_PODCASTS = "Podcasts"
private const val FILTER_AUDIOBOOKS = "Audiolibros"

private val HOME_FILTERS = listOf(FILTER_ALL, FILTER_MUSIC, FILTER_PODCASTS, FILTER_AUDIOBOOKS)

private val HOME_GENRES = listOf(
    "Pop",
    "Rock",
    "Electrónica",
    "Hip Hop",
    "Reggaetón",
    "Jazz",
    "Clásica",
    "Metal",
    "Country",
    "R&B",
    "K-Pop",
    "Latina",
    "Indie",
    "Punk",
    "Folk",
)

@Composable
fun HomeScreen(
    userName: String,
    onOpenProfile: () -> Unit,
    onGenreClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val listening by viewModel.listening.collectAsStateWithLifecycle()
    var selectedFilter by rememberSaveable { mutableStateOf(FILTER_ALL) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = Dimens.SpaceXs),
    ) {
        HomeTopRow(
            userName = userName,
            onProfileClick = onOpenProfile,
            options = HOME_FILTERS,
            selected = selectedFilter,
            onSelect = { selectedFilter = it },
            photoUrl = photoUrl,
        )

        Box(modifier = Modifier.weight(1f)) {
            when {
                selectedFilter == FILTER_PODCASTS -> EmptyState(
                    icon = Icons.Outlined.Podcasts,
                    title = "Aún no hay podcasts",
                    subtitle = "Muy pronto podrás escuchar podcasts aquí.",
                )

                selectedFilter == FILTER_AUDIOBOOKS -> EmptyState(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    title = "Aún no hay audiolibros",
                    subtitle = "Muy pronto podrás escuchar audiolibros aquí.",
                )

                uiState.isLoading && !uiState.hasContent && listening.recent.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Primary)
                }

                uiState.showsError && listening.recent.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    EmptyState(
                        icon = Icons.Outlined.WifiOff,
                        title = "Algo salió mal",
                        subtitle = uiState.error,
                    )
                    TextButton(onClick = viewModel::load) {
                        Text(text = "Reintentar", color = Primary)
                    }
                }

                else -> HomeContent(
                    uiState = uiState,
                    listening = listening,
                    onGenreClick = onGenreClick,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    listening: HomeListening,
    onGenreClick: (String) -> Unit,
    viewModel: HomeViewModel,
) {
    val quickAccess = listening.recent.ifEmpty { uiState.quickAccessTracks }.take(6)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
    ) {
        item {
            Text(
                text = uiState.greeting.ifBlank { "Inicio" },
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(
                    horizontal = Dimens.SpaceMd,
                    vertical = Dimens.SpaceSm,
                ),
            )
        }

        if (quickAccess.isNotEmpty()) {
            item {
                QuickAccessGrid(
                    tracks = quickAccess,
                    onClick = { track -> viewModel.play(track, quickAccess) },
                )
            }
        }

        if (listening.replayMix.isNotEmpty()) {
            item(key = "replay-mix") {
                HomeTracksSection(
                    title = "Tu mix de repetición",
                    tracks = listening.replayMix,
                    onTrackClick = { track -> viewModel.play(track, listening.replayMix) },
                    onPlayAll = { viewModel.playAll(listening.replayMix) },
                )
            }
        }

        items(uiState.sections, key = { it.title }) { section ->
            HomeTracksSection(
                title = section.title,
                tracks = section.tracks,
                onTrackClick = { track -> viewModel.play(track, section.tracks) },
            )
        }

        if (uiState.showsError) {
            item {
                TextButton(
                    onClick = viewModel::load,
                    modifier = Modifier.padding(horizontal = Dimens.SpaceMd),
                ) {
                    Text("Volver a cargar recomendaciones")
                }
            }
        }

        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Por género",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(
                        horizontal = Dimens.SpaceMd,
                        vertical = Dimens.SpaceSm,
                    ),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
                ) {
                    items(HOME_GENRES) { genre ->
                        GenreTile(name = genre, onClick = { onGenreClick(genre) })
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessGrid(
    tracks: List<Track>,
    onClick: (Track) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
    ) {
        tracks.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                row.forEach { track ->
                    QuickAccessCard(
                        track = track,
                        onClick = { onClick(track) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}
