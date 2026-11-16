package com.beatly.app.feature.catalog.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.FollowButton
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.designsystem.component.VerifiedBadge
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.formatFans
import com.beatly.app.feature.home.presentation.TrackCard
import com.beatly.app.feature.search.presentation.AlbumSection
import com.beatly.app.feature.search.presentation.ArtistSection
import org.koin.androidx.compose.koinViewModel

private const val MAX_TOP_TRACKS = 6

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

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(
            title = artist?.name.orEmpty(),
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
                        onToggleFollow = { following = !following },
                        onPlay = { viewModel.playAll(state.topTracks) },
                        onShuffle = { viewModel.shuffleAll(state.topTracks) },
                    )
                }

                if (state.topTracks.isNotEmpty()) {
                    item(key = "popular-header") {
                        SectionHeader(
                            title = "Populares",
                            modifier = Modifier.padding(
                                horizontal = Dimens.SpaceMd,
                                vertical = Dimens.SpaceSm,
                            ),
                        )
                    }
                    items(
                        if (showAllSongs) state.topTracks else state.topTracks.take(MAX_TOP_TRACKS),
                        key = { it.id },
                    ) { track ->
                        TrackListItem(
                            track = track,
                            onClick = { viewModel.play(track, state.topTracks) },
                        )
                    }
                    if (state.topTracks.size > MAX_TOP_TRACKS) {
                        item(key = "popular-toggle") {
                            TextButton(
                                onClick = { showAllSongs = !showAllSongs },
                                modifier = Modifier.padding(start = Dimens.SpaceSm),
                            ) {
                                Text(
                                    text = if (showAllSongs) {
                                        "Ver menos"
                                    } else {
                                        "Ver más (${state.topTracks.size} canciones)"
                                    },
                                    color = Primary,
                                )
                            }
                        }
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
    }
}

@Composable
private fun ArtistHeader(
    artist: Artist,
    following: Boolean,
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
            modifier = Modifier.fillMaxWidth().height(290.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            ArtworkImage(
                url = artist.pictureUrl,
                contentDescription = artist.name,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0.dp,
                iconSize = Dimens.IconLg,
                seed = artist.name,
            )
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))),
                ),
            )
            Row(
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (artist.verified) {
                    Spacer(Modifier.width(Dimens.SpaceSm))
                    VerifiedBadge(size = 18.dp)
                }
            }
        }
        if (artist.fanCount > 0) {
            Text(
                text = formatFans(artist.fanCount),
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FollowButton(following = following, onToggle = onToggleFollow)
            OutlinedButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, contentDescription = null)
                Text(text = "Aleatorio")
            }
            Button(onClick = onPlay) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Text(text = "Reproducir")
            }
        }
    }
}
