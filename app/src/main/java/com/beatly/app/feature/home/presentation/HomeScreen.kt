package com.beatly.app.feature.home.presentation

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.feature.search.presentation.AlbumSection
import com.beatly.app.feature.search.presentation.ArtistSection
import com.beatly.app.feature.search.presentation.PlaylistSection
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
    val likedTracks by viewModel.likedTracks.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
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
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.beatly.app.R.drawable.beatly_brand),
                contentDescription = "Beatly",
                modifier = Modifier.size(32.dp),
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

                else -> HomeContent(
                    uiState = uiState,
                    recentTracks = recentTracks,
                    likedTracks = likedTracks,
                    onGenreClick = onGenreClick,
                    viewModel = viewModel,
                    playlists = playlists,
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

@Composable
private fun HomeContent(
    uiState: HomeUiState,
    recentTracks: List<Track>,
    likedTracks: List<Track>,
    onGenreClick: (String) -> Unit,
    viewModel: HomeViewModel,
    playlists: List<Playlist>,
    onOpenLikes: () -> Unit,
    onOpenDownloads: () -> Unit,
    onPlaylistClick: (Long) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    onCatalogPlaylistClick: (String) -> Unit,
) {
    val quickAccess = recentTracks.ifEmpty { uiState.quickAccessTracks }.take(6)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
    ) {
        item(key = "library-shortcuts") {
            Column(Modifier.padding(horizontal = Dimens.SpaceMd), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LibraryShortcut("Tus me gusta", "${likedTracks.size} canciones", Icons.Filled.Favorite,
                        onOpenLikes, Modifier.weight(1f))
                    LibraryShortcut("Descargas", "Sin conexión", Icons.Filled.Download,
                        onOpenDownloads, Modifier.weight(1f))
                }
                playlists.take(6).chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { playlist -> LibraryShortcut(playlist.name, "Tu playlist", Icons.Filled.PlaylistPlay,
                            { onPlaylistClick(playlist.id) }, Modifier.weight(1f)) }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (uiState.isLoading && !uiState.hasContent) item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Primary) }
        }
        if (uiState.showsError) item(key = "retry") {
            TextButton(onClick = viewModel::load) { Text("Reintentar recomendaciones", color = Primary) }
        }
        if (uiState.artists.isNotEmpty()) item(key = "artists") {
            ArtistSection("Tus artistas y similares", uiState.artists, { onArtistClick(it.id) })
        }
        if (uiState.mixes.isNotEmpty()) item(key = "mixes") {
            PlaylistSection("Playlists para ti", uiState.mixes, { onCatalogPlaylistClick(it.id) })
        }
        if (uiState.albums.isNotEmpty()) item(key = "albums") {
            AlbumSection("Álbumes para explorar", uiState.albums, { onAlbumClick(it.id) })
        }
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

@Composable
private fun LibraryShortcut(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.clickable(onClick = onClick), shape = RoundedCornerShape(8.dp), color = SurfaceVariant) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, null, tint = Primary, modifier = Modifier.size(28.dp))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
