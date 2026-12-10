package com.beatly.app.feature.home.presentation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.R
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.Mint
import com.beatly.app.core.designsystem.component.ChipRow
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.SkeletonRows
import com.beatly.app.core.designsystem.component.UserAvatar
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.domain.util.TrackMatcher
import com.beatly.app.feature.player.presentation.rememberDominantColor
import com.beatly.app.feature.search.presentation.AlbumSection
import com.beatly.app.feature.search.presentation.ArtistSection
import com.beatly.app.feature.search.presentation.PlaylistSection
import org.koin.androidx.compose.koinViewModel

private const val MAX_CARDS = 20
private const val MAX_QUICK_PICKS = 20
private const val BECAUSE_PREFIX = "Porque escuchas "

private val HOME_GENRES = listOf(
    "Pop", "Rock", "Electrónica", "Hip Hop", "Reggaetón", "Jazz", "Clásica", "Metal", "Country",
    "R&B", "K-Pop", "Latina", "Indie", "Punk", "Folk",
)

@Composable
fun HomeScreen(
    userName: String,
    onOpenProfile: () -> Unit,
    onOpenSearch: () -> Unit,
    onGenreClick: (String) -> Unit,
    onOpenLikes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onCatalogPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentTracks by viewModel.recentTracks.collectAsStateWithLifecycle()
    val replayMix by viewModel.replayMix.collectAsStateWithLifecycle()
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // The colour of the last cover washes over the top of the page and fades as you scroll.
    val ambient = rememberDominantColor(recentTracks.firstOrNull()?.artworkUrl) ?: Primary
    val ambientAlpha by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) 0f
            else (1f - listState.firstVisibleItemScrollOffset / 400f).coerceIn(0f, 1f)
        }
    }

    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .graphicsLayer { alpha = ambientAlpha }
                .background(Brush.verticalGradient(listOf(ambient.copy(alpha = 0.34f), Secondary.copy(alpha = 0.11f), Color.Transparent))),
        )
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
            HomeHeader(userName, photoUrl, onOpenSearch, onOpenProfile)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item(key = "moods") {
                    ChipRow(HomeViewModel.MOODS.keys.toList(), uiState.mood, viewModel::selectMood)
                }
                if (uiState.mood != null) {
                    if (uiState.isLoadingMood && uiState.moodTracks.isEmpty()) {
                        item(key = "mood-loading") { SkeletonRows() }
                    }
                    if (uiState.moodTracks.isNotEmpty()) {
                        item(key = "mood-tracks") {
                            QuickPicksSection(
                                title = uiState.mood.orEmpty(),
                                tracks = uiState.moodTracks,
                                onTrackClick = { viewModel.play(it, uiState.moodTracks) },
                                onPlayAll = { viewModel.playAll(uiState.moodTracks) },
                            )
                        }
                    }
                    if (uiState.moodPlaylists.isNotEmpty()) {
                        item(key = "mood-playlists") {
                            PlaylistSection("Playlists", uiState.moodPlaylists, { onCatalogPlaylistClick(it.id) })
                        }
                    }
                    if (!uiState.isLoadingMood && uiState.moodTracks.isEmpty() && uiState.moodPlaylists.isEmpty()) {
                        item(key = "mood-empty") {
                            EmptyState(
                                icon = Icons.Outlined.SearchOff,
                                title = "No se pudo cargar",
                                subtitle = "Revisa tu conexión y vuelve a elegirlo.",
                                modifier = Modifier.height(240.dp),
                            )
                        }
                    }
                } else {
                    homeFeed(
                        uiState = uiState,
                        recentTracks = recentTracks,
                        replayMix = replayMix,
                        likedTracks = likedTracks,
                        playlists = playlists,
                        viewModel = viewModel,
                        onGenreClick = onGenreClick,
                        onOpenLikes = onOpenLikes,
                        onOpenDownloads = onOpenDownloads,
                        onPlaylistClick = onPlaylistClick,
                        onArtistClick = onArtistClick,
                        onAlbumClick = onAlbumClick,
                        onCatalogPlaylistClick = onCatalogPlaylistClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeHeader(
    userName: String,
    photoUrl: String?,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = Dimens.SpaceMd, end = Dimens.SpaceMd, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.beatly_logo),
            contentDescription = null,
            modifier = Modifier.size(34.dp),
        )
        Text(
            text = "Beatly",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            modifier = Modifier.padding(start = Dimens.SpaceSm).weight(1f),
        )
        IconButton(onClick = onOpenSearch) {
            Icon(Icons.Outlined.Search, contentDescription = "Buscar", tint = Mint)
        }
        UserAvatar(name = userName, photoUrl = photoUrl, onClick = onOpenProfile)
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.homeFeed(
    uiState: HomeUiState,
    recentTracks: List<Track>,
    replayMix: List<Track>,
    likedTracks: List<Track>,
    playlists: List<Playlist>,
    viewModel: HomeViewModel,
    onGenreClick: (String) -> Unit,
    onOpenLikes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onCatalogPlaylistClick: (String) -> Unit,
) {
    val because = uiState.sections.firstOrNull { it.title.startsWith(BECAUSE_PREFIX) }
    // A few songs you just heard, then what goes with them.
    val quickPicks = (
        recentTracks.take(6) + because?.tracks.orEmpty() + likedTracks.take(6) + uiState.quickAccessTracks
        )
        .distinctBy { TrackMatcher.dedupeKey(it.title, it.artist) }
        .distinctBy { it.id }
        .take(MAX_QUICK_PICKS)

    if (quickPicks.isNotEmpty()) {
        item(key = "quick-picks") {
            QuickPicksSection(
                title = "Selección rápida",
                tracks = quickPicks,
                onTrackClick = { viewModel.play(it, quickPicks) },
                onPlayAll = { viewModel.playAll(quickPicks) },
            )
        }
    }
    if (uiState.isLoading && !uiState.hasContent) {
        item(key = "loading") { SkeletonRows(rows = if (quickPicks.isEmpty()) 8 else 3) }
    }
    if (uiState.showsError) {
        item(key = "retry") {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PillButton("Reintentar recomendaciones", viewModel::load, outlined = true)
            }
        }
    }
    if (replayMix.isNotEmpty()) {
        item(key = "replay-mix") {
            QuickPicksSection(
                title = "Tu mix de repetición",
                tracks = replayMix,
                onTrackClick = { viewModel.play(it, replayMix) },
                onPlayAll = { viewModel.playAll(replayMix) },
            )
        }
    }
    if (recentTracks.isNotEmpty()) {
        item(key = "recent") {
            HomeTracksSection(
                title = "Volver a escuchar",
                tracks = recentTracks.take(MAX_CARDS),
                onTrackClick = { viewModel.play(it, recentTracks.take(MAX_CARDS)) },
            )
        }
    }
    if (because != null) {
        item(key = "because") {
            QuickPicksSection(
                title = because.title.removePrefix(BECAUSE_PREFIX),
                overline = "Similar a",
                tracks = because.tracks,
                onTrackClick = { viewModel.play(it, because.tracks) },
                onPlayAll = { viewModel.playAll(because.tracks) },
            )
        }
    }
    if (likedTracks.isNotEmpty()) {
        item(key = "liked-tracks") {
            HomeTracksSection(
                title = "Favoritos olvidados",
                tracks = likedTracks.take(MAX_CARDS),
                onTrackClick = { viewModel.play(it, likedTracks) },
            )
        }
    }
    item(key = "library") {
        val entries = listOf(
            LibraryEntry(
                "Tus me gusta", "${likedTracks.size} canciones", Icons.Filled.Favorite,
                listOf(Color(0xFF226D53), Color(0xFF224460)), onOpenLikes,
            ),
            LibraryEntry(
                "Descargas", "Sin conexión", Icons.Filled.Download,
                listOf(Color(0xFF6553CA), Color(0xFF37408E)), onOpenDownloads,
            ),
        ) + playlists.take(10).map { playlist ->
            LibraryEntry(
                playlist.name, "Tu playlist", Icons.AutoMirrored.Filled.PlaylistPlay,
                listOf(Color(0xFF8845A2), Color(0xFF4B3A7B)),
            ) { onPlaylistClick(playlist.id) }
        }
        LibraryShelf(entries)
    }
    if (uiState.mixes.isNotEmpty()) {
        item(key = "mixes") {
            PlaylistSection("Playlists para ti", uiState.mixes, { onCatalogPlaylistClick(it.id) })
        }
    }
    if (uiState.artists.isNotEmpty()) {
        item(key = "artists") { ArtistSection("Tus artistas", uiState.artists, { onArtistClick(it.id) }) }
    }
    if (uiState.albums.isNotEmpty()) {
        item(key = "albums") { AlbumSection("Álbumes para explorar", uiState.albums, { onAlbumClick(it.id) }) }
    }
    items(uiState.sections.filter { it !== because }, key = { it.title }) { section ->
        HomeTracksSection(
            title = section.title,
            tracks = section.tracks,
            onTrackClick = { viewModel.play(it, section.tracks) },
        )
    }
    item(key = "genres") { GenreShelf(HOME_GENRES, onGenreClick) }
}
