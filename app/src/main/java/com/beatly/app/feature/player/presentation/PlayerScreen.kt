package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.common.*
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.*
import com.beatly.app.core.designsystem.component.*
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.RepeatMode
import java.io.File

@Composable
fun PlayerScreen(
    state: PlayerUiState,
    onBack: () -> Unit,
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    onShuffleToggle: () -> Unit = {},
    onRepeatToggle: () -> Unit = {},
    onSeek: (Float) -> Unit = {},
    onQueueClick: () -> Unit = {},
    isLiked: Boolean = false,
    downloadState: TrackDownloadUi = TrackDownloadUi.None,
    onToggleLike: () -> Unit = {},
    onDownload: (DownloadType) -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onRemoveDownload: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val dominant = rememberDominantColor(state.artworkUrl)
    val context = LocalContext.current
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showLyrics by remember(state.mediaId) { mutableStateOf(false) }
    var lyrics by remember(state.mediaId) { mutableStateOf<SongLyrics?>(null) }
    var lyricsLoading by remember(state.mediaId) { mutableStateOf(false) }
    val duration = state.currentTrack?.durationSeconds ?: (state.durationMs / 1000).toInt().takeIf { it > 0 }
    LaunchedEffect(state.mediaId, duration) {
        if (!state.hasCurrent) return@LaunchedEffect
        lyricsLoading = true
        try {
            lyrics = LyricsClient.load(state.artist.orEmpty(), state.title.orEmpty(), state.currentTrack?.album,
                duration, File(context.filesDir, "lyrics"))
        } finally { lyricsLoading = false }
    }
    val active = lyrics?.activeIndex(state.positionMs) ?: -1
    val surface = (dominant ?: SurfaceVariant).copy(alpha = 0.8f)
    LazyColumn(
        modifier = modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(surface, Background)))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "context") {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Reproduciendo en Beatly", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
                Text(state.currentTrack?.album ?: "Tu música", style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
            }
        }
        item(key = "artwork") {
            ArtworkImage(state.artworkUrl, state.title,
                Modifier.fillMaxWidth().padding(top = 12.dp).aspectRatio(1f), cornerRadius = 12.dp)
            if (!lyrics?.lines.isNullOrEmpty()) {
                val currentLine = lyrics!!.lines.getOrNull(active)?.text.orEmpty()
                Text(currentLine.ifBlank { "♪" }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp),
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(state.title ?: "Sin reproducción", style = MaterialTheme.typography.headlineSmall,
                        color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(state.artist.orEmpty(), style = MaterialTheme.typography.titleMedium, color = OnSurfaceVariant)
                }
                TrackLikeButton(isLiked, onToggleLike)
            }
        }
        item(key = "progress") {
            Column {
                Slider(value = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f,
                    onValueChange = onSeek, enabled = state.hasCurrent,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.22f)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDurationMs(state.positionMs), color = OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Text(formatDurationMs(state.durationMs), color = OnSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item(key = "controls") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onShuffleToggle) { Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (state.shuffleEnabled) Primary else Color.White) }
                IconButton(onClick = onPrevious, enabled = state.hasPrevious) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(68.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                    Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        if (state.isPlaying) "Pausar" else "Reproducir", Modifier.size(36.dp))
                }
                IconButton(onClick = onNext, enabled = state.hasNext) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(32.dp)) }
                IconButton(onClick = onRepeatToggle) { Icon(if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repetir", tint = if (state.repeatMode == RepeatMode.OFF) Color.White else Primary) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TrackDownloadButton(downloadState, { showDownloadDialog = true }, onCancelDownload, onRemoveDownload)
                IconButton(onClick = {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "${state.title.orEmpty()} — ${state.artist.orEmpty()}")
                    }
                    context.startActivity(android.content.Intent.createChooser(share, "Compartir canción"))
                }, enabled = state.hasCurrent) { Icon(Icons.Filled.Share, "Compartir canción") }
                IconButton(onClick = onQueueClick, enabled = state.queue.isNotEmpty()) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Cola de reproducción") }
            }
        }
        item(key = "lyrics") {
            Card(colors = CardDefaults.cardColors(containerColor = surface), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Letra", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
                    when {
                        lyricsLoading -> CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                        lyrics?.instrumental == true -> Text("Esta canción es instrumental.", color = Color.White)
                        !lyrics?.lines.isNullOrEmpty() -> {
                            val lines = lyrics!!.lines
                            val first = (active - 1).coerceAtLeast(0)
                            lines.drop(first).take(4).forEachIndexed { index, line ->
                                val selected = first + index == active
                                Text(line.text.ifBlank { "♪" }, color = Color.White.copy(alpha = if (selected) 1f else 0.55f),
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        if (state.durationMs > 0) onSeek((line.timeMs.toFloat() / state.durationMs).coerceIn(0f, 1f))
                                    })
                            }
                            Text("Sincronizada · ${lyrics!!.source}", color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                        }
                        !lyrics?.plain.isNullOrBlank() -> {
                            Text(lyrics!!.plain, maxLines = 6, overflow = TextOverflow.Ellipsis, color = Color.White)
                            Text("Letra sin sincronización", color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                        else -> Text("No encontramos la letra de esta canción.", color = Color.White.copy(alpha = 0.8f))
                    }
                    if (lyrics != null && lyrics?.instrumental != true) TextButton(onClick = { showLyrics = true }) {
                        Text("Mostrar la letra completa", color = Color.White)
                    }
                }
            }
        }
        item(key = "about") {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Acerca de esta canción", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(state.artist.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    state.currentTrack?.album?.let { Text("Álbum · $it", color = OnSurfaceVariant) }
                    if (state.durationMs > 0) Text("Duración · ${formatDurationMs(state.durationMs)}", color = OnSurfaceVariant)
                }
            }
        }
    }
    if (showLyrics && lyrics != null) {
        val listState = rememberLazyListState()
        LaunchedEffect(active) { if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0)) }
        AlertDialog(onDismissRequest = { showLyrics = false }, title = { Text(state.title.orEmpty()) },
            text = {
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (lyrics!!.lines.isEmpty()) item { Text(lyrics!!.plain) }
                    else itemsIndexed(lyrics!!.lines) { index, line ->
                        Text(line.text.ifBlank { "♪" }, fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal,
                            color = if (index == active) Primary else OnSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (state.durationMs > 0) onSeek((line.timeMs.toFloat() / state.durationMs).coerceIn(0f, 1f))
                            })
                    }
                }
            }, confirmButton = { TextButton(onClick = { showLyrics = false }) { Text("Cerrar") } })
    }
    if (showDownloadDialog) DownloadTypeDialog(state.title.orEmpty(), { showDownloadDialog = false }) { type ->
        showDownloadDialog = false
        onDownload(type)
    }
}
