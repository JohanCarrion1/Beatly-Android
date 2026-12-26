package com.beatly.app.feature.catalog.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.ArtistPortrait
import com.beatly.app.core.designsystem.component.CircleButton
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.FollowButton
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.formatFans
import com.beatly.app.feature.home.presentation.TrackCard
import com.beatly.app.feature.search.presentation.AlbumSection
import com.beatly.app.feature.search.presentation.ArtistSection
import org.koin.androidx.compose.koinViewModel


@Composable
fun ArtistScreen(
    artistId: String,
    onBack: () -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistViewModel = koinViewModel(),
) {
    LaunchedEffect(artistId) { viewModel.load(artistId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val artist = state.artist
    var following by rememberSaveable(artistId) { mutableStateOf(false) }
    var showAllSongs by rememberSaveable(artistId) { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = Primary)
            }

            artist == null -> EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "No se pudo cargar el artista",
                subtitle = state.error,
            )

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
            ) {
                item(key = "header") {
                    ArtistHeader(
                        artist = artist,
                        following = following,
                        hasSongs = state.topTracks.isNotEmpty(),
                        onToggleFollow = { following = !following },
                        onPlay = { viewModel.playAll(state.topTracks) },
                        onShuffle = { viewModel.shuffleAll(state.topTracks) },
                    )
                }

                if (state.topTracks.isNotEmpty()) {
                    item(key = "popular-header") {
                        SectionHeader(
                            title = if (showAllSongs) "Canciones" else "Canciones populares",
                            modifier = Modifier.padding(
                                horizontal = Dimens.SpaceMd,
                                vertical = Dimens.SpaceSm,
                            ),
                        )
                    }
                    items(
                        if (showAllSongs) state.topTracks else state.topTracks.take(SONGS_PREVIEW),
                        key = { it.id },
                    ) { track ->
                        // Tapping any song still queues the whole list.
                        TrackListItem(
                            track = track,
                            onClick = { viewModel.play(track, state.topTracks) },
                        )
                    }
                    if (state.topTracks.size > SONGS_PREVIEW) {
                        item(key = "all-songs") {
                            PillButton(
                                text = if (showAllSongs) {
                                    "Mostrar menos"
                                } else {
                                    "Mostrar las ${state.topTracks.size} canciones"
                                },
                                onClick = { showAllSongs = !showAllSongs },
                                outlined = true,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                            )
                        }
                    }
                }

                if (state.isLoadingSongs) {
                    item(key = "loading-songs") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(Dimens.SpaceMd),
                            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = Primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Buscando canciones del artista…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.topTracks.isEmpty() && !state.isLoadingSongs) {
                    item(key = "empty-songs") {
                        Text(
                            "Aún no encontramos canciones con créditos confirmados.",
                            modifier = Modifier.padding(Dimens.SpaceMd),
                            color = OnSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                if (state.albums.isNotEmpty()) {
                    item(key = "discography") {
                        AlbumSection(
                            title = "Discografía",
                            albums = state.albums,
                            onAlbumClick = { onAlbumClick(it.id) },
                        )
                    }
                }

                if (state.related.isNotEmpty()) {
                    item(key = "related") {
                        ArtistSection(
                            title = "Con ${artist?.name.orEmpty()}",
                            artists = state.related,
                            onArtistClick = { onArtistClick(it.id) },
                        )
                    }
                }

                if (state.albums.isNotEmpty()) {
                    item(key = "new-releases") {
                        AlbumSection(
                            title = "Nuevos lanzamientos",
                            albums = state.albums
                                .sortedByDescending { it.releaseDate ?: "" }
                                .take(10),
                            onAlbumClick = { onAlbumClick(it.id) },
                        )
                    }
                }

                if (state.videos.isNotEmpty()) {
                    item(key = "videos-header") {
                        SectionHeader(
                            title = "Videos musicales",
                            modifier = Modifier.padding(
                                horizontal = Dimens.SpaceMd,
                                vertical = Dimens.SpaceSm,
                            ),
                        )
                    }
                    item(key = "videos") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
                            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
                        ) {
                            items(state.videos, key = { it.id }) { video ->
                                TrackCard(
                                    track = video,
                                    onClick = { viewModel.play(video, state.videos) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floats over the artist's photo.
        Surface(
            onClick = onBack,
            modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(8.dp).size(40.dp),
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            contentColor = Color.White,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
            }
        }
    }
}

@Composable
private fun ArtistHeader(
    artist: Artist,
    following: Boolean,
    hasSongs: Boolean,
    onToggleFollow: () -> Unit,
    onPlay: () -> Unit = {},
    onShuffle: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = Dimens.SpaceMd),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(360.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            ArtistPortrait(
                artist = artist,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                iconSize = Dimens.IconLg,
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.4f to Color.Transparent, 1f to Background),
                ),
            )
            Column(modifier = Modifier.padding(horizontal = Dimens.SpaceMd)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                if (artist.fanCount > 0) {
                    Text(
                        text = formatFans(artist.fanCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FollowButton(following = following, onToggle = onToggleFollow)
            Spacer(Modifier.weight(1f))
            if (hasSongs) {
                CircleButton(Icons.Filled.Shuffle, "Aleatorio", onShuffle)
                CircleButton(Icons.Filled.PlayArrow, "Reproducir", onPlay, size = 56.dp, filled = true)
            }
        }
    }
}

private const val SONGS_PREVIEW = 5
