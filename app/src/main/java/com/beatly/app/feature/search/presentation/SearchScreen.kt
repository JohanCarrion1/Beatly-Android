package com.beatly.app.feature.search.presentation

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.AddToPlaylistSheet
import com.beatly.app.core.designsystem.component.BeatlyTextField
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackActions
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel

@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    onInitialQueryConsumed: () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onPlaylistClick: (String) -> Unit = {},
    viewModel: SearchViewModel = koinViewModel(),
) {
    val context = LocalContext.current.applicationContext
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val likedIds by viewModel.likedIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var playlistTarget by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            viewModel.onQueryChange(initialQuery)
            onInitialQueryConsumed()
        }
    }

    LaunchedEffect(listState, uiState.tracks.size) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                if (lastVisible >= uiState.tracks.size - 3) viewModel.loadMore()
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        BeatlyTopBar(title = "Buscar")
        BeatlyTextField(
            value = uiState.query,
            onValueChange = viewModel::onQueryChange,
            label = "Canciones, artistas, álbumes...",
            leadingIcon = Icons.Outlined.Search,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )

        when {
            uiState.showsHint -> SearchExplore(onCategoryClick = viewModel::onQueryChange)

            uiState.isLoading && uiState.tracks.isEmpty() && !uiState.hasCatalogResults -> Box(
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
                TextButton(onClick = viewModel::retry) {
                    Text(text = "Reintentar", color = Primary)
                }
            }

            uiState.showsEmpty -> EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "Sin resultados",
                subtitle = "No encontramos nada para \"${uiState.query}\".",
            )

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
            ) {
                // Como YouTube Music: el artista principal de la búsqueda encabeza la
                // página, con botones Reproducir/Aleatorio, y sus canciones van PRIMERO.
                val hero = uiState.heroArtist
                if (hero != null) {
                    item(key = "hero-artist") {
                        ArtistHeroCard(
                            artist = hero,
                            onArtistClick = { onArtistClick(hero.id) },
                            onPlay = viewModel::playArtist,
                            onShuffle = viewModel::shuffleArtist,
                        )
                    }
                }

                if (uiState.visibleTracks.isNotEmpty()) {
                    item(key = "tracks-header") {
                        SectionHeader(
                            title = "Canciones",
                            modifier = Modifier.padding(
                                horizontal = Dimens.SpaceMd,
                                vertical = Dimens.SpaceSm,
                            ),
                        )
                    }
                }

                items(uiState.visibleTracks, key = { it.id }) { track ->
                    TrackListItem(
                        track = track,
                        onClick = { viewModel.play(track) },
                        trailing = {
                            TrackActions(
                                track = track,
                                isLiked = track.id in likedIds,
                                downloadState = downloads[track.id] ?: TrackDownloadUi.None,
                                onToggleLike = { viewModel.toggleLike(track) },
                                onAddToPlaylist = { playlistTarget = track },
                                onAddToQueue = {
                                    viewModel.addToQueue(track) { added ->
                                        val message = if (added) "Añadida a la cola" else "Ya está en la cola"
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDownload = { type -> viewModel.download(track, type) },
                                onCancelDownload = { viewModel.cancelDownload(track.id) },
                                onRemoveDownload = { viewModel.removeDownload(track.id) },
                            )
                        },
                    )
                }

                if (uiState.isLoadingMore) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(Dimens.SpaceMd),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = Primary,
                                strokeWidth = Dimens.IconSm / 4,
                            )
                        }
                    }
                }

                val otherArtists = uiState.artists.filter { it.id != hero?.id }
                if (otherArtists.isNotEmpty()) {
                    item(key = "artists") {
                        ArtistSection(
                            title = "Artistas",
                            artists = otherArtists,
                            onArtistClick = { onArtistClick(it.id) },
                        )
                    }
                }

                if (uiState.albums.isNotEmpty()) {
                    item(key = "albums") {
                        AlbumSection(
                            title = "Álbumes",
                            albums = uiState.albums,
                            onAlbumClick = { onAlbumClick(it.id) },
                        )
                    }
                }

                if (uiState.playlists.isNotEmpty()) {
                    item(key = "playlists") {
                        PlaylistSection(
                            title = "Playlists",
                            playlists = uiState.playlists,
                            onPlaylistClick = { onPlaylistClick(it.id) },
                        )
                    }
                }
            }
        }
    }

    playlistTarget?.let { target ->
        AddToPlaylistSheet(
            playlists = playlists,
            onDismiss = { playlistTarget = null },
            onSelect = { playlistId ->
                viewModel.addToPlaylist(playlistId, target)
                playlistTarget = null
            },
            onCreate = { name ->
                viewModel.createPlaylistAndAdd(name, target)
                playlistTarget = null
            },
        )
    }
}
