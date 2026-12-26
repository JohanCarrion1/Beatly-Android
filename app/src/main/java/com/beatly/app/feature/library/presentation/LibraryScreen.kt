package com.beatly.app.feature.library.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track
import java.text.Normalizer
import org.koin.androidx.compose.koinViewModel

private enum class LibraryTab(
    val label: String,
    val title: String,
    val icon: ImageVector,
    val emptyTitle: String,
    val emptySubtitle: String,
) {
    LIKES("Me gusta", "Tus favoritas", Icons.Outlined.FavoriteBorder,
        "Aún no hay favoritos", "Marca una canción con el corazón para guardarla aquí."),
    PLAYLISTS("Playlists", "Tus playlists", Icons.AutoMirrored.Outlined.PlaylistPlay,
        "Aún no hay playlists", "Usa el botón + para crear una playlist."),
    DOWNLOADS("Descargas", "Música sin conexión", Icons.Outlined.Download,
        "Sin descargas", "Descarga una canción para escucharla sin internet."),
    HISTORY("Historial", "Escuchas recientes", Icons.Outlined.History,
        "Aún no hay escuchas", "Las canciones que escuches aparecerán aquí."),
}

@Composable
fun LibraryScreen(
    onPlaylistClick: (Long) -> Unit,
    onYoutubeLibraryClick: () -> Unit,
    initialTab: Int = 0,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val tabs = LibraryTab.entries
    var selectedTab by rememberSaveable(initialTab) { mutableIntStateOf(initialTab.coerceIn(tabs.indices)) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var importOpen by rememberSaveable { mutableStateOf(false) }
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val chooseCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importNzikCsv)
    }
    val chooseBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::restorePlaylist)
    }
    val likes by viewModel.likes.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val history by viewModel.listeningHistory.collectAsStateWithLifecycle()
    val localCovers = remember(downloads) {
        downloads.mapNotNull { track ->
            track.artworkUrl?.let { track.id to it }
        }.toMap()
    }
    val tab = tabs[selectedTab]
    val counts = listOf(likes.size, playlists.size, downloads.size, history.size)
    val search = remember(query) { query.trim().searchText() }

    Column(
        modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Biblioteca",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            IconButton(onClick = {
                searchOpen = !searchOpen
                if (!searchOpen) query = ""
            }) {
                Icon(
                    if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                    if (searchOpen) "Cerrar búsqueda" else "Buscar en la biblioteca",
                )
            }
            if (tab == LibraryTab.PLAYLISTS) {
                IconButton(onClick = { importOpen = true }) {
                    Icon(Icons.Outlined.Link, "Importar playlist")
                }
            }
            FilledTonalIconButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Outlined.Add, "Nueva playlist")
            }
        }

        TextButton(
            onClick = onYoutubeLibraryClick,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { Text("YouTube Music") }

        if (searchOpen) {
            val focus = remember { FocusRequester() }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                    .focusRequester(focus),
                label = { Text("Buscar en ${tab.label.lowercase()}") },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        }

        LibrarySections(selectedTab, counts) { selectedTab = it }
        key(tab) {
            when (tab) {
                LibraryTab.LIKES, LibraryTab.DOWNLOADS -> {
                    val tracks = if (tab == LibraryTab.LIKES) likes else downloads
                    val visibleTracks = remember(tracks, search, localCovers) {
                        tracks.filter { it.matches(search) }.map { it.withLibraryCover(localCovers) }
                    }
                    if (visibleTracks.isEmpty()) {
                        LibraryEmpty(tab, search)
                    } else {
                        LibraryTracks(
                            tab = tab,
                            tracks = visibleTracks,
                            searching = search.isNotEmpty(),
                            onPlay = viewModel::play,
                            onRemoveDownload = viewModel::removeDownload,
                        )
                    }
                }

                LibraryTab.PLAYLISTS -> {
                    val visiblePlaylists = remember(playlists, search) {
                        playlists.filter { search.isEmpty() || it.name.searchText().contains(search) }
                    }
                    if (visiblePlaylists.isEmpty()) {
                        LibraryEmpty(tab, search)
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(140.dp),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(visiblePlaylists, key = { it.id }) { playlist ->
                                val trackFlow = remember(viewModel, playlist.id) { viewModel.observePlaylistTracks(playlist.id) }
                                val tracks by trackFlow.collectAsStateWithLifecycle(initialValue = null)
                                PlaylistCard(
                                    playlist = playlist,
                                    tracks = tracks,
                                    localCovers = localCovers,
                                    onOpen = { onPlaylistClick(playlist.id) },
                                    onDelete = { viewModel.deletePlaylist(playlist.id) },
                                )
                            }
                        }
                    }
                }

                LibraryTab.HISTORY -> {
                    val visibleHistory = remember(history, search, localCovers) {
                        history.filter { it.toTrack().matches(search) }.map { entry ->
                            localCovers[entry.id]?.let { entry.copy(artworkUrl = it) } ?: entry
                        }
                    }
                    if (visibleHistory.isEmpty()) {
                        LibraryEmpty(tab, search)
                    } else {
                        ListeningHistory(
                            history = visibleHistory,
                            onPlay = viewModel::play,
                            onClear = viewModel::clearListeningHistory,
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(importState.playlistId) {
        importState.playlistId?.let { id ->
            importOpen = false
            viewModel.dismissImport()
            onPlaylistClick(id)
        }
    }

    if (importOpen) {
        var link by rememberSaveable { mutableStateOf("") }
        val close = {
            if (!importState.importing) {
                viewModel.dismissImport()
                importOpen = false
            }
        }
        AlertDialog(
            onDismissRequest = close,
            title = { Text("Importar playlist") },
            text = {
                Column {
                    OutlinedTextField(
                        value = link,
                        onValueChange = {
                            link = it
                            viewModel.dismissImport()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Enlace público de YouTube") },
                        singleLine = true,
                        enabled = !importState.importing,
                        isError = importState.error != null,
                        supportingText = importState.error?.let { message -> { Text(message) } },
                    )
                    TextButton(
                        onClick = { chooseCsv.launch(arrayOf("text/*", "application/vnd.ms-excel", "application/octet-stream")) },
                        enabled = !importState.importing,
                    ) {
                        Text("Elegir CSV de N-Zik")
                    }
                    TextButton(
                        onClick = { chooseBackup.launch(arrayOf("application/json", "application/octet-stream")) },
                        enabled = !importState.importing,
                    ) { Text("Restaurar copia de playlist") }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.importPlaylist(link) }, enabled = link.isNotBlank() && !importState.importing) {
                    Text(if (importState.importing) "Importando…" else "Importar")
                }
            },
            dismissButton = {
                TextButton(onClick = close, enabled = !importState.importing) { Text("Cancelar") }
            },
        )
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@Composable
private fun LibrarySections(selected: Int, counts: List<Int>, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LibraryTab.entries.forEachIndexed { index, tab ->
            val active = selected == index
            val accent = if (active) colors.primary else colors.onSurfaceVariant
            Column(
                modifier = Modifier.weight(1f).clip(shape)
                    .background(if (active) colors.primary.copy(alpha = 0.14f) else colors.surface)
                    .border(1.dp, if (active) colors.primary.copy(alpha = 0.48f) else Color.Transparent, shape)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) })
                    .padding(horizontal = 7.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(tab.icon, null, Modifier.size(16.dp), tint = accent)
                    Text(
                        counts[index].toString(),
                        Modifier.weight(1f).padding(start = 4.dp),
                        color = accent,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    tab.label,
                    color = if (active) colors.onSurface else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun LibraryTracks(
    tab: LibraryTab,
    tracks: List<Track>,
    searching: Boolean,
    onPlay: (List<Track>, Track) -> Unit,
    onRemoveDownload: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 20.dp),
    ) {
        item(key = "collection") {
            CollectionCard(
                tab = tab,
                tracks = tracks,
                searching = searching,
                onPlay = { onPlay(tracks, tracks.first()) },
                onShuffle = { tracks.shuffled().let { onPlay(it, it.first()) } },
            )
        }
        items(tracks, key = { "track:${it.id}" }) { track ->
            TrackListItem(
                track = track,
                onClick = { onPlay(tracks, track) },
                trailing = if (tab == LibraryTab.DOWNLOADS) {
                    {
                        IconButton(onClick = { onRemoveDownload(track.id) }) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                "Eliminar descarga",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else null,
            )
        }
    }
}

@Composable
private fun CollectionCard(
    tab: LibraryTab,
    tracks: List<Track>,
    searching: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    val colors = MaterialTheme.colorScheme
    val covers = remember(tracks) { tracks.libraryArtwork() }
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(lerp(colors.surface, colors.primary, 0.25f), colors.surface)))
            .border(1.dp, colors.primary.copy(alpha = 0.30f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverMosaic(
                artwork = covers,
                icon = tab.icon,
                modifier = Modifier.size(84.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (searching) "Resultados" else tab.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(songCount(tracks.size), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                Text("Reproducir", Modifier.padding(start = 6.dp))
            }
            FilledTonalIconButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, "Reproducir en orden aleatorio")
            }
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: Playlist,
    tracks: List<Track>?,
    localCovers: Map<String, String>,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val covers = remember(tracks, localCovers) {
        tracks.orEmpty().asSequence().map { it.withLibraryCover(localCovers) }.libraryArtwork()
    }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(colors.surface)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(8.dp),
    ) {
        CoverMosaic(
            artwork = covers,
            icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 6.dp, top = 6.dp, bottom = 6.dp)) {
                Text(
                    playlist.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tracks != null) {
                    Text(
                        songCount(tracks.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Outlined.DeleteOutline, "Eliminar ${playlist.name}", tint = colors.onSurfaceVariant)
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar esta playlist?") },
            text = { Text(playlist.name) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun CoverMosaic(artwork: List<String>, icon: ImageVector, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when (artwork.size) {
            0 -> Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            1 -> ArtworkImage(artwork.first(), null, Modifier.fillMaxSize(), cornerRadius = 0.dp)
            2 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                artwork.forEach { ArtworkImage(it, null, Modifier.weight(1f).fillMaxSize(), cornerRadius = 0.dp) }
            }
            3 -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ArtworkImage(artwork.first(), null, Modifier.weight(1f).fillMaxSize(), cornerRadius = 0.dp)
                Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    artwork.drop(1).forEach {
                        ArtworkImage(it, null, Modifier.weight(1f).fillMaxWidth(), cornerRadius = 0.dp)
                    }
                }
            }
            else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                artwork.chunked(2).forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        row.forEach { ArtworkImage(it, null, Modifier.weight(1f).fillMaxSize(), cornerRadius = 0.dp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryEmpty(tab: LibraryTab, search: String) {
    if (search.isEmpty()) {
        EmptyState(tab.icon, tab.emptyTitle, tab.emptySubtitle)
    } else {
        EmptyState(Icons.Outlined.Search, "Sin coincidencias", "Prueba con otro nombre.")
    }
}

private fun Track.withLibraryCover(localCovers: Map<String, String>): Track =
    localCovers[id]?.let { if (it == artworkUrl) this else copy(artworkUrl = it) } ?: this

private fun List<Track>.libraryArtwork(): List<String> = asSequence().libraryArtwork()

private fun Sequence<Track>.libraryArtwork(): List<String> =
    mapNotNull { it.artworkUrl?.takeIf(String::isNotBlank) }.distinct().take(4).toList()

private fun Track.matches(search: String): Boolean = search.isEmpty() ||
    listOfNotNull(title, artist, album).any { it.searchText().contains(search) }

private val accents = Regex("\\p{M}+")

private fun String.searchText(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(accents, "").lowercase()

private fun songCount(count: Int): String = if (count == 1) "1 canción" else "$count canciones"
