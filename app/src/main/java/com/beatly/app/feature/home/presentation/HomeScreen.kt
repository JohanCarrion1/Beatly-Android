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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Podcasts
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.HomeTopRow
import com.beatly.app.core.designsystem.component.UserAvatar
import com.beatly.app.core.domain.model.Track
import org.koin.androidx.compose.koinViewModel

private const val MAX_MIX_TRACKS = 20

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
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    var selectedFilter by rememberSaveable { mutableStateOf(FILTER_ALL) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = Dimens.SpaceXs),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.MusicNote,
                contentDescription = "Beatly",
                tint = Primary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = "Beatly",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = Dimens.SpaceSm).weight(1f),
            )
            UserAvatar(name = userName, photoUrl = photoUrl, onClick = onOpenProfile)
        }

        HomeTopRow(
            userName = userName,
            onProfileClick = onOpenProfile,
            options = HOME_FILTERS,
            selected = selectedFilter,
            onSelect = { selectedFilter = it },
            photoUrl = photoUrl,
            showProfile = false,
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

                uiState.isLoading && !uiState.hasContent -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = Primary)
                }

                uiState.showsError -> Column(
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
                    recentTracks = recentTracks,
                    likedTracks = likedTracks,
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
    recentTracks: List<Track>,
    likedTracks: List<Track>,
    onGenreClick: (String) -> Unit,
    viewModel: HomeViewModel,
) {
    val quickAccess = recentTracks.ifEmpty { uiState.quickAccessTracks }.take(6)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
    ) {
        if (quickAccess.isNotEmpty()) {
            item {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Selección rápida",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.playAll(quickAccess) }) {
                            Text("Reproducir todo", color = Primary)
                        }
                    }
                    QuickAccessGrid(
                        tracks = quickAccess,
                        onClick = { track -> viewModel.play(track, quickAccess) },
                    )
                }
            }
        }

        if (likedTracks.isNotEmpty()) {
            item(key = "liked-tracks") {
                HomeTracksSection(
                    title = "Favoritos olvidados",
                    tracks = likedTracks.take(MAX_MIX_TRACKS),
                    onTrackClick = { track -> viewModel.play(track, likedTracks) },
                )
            }
        }

        if (recentTracks.isNotEmpty()) {
            item(key = "recent-mix") {
                HomeTracksSection(
                    title = "Escuchado recientemente",
                    tracks = recentTracks.take(MAX_MIX_TRACKS),
                    onTrackClick = { track ->
                        viewModel.play(track, recentTracks.take(MAX_MIX_TRACKS))
                    },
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
