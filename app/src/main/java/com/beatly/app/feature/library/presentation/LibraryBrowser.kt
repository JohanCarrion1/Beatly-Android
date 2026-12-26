package com.beatly.app.feature.library.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.EmptyState

internal val LibraryKind.icon: ImageVector
    get() = when (this) {
        LibraryKind.FAVORITES -> Icons.Outlined.FavoriteBorder
        LibraryKind.DOWNLOADS -> Icons.Outlined.Download
        LibraryKind.HISTORY -> Icons.Outlined.History
        LibraryKind.PLAYLIST -> Icons.AutoMirrored.Outlined.PlaylistPlay
        LibraryKind.ALBUM -> Icons.Outlined.Album
        LibraryKind.ARTIST -> Icons.Outlined.PersonOutline
    }

@Composable
internal fun LibraryYoutubeLink(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceVariant,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.30f)),
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.PlayCircleOutline, null, tint = colors.primary)
            Text(
                "YouTube Music",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
            )
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = colors.primary)
        }
    }
}

@Composable
internal fun LibraryControls(
    filter: LibraryFilter,
    order: LibraryOrder,
    grid: Boolean,
    onFilter: (LibraryFilter) -> Unit,
    onOrder: (LibraryOrder) -> Unit,
    onToggleGrid: () -> Unit,
) {
    var showOrders by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryFilter.entries.forEach { option ->
            FilterChip(
                selected = filter == option,
                onClick = { onFilter(option) },
                label = { Text(option.label) },
                shape = RoundedCornerShape(12.dp),
            )
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            TextButton(onClick = { showOrders = true }) {
                Icon(Icons.AutoMirrored.Outlined.Sort, null, Modifier.size(18.dp))
                Text(order.label, Modifier.padding(start = 8.dp))
            }
            DropdownMenu(showOrders, onDismissRequest = { showOrders = false }) {
                LibraryOrder.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            showOrders = false
                            onOrder(option)
                        },
                    )
                }
            }
        }
        IconButton(onClick = onToggleGrid) {
            Icon(
                if (grid) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                if (grid) "Ver como lista" else "Ver como cuadrícula",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun LibraryBrowser(
    collections: List<LibraryCollection>,
    filter: LibraryFilter,
    search: String,
    downloads: Int,
    history: Int,
    grid: Boolean,
    listState: LazyListState,
    gridState: LazyGridState,
    localCovers: Map<String, String>,
    onOpenCollection: (LibraryCollection) -> Unit,
    onOpenShortcut: (String) -> Unit,
    viewModel: LibraryViewModel,
) {
    val pinned = collections.firstOrNull()?.takeIf {
        it.kind == LibraryKind.FAVORITES && filter == LibraryFilter.ALL && search.isEmpty()
    }
    val entries = if (pinned == null) collections else collections.drop(1)
    val tile: @Composable (LibraryCollection, Boolean) -> Unit = { collection, asCard ->
        LibraryTile(collection, localCovers, asCard, viewModel, onOpen = { onOpenCollection(collection) })
    }
    val shortcuts: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LibraryShortcut(LibraryKind.DOWNLOADS, songCount(downloads), Modifier.weight(1f)) {
                onOpenShortcut(DOWNLOADS_KEY)
            }
            LibraryShortcut(LibraryKind.HISTORY, if (history == 1) "1 escucha" else "$history escuchas", Modifier.weight(1f)) {
                onOpenShortcut(HISTORY_KEY)
            }
        }
    }
    if (collections.isEmpty()) {
        EmptyState(
            icon = if (search.isNotEmpty()) Icons.Outlined.Search else filter.kind?.icon ?: LibraryKind.FAVORITES.icon,
            title = if (search.isNotEmpty()) "Sin coincidencias" else when (filter) {
                LibraryFilter.ALBUMS -> "Aún no hay álbumes"
                LibraryFilter.ARTISTS -> "Aún no hay artistas"
                else -> "Tu biblioteca está vacía"
            },
            subtitle = if (search.isNotEmpty()) "Prueba con otro nombre." else
                "Guarda canciones para ver aquí sus álbumes y artistas.",
        )
    } else if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(138.dp),
            state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (pinned != null) {
                item(key = pinned.key, span = { GridItemSpan(maxLineSpan) }, contentType = pinned.kind) { tile(pinned, false) }
                item(key = "shortcuts", span = { GridItemSpan(maxLineSpan) }) { shortcuts() }
            }
            items(entries, key = LibraryCollection::key, contentType = { it.kind }) { tile(it, true) }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (pinned != null) {
                item(key = pinned.key, contentType = pinned.kind) { tile(pinned, false) }
                item(key = "shortcuts") { shortcuts() }
            }
            items(entries, key = LibraryCollection::key, contentType = { it.kind }) { tile(it, false) }
        }
    }
}

@Composable
private fun LibraryShortcut(kind: LibraryKind, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceVariant,
    ) {
        Row(
            Modifier.heightIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(kind.icon, null, Modifier.size(19.dp), tint = colors.primary)
            Column {
                Text(kind.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LibraryTile(
    collection: LibraryCollection,
    localCovers: Map<String, String>,
    grid: Boolean,
    viewModel: LibraryViewModel,
    onOpen: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isFavorites = collection.kind == LibraryKind.FAVORITES
    val playlistId = collection.playlistId
    val tracks = if (playlistId == null) {
        collection.tracks
    } else {
        val flow = remember(viewModel, playlistId) { viewModel.observePlaylistTracks(playlistId) }
        val observed by flow.collectAsStateWithLifecycle(initialValue = null)
        observed
    }
    val artwork = remember(tracks, localCovers, collection.kind) {
        val covers = tracks.orEmpty().asSequence().map { it.withLibraryCover(localCovers) }.libraryArtwork()
        when (collection.kind) {
            LibraryKind.ALBUM -> covers.take(1)
            LibraryKind.ARTIST -> emptyList()
            else -> covers
        }
    }
    val title: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                collection.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (playlistId != null && tracks != null) "Playlist · ${songCount(tracks.size)}" else collection.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val options: @Composable () -> Unit = {
        if (playlistId != null) PlaylistOptions(collection.title, onDelete = { viewModel.deletePlaylist(playlistId) })
    }
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = if (isFavorites) colors.primary.copy(alpha = 0.11f) else colors.surface,
        border = if (isFavorites) BorderStroke(1.dp, colors.primary.copy(alpha = 0.40f)) else null,
    ) {
        if (grid) {
            Column(Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CoverMosaic(artwork, collection.kind.icon, Modifier.fillMaxWidth().aspectRatio(1f))
                Row(Modifier.heightIn(min = 49.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).padding(start = 2.dp)) { title() }
                    options()
                }
            }
        } else {
            Row(
                Modifier.heightIn(min = 70.dp).padding(start = 9.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverMosaic(artwork, collection.kind.icon, Modifier.size(54.dp))
                Box(Modifier.weight(1f)) { title() }
                options()
                if (playlistId == null) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(17.dp),
                        tint = if (isFavorites) colors.primary else colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistOptions(title: String, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(Icons.Outlined.MoreVert, "Opciones de $title", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(text = { Text("Eliminar playlist") }, onClick = {
                menuOpen = false
                confirmDelete = true
            })
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Eliminar esta playlist?") },
            text = { Text(title) },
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
internal fun CoverMosaic(artwork: List<String>, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(
            Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.26f), colors.surfaceVariant)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        when (artwork.size) {
            0 -> Icon(icon, null, Modifier.fillMaxSize(0.43f), tint = colors.primary)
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
