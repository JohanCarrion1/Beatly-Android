package com.beatly.app.feature.library.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.data.download.FavoritesDownloadProgress
import com.beatly.app.core.data.preferences.RecentTrack
import com.beatly.app.core.designsystem.component.CreatePlaylistDialog
import com.beatly.app.core.designsystem.component.DownloadTypeDialog
import com.beatly.app.core.designsystem.component.EmptyState
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import org.koin.androidx.compose.koinViewModel

@Composable
internal fun LibraryScreen(
    onPlaylistClick: (Long) -> Unit,
    onYoutubeLibraryClick: () -> Unit,
    initialCollection: String? = null,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    var openedKey by rememberSaveable(initialCollection) { mutableStateOf(initialCollection) }
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.ALL) }
    var order by rememberSaveable { mutableStateOf(LibraryOrder.RECENT) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable(openedKey) { mutableStateOf(false) }
    var query by rememberSaveable(openedKey) { mutableStateOf("") }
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
        downloads.mapNotNull { track -> track.artworkUrl?.let { track.id to it } }.toMap()
    }
    val favorites = remember(likes) { LibraryCollection(FAVORITES_KEY, "Tus favoritas", LibraryKind.FAVORITES, likes) }
    val saved = remember(playlists, likes, downloads, history) { savedCollections(playlists, likes, downloads, history) }
    val opened = when (openedKey) {
        null -> null
        FAVORITES_KEY -> favorites
        DOWNLOADS_KEY -> LibraryCollection(DOWNLOADS_KEY, "Música sin conexión", LibraryKind.DOWNLOADS, downloads)
        HISTORY_KEY -> LibraryCollection(HISTORY_KEY, "Escuchas recientes", LibraryKind.HISTORY)
        else -> saved.firstOrNull { it.key == openedKey }
    }
    val search = remember(query) { query.searchText() }
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    fun resetBrowserScroll() {
        listState.requestScrollToItem(0)
        gridState.requestScrollToItem(0)
    }
    fun updateQuery(value: String) {
        query = value
        if (openedKey == null) resetBrowserScroll()
    }
    fun closeSearch() {
        searchOpen = false
        updateQuery("")
    }

    BackHandler(enabled = searchOpen || openedKey != null) {
        if (searchOpen) closeSearch() else openedKey = null
    }

    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(
                start = if (openedKey == null) 20.dp else 6.dp, end = 12.dp, top = 9.dp, bottom = 6.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (openedKey != null) {
                IconButton(onClick = { openedKey = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a la biblioteca") }
            }
            Text(
                text = if (openedKey == null) "Biblioteca" else opened?.title ?: "Colección",
                modifier = Modifier.weight(1f),
                style = if (openedKey == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { if (searchOpen) closeSearch() else searchOpen = true }) {
                Icon(
                    if (searchOpen) Icons.Outlined.Close else Icons.Outlined.Search,
                    if (searchOpen) "Cerrar búsqueda" else "Buscar",
                )
            }
            if (openedKey == null) {
                IconButton(onClick = { importOpen = true }) { Icon(Icons.Outlined.Link, "Importar playlist") }
                FilledTonalIconButton(onClick = { showCreateDialog = true }) { Icon(Icons.Outlined.Add, "Nueva playlist") }
            }
        }

        if (searchOpen) {
            val focus = remember { FocusRequester() }
            OutlinedTextField(
                value = query,
                onValueChange = ::updateQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus),
                label = { Text(if (openedKey == null) "Buscar colecciones" else "Buscar canciones") },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        }

        if (openedKey == null) {
            if (!searchOpen) LibraryYoutubeLink(onYoutubeLibraryClick)
            LibraryControls(
                filter, order, grid,
                onFilter = {
                    if (filter != it) resetBrowserScroll()
                    filter = it
                },
                onOrder = {
                    if (order != it) resetBrowserScroll()
                    order = it
                },
                onToggleGrid = { grid = !grid },
            )
            val collections = remember(favorites, saved, filter, order, search) {
                visibleCollections(favorites, saved, filter, order, search)
            }
            LibraryBrowser(
                collections, filter, search, downloads.size, history.size, grid, listState, gridState, localCovers,
                onOpenCollection = { collection ->
                    val playlistId = collection.playlistId
                    if (playlistId == null) openedKey = collection.key else onPlaylistClick(playlistId)
                },
                onOpenShortcut = { openedKey = it },
                viewModel = viewModel,
            )
        } else if (opened != null) {
            key(opened.key) {
                LibraryCollectionDetail(opened, history, search, localCovers, viewModel)
            }
        } else {
            EmptyState(LibraryKind.ALBUM.icon, "Colección vacía", "Las canciones guardadas aparecerán aquí.")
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
private fun LibraryCollectionDetail(
    collection: LibraryCollection,
    history: List<RecentTrack>,
    search: String,
    localCovers: Map<String, String>,
    viewModel: LibraryViewModel,
) {
    if (collection.kind == LibraryKind.HISTORY) {
        val visibleHistory = remember(history, search, localCovers) {
            history.filter { it.toTrack().matches(search) }.map { entry ->
                localCovers[entry.id]?.let { entry.copy(artworkUrl = it) } ?: entry
            }
        }
        if (visibleHistory.isEmpty() && search.isNotEmpty()) {
            EmptyState(Icons.Outlined.Search, "Sin coincidencias", "Prueba con otro nombre.")
        } else {
            ListeningHistory(visibleHistory, viewModel::play, viewModel::clearListeningHistory)
        }
        return
    }

    val tracks = remember(collection.tracks, search, localCovers) {
        collection.tracks.filter { it.matches(search) }.map { it.withLibraryCover(localCovers) }
    }
    if (tracks.isEmpty()) {
        val message = when (collection.kind) {
            LibraryKind.FAVORITES -> "Marca una canción con el corazón para guardarla aquí."
            LibraryKind.DOWNLOADS -> "Guarda una canción en el dispositivo para escucharla sin internet."
            else -> "Las canciones guardadas aparecerán aquí."
        }
        EmptyState(
            if (search.isEmpty()) collection.kind.icon else Icons.Outlined.Search,
            if (search.isEmpty()) "Aún no hay canciones" else "Sin coincidencias",
            if (search.isEmpty()) message else "Prueba con otro nombre.",
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp)) {
        item(key = "collection") {
            CollectionHeader(
                collection = collection,
                tracks = tracks,
                searching = search.isNotEmpty(),
                onPlay = { viewModel.play(tracks, tracks.first()) },
                onShuffle = { tracks.shuffled().let { viewModel.play(it, it.first()) } },
                downloadAction = if (collection.kind == LibraryKind.FAVORITES) {
                    { FavoritesDownloadAction(collection.tracks, viewModel) }
                } else null,
            )
        }
        items(tracks, key = { "track:${it.id}" }) { track ->
            TrackListItem(
                track = track,
                onClick = { viewModel.play(tracks, track) },
                trailing = if (collection.kind == LibraryKind.DOWNLOADS) {
                    {
                        IconButton(onClick = { viewModel.removeDownload(track.id) }) {
                            Icon(Icons.Outlined.DeleteOutline, "Eliminar descarga", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else null,
            )
        }
    }
}

@Composable
private fun CollectionHeader(
    collection: LibraryCollection,
    tracks: List<Track>,
    searching: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    downloadAction: (@Composable () -> Unit)?,
) {
    val round = RoundedCornerShape(22.dp)
    val colors = MaterialTheme.colorScheme
    val covers = remember(tracks, collection.kind) {
        val artwork = tracks.asSequence().libraryArtwork()
        when (collection.kind) {
            LibraryKind.ALBUM -> artwork.take(1)
            LibraryKind.ARTIST -> emptyList()
            else -> artwork
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp)
            .clip(round)
            .background(Brush.horizontalGradient(listOf(lerp(colors.surface, colors.primary, 0.23f), colors.surface)))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverMosaic(covers, collection.kind.icon, Modifier.size(74.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    if (searching) "Resultados" else collection.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
        downloadAction?.invoke()
    }
}

@Composable
private fun FavoritesDownloadAction(tracks: List<Track>, viewModel: LibraryViewModel) {
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val progress by viewModel.favoritesDownloadProgress.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.downloadFavorites(tracks, DownloadType.LOCAL)
        else Toast.makeText(context, "Permite el acceso a Música para exportar MP3.", Toast.LENGTH_LONG).show()
    }
    OutlinedButton(
        onClick = { showOptions = true },
        enabled = progress?.running != true,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Outlined.Download, null, Modifier.size(19.dp))
        Text("Descargar", Modifier.padding(start = 8.dp))
    }
    progress?.let { FavoritesDownloadStatus(it) }
    if (showOptions) {
        DownloadTypeDialog(
            title = "Tus favoritas",
            description = "El lote usa los archivos que ya tienes en este dispositivo y omite las canciones que solo están disponibles por streaming.",
            onDismiss = { showOptions = false },
            onSelect = { type ->
                showOptions = false
                if (type == DownloadType.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                ) {
                    storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    viewModel.downloadFavorites(tracks, type)
                }
            },
        )
    }
}

@Composable
private fun FavoritesDownloadStatus(progress: FavoritesDownloadProgress) {
    if (progress.running) {
        LinearProgressIndicator(
            progress = { progress.processed.toFloat() / progress.total.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val status = if (progress.running) {
        "Procesadas ${progress.processed} de ${progress.total}"
    } else {
        "${progress.saved} guardadas · ${progress.alreadySaved} ya disponibles · ${progress.unavailable} sin archivo local · ${progress.failed} errores"
    }
    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}
