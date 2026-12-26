package com.beatly.app.feature.search.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.ChipRow
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.SkeletonRows
import com.beatly.app.core.designsystem.component.TrackListItem
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel

private const val FILTER_SONGS = "Canciones"
private const val FILTER_ARTISTS = "Artistas"
private const val FILTER_ALBUMS = "Álbumes"
private const val FILTER_PLAYLISTS = "Playlists"
private val FILTERS = listOf(FILTER_SONGS, FILTER_ARTISTS, FILTER_ALBUMS, FILTER_PLAYLISTS)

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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var filter by rememberSaveable(uiState.query) { mutableStateOf<String?>(null) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank()) {
            viewModel.onQueryChange(initialQuery)
            onInitialQueryConsumed()
        }
    }

    LaunchedEffect(listState, uiState.tracks.size, filter) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .distinctUntilChanged()
            .collect { lastVisible ->
                val showsSongs = filter == null || filter == FILTER_SONGS
                if (showsSongs && lastVisible >= uiState.tracks.size - 3) viewModel.loadMore()
            }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        TextField(
            value = uiState.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text("Buscar canciones, artistas, álbumes") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = {
                if (uiState.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(Icons.Filled.Close, contentDescription = "Borrar búsqueda")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.submitQuery() }),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SurfaceVariant,
                unfocusedContainerColor = SurfaceVariant,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Secondary,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedLeadingIconColor = Secondary,
                unfocusedLeadingIconColor = OnSurfaceVariant,
                focusedTrailingIconColor = Color.White,
                unfocusedTrailingIconColor = OnSurfaceVariant,
                focusedPlaceholderColor = OnSurfaceVariant,
                unfocusedPlaceholderColor = OnSurfaceVariant,
            ),
        )

        when {
            uiState.showsHint -> SearchExplore(
                recentTracks = recentTracks,
                recentSearches = recentSearches,
                onRecentTrackClick = viewModel::play,
                onRecentQueryClick = viewModel::chooseRecentQuery,
                onCategoryClick = viewModel::onQueryChange,
            )

            uiState.isLoading && uiState.tracks.isEmpty() && !uiState.hasCatalogResults ->
                SkeletonRows(Modifier.padding(top = Dimens.SpaceMd), rows = 8)

            uiState.showsError -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                EmptyState(
                    icon = Icons.Outlined.WifiOff,
                    title = "Algo salió mal",
                    subtitle = uiState.error,
                    modifier = Modifier.height(220.dp),
                )
                PillButton("Reintentar", viewModel::retry, filled = true)
            }

            uiState.showsEmpty -> EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "Sin resultados",
                subtitle = "No encontramos nada para \"${uiState.query}\".",
            )

            else -> {
                // Like YouTube Music: narrow the results to one kind.
                ChipRow(
                    options = FILTERS,
                    selected = filter,
                    onSelect = { filter = if (filter == it) null else it },
                    modifier = Modifier.padding(bottom = Dimens.SpaceSm),
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
                ) {
                    fun shows(kind: String) = filter == null || filter == kind

                    // The searched artist heads the page and his songs come first.
                    val hero = uiState.heroArtist
                    if (hero != null && shows(FILTER_ARTISTS)) {
                        item(key = "hero-artist") {
                            ArtistHeroCard(
                                artist = hero,
                                hasSongs = uiState.heroSongs.isNotEmpty(),
                                onArtistClick = { onArtistClick(hero.id) },
                                onPlay = viewModel::playArtist,
                                onShuffle = viewModel::shuffleArtist,
                            )
                        }
                    }

                    if (shows(FILTER_SONGS)) {
                        if (uiState.visibleTracks.isEmpty() && !uiState.isLoadingMore) {
                            item(key = "no-matching-songs") {
                                EmptyState(
                                    icon = Icons.Outlined.SearchOff,
                                    title = "Sin canciones",
                                    subtitle = "No encontramos canciones para «${uiState.query}».",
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
                            TrackListItem(track = track, onClick = { viewModel.play(track) })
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
                    }

                    // With the artists filter the hero card already shows the main one.
                    val otherArtists = uiState.artists.filter { it.id != hero?.id }
                    if (shows(FILTER_ARTISTS) && otherArtists.isNotEmpty()) {
                        item(key = "artists") {
                            ArtistSection(
                                title = "Artistas",
                                artists = otherArtists,
                                onArtistClick = { onArtistClick(it.id) },
                            )
                        }
                    }

                    if (shows(FILTER_ALBUMS) && uiState.albums.isNotEmpty()) {
                        item(key = "albums") {
                            AlbumSection(
                                title = "Álbumes",
                                albums = uiState.albums,
                                onAlbumClick = { onAlbumClick(it.id) },
                            )
                        }
                    }

                    if (shows(FILTER_PLAYLISTS) && uiState.playlists.isNotEmpty()) {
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
    }
}
