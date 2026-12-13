package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.beatly.app.core.common.*
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.*
import com.beatly.app.core.designsystem.component.*
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.RepeatMode
import com.beatly.app.core.player.SleepTimerState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    state: PlayerUiState,
    onBack: () -> Unit,
    sleepTimer: SleepTimerState,
    onStartSleepTimer: (Int) -> Unit,
    onSleepAtEndOfTrack: () -> Unit,
    onCancelSleepTimer: () -> Unit,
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
    onStartRadio: () -> Unit = {},
    onAddToPlaylist: (Track) -> Unit,
    onPlaybackSpeed: (Float) -> Unit,
    loadRelated: suspend (Track) -> List<Track>,
    onPlayRelated: (Track, List<Track>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    var showLyrics by remember(state.mediaId) { mutableStateOf(false) }
    var showRelated by remember(state.mediaId) { mutableStateOf(false) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var lyrics by remember(state.mediaId) { mutableStateOf<SongLyrics?>(null) }
    var lyricsLoading by remember(state.mediaId) { mutableStateOf(false) }
    val duration = (state.durationMs / 1000).toInt().takeIf { it > 0 } ?: state.currentTrack?.durationSeconds
    LaunchedEffect(state.mediaId, duration) {
        if (!state.hasCurrent) return@LaunchedEffect
        lyricsLoading = true
        try {
            lyrics = LyricsClient.load(state.artist.orEmpty(), state.title.orEmpty(), state.currentTrack?.album,
                duration, File(context.filesDir, "lyrics"))
        } finally { lyricsLoading = false }
    }
    val active = lyrics?.activeIndex(state.positionMs) ?: -1
    val coverTint = rememberDominantColor(state.artworkUrl)
    val tintedBackground = lerp(Background, Primary, 0.19f)
    val playerTop = coverTint?.let { lerp(tintedBackground, it, 0.05f) } ?: tintedBackground
    val openMenu = LocalTrackMenu.current
    // While dragging, the bar follows the finger and seeks once on release.
    var dragged by remember(state.mediaId) { mutableStateOf<Float?>(null) }
    val played = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (state.durationMs > 0) {
        (state.bufferedPositionMs.toFloat() / state.durationMs).coerceIn(played, 1f)
    } else 0f
    val buffering = state.isBuffering && state.playWhenReady
    val pausable = state.isPlaying || buffering
    val playbackError = state.errorMessage

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .background(Brush.verticalGradient(0f to playerTop, 0.68f to Background))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.KeyboardArrowDown, "Cerrar", Modifier.size(32.dp), tint = Color.White)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    state.source?.let { "REPRODUCIENDO DESDE ${it.kind.uppercase()}" } ?: "REPRODUCIENDO",
                    style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f),
                )
                Text(state.source?.name ?: state.currentTrack?.album ?: "Tu música", style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
            }
            IconButton(
                onClick = { showSleepTimer = true },
                enabled = state.hasCurrent || sleepTimer != SleepTimerState.Off,
            ) {
                Icon(
                    Icons.Outlined.Bedtime,
                    "Temporizador de apagado",
                    tint = if (sleepTimer == SleepTimerState.Off) Color.White else Primary,
                )
            }
            IconButton(onClick = { state.currentTrack?.let(openMenu) }, enabled = state.currentTrack != null) {
                Icon(Icons.Filled.MoreVert, "Más opciones", tint = Color.White)
            }
        }

        BoxWithConstraints(Modifier.weight(1f).playerContentWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Small screens scroll instead of squeezing the controls.
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtworkImage(
                    state.artworkUrl, state.title,
                    Modifier.fillMaxWidth().aspectRatio(1f), cornerRadius = 8.dp,
                )

                Column(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                state.title ?: "Sin reproducción",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = OnBackground,
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(),
                            )
                            Text(
                                state.artist.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = OnSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        state.currentTrack?.let { track ->
                            IconButton(onClick = { onAddToPlaylist(track) }) {
                                Icon(
                                    Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = "Añadir a playlist",
                                    tint = Primary,
                                )
                            }
                        }
                    }
                    val line = lyrics?.lines?.getOrNull(active)?.text.orEmpty()
                    if (!lyrics?.lines.isNullOrEmpty()) {
                        Text(line.ifBlank { "♪" }, style = MaterialTheme.typography.bodyLarge, color = Color.White,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp).clickable { showLyrics = true })
                    }
                }

                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PillButton(if (isLiked) "Te gusta" else "Me gusta", onToggleLike,
                        icon = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, filled = isLiked)
                    when (downloadState) {
                        is TrackDownloadUi.Downloading -> PillButton(
                            downloadState.label, onCancelDownload, icon = Icons.Filled.Close)
                        TrackDownloadUi.Downloaded -> PillButton(
                            "Descargada", { state.currentTrack?.let(openMenu) }, icon = Icons.Filled.DownloadDone,
                        )
                        is TrackDownloadUi.Failed -> PillButton(
                            "Reintentar descarga", { showDownloadDialog = true }, icon = Icons.Filled.Refresh,
                        )
                        else -> PillButton("Descargar", { showDownloadDialog = true }, icon = Icons.Filled.Download)
                    }
                    PillButton("Radio", onStartRadio, icon = Icons.Filled.Radio)
                    PillButton("${state.playbackSpeed.speedLabel()} ×", { showSpeed = true },
                        icon = Icons.Filled.Speed)
                    PillButton("Compartir", {
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, "${state.title.orEmpty()} — ${state.artist.orEmpty()}")
                        }
                        context.startActivity(android.content.Intent.createChooser(share, "Compartir canción"))
                    }, icon = Icons.Filled.Share)
                }

                Column {
                    val failure = (downloadState as? TrackDownloadUi.Failed)?.message
                    if (!failure.isNullOrBlank()) {
                        Text(failure, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Slider(
                        value = dragged ?: played,
                        onValueChange = { dragged = it },
                        onValueChangeFinished = {
                            dragged?.let(onSeek)
                            dragged = null
                        },
                        enabled = state.hasCurrent && state.durationMs > 0L,
                        modifier = Modifier.fillMaxWidth(),
                        // Reserve the thumb's travel in Slider, then draw it on the track's axis.
                        thumb = { Spacer(Modifier.size(SeekThumbDiameter)) },
                        track = { slider ->
                            Canvas(Modifier.fillMaxWidth().height(SeekThumbDiameter)) {
                                val rtl = layoutDirection == LayoutDirection.Rtl
                                val start = Offset(if (rtl) size.width else 0f, center.y)
                                val stroke = 4.dp.toPx()
                                fun end(fraction: Float) = Offset(
                                    size.width * if (rtl) 1f - fraction else fraction,
                                    center.y,
                                )
                                drawLine(OnSurfaceVariant.copy(alpha = 0.22f), start, end(1f), stroke, StrokeCap.Round)
                                if (buffered > 0f) {
                                    drawLine(OnSurfaceVariant.copy(alpha = 0.50f), start, end(buffered), stroke, StrokeCap.Round)
                                }
                                val thumbCenter = end(slider.value)
                                if (slider.value > 0f) {
                                    drawLine(Primary, start, thumbCenter, stroke, StrokeCap.Round)
                                }
                                drawCircle(Primary, radius = size.height / 2f, center = thumbCenter)
                            }
                        },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        val shown = dragged?.let { (it * state.durationMs).toLong() } ?: state.positionMs
                        Text(formatDurationMs(shown), color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelMedium)
                        Text(formatDurationMs(state.durationMs), color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    if (playbackError != null) {
                        Text(playbackError, color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onShuffleToggle, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (state.shuffleEnabled) Primary else Color.White) }
                    IconButton(onClick = onPrevious, enabled = state.hasPrevious, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(32.dp)) }
                    FilledIconButton(
                        onClick = onPlayPause,
                        enabled = state.hasCurrent,
                        modifier = Modifier.size(64.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Primary, contentColor = OnPrimary),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (buffering) {
                                CircularProgressIndicator(Modifier.size(48.dp), color = OnPrimary, strokeWidth = 2.dp)
                            }
                            val (icon, label) = when {
                                playbackError != null -> Icons.Filled.Refresh to "Reintentar"
                                pausable -> Icons.Filled.Pause to "Pausar"
                                else -> Icons.Filled.PlayArrow to "Reproducir"
                            }
                            Icon(
                                icon, label, Modifier.size(if (buffering) 24.dp else 36.dp),
                            )
                        }
                    }
                    IconButton(onClick = onNext, enabled = state.hasNext, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(32.dp)) }
                    IconButton(onClick = onRepeatToggle, modifier = Modifier.weight(1f)) { Icon(if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        "Repetir", tint = if (state.repeatMode == RepeatMode.OFF) Color.White else Primary) }
                }
            }
        }

        Row(Modifier.playerContentWidth().padding(vertical = 4.dp)) {
            PlayerTab("Cola", onQueueClick, state.queue.isNotEmpty(), Modifier.weight(1f))
            PlayerTab("Letra", { showLyrics = true }, state.hasCurrent, Modifier.weight(1f))
            PlayerTab("Similares", { showRelated = true }, state.currentTrack != null, Modifier.weight(1f))
        }
    }

    if (showRelated) {
        state.currentTrack?.let { track ->
            RelatedSongsSheet(track, loadRelated, onDismiss = { showRelated = false }) { song, songs ->
                showRelated = false
                onPlayRelated(song, songs)
            }
        }
    }
    if (showSpeed) {
        AlertDialog(
            onDismissRequest = { showSpeed = false },
            title = { Text("Velocidad de reproducción") },
            text = {
                Column {
                    listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            row.forEach { speed ->
                                FilterChip(
                                    selected = state.playbackSpeed == speed,
                                    onClick = { onPlaybackSpeed(speed); showSpeed = false },
                                    label = { Text("${speed.speedLabel()} ×") },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSpeed = false }) { Text("Cerrar") } },
        )
    }

    if (showLyrics) {
        val listState = rememberLazyListState()
        LaunchedEffect(active) { if (active >= 0) listState.animateScrollToItem((active - 2).coerceAtLeast(0)) }
        ModalBottomSheet(
            onDismissRequest = { showLyrics = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SurfaceVariant,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val song = lyrics
                when {
                    lyricsLoading -> item { CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp)) }
                    song?.instrumental == true -> item { Text("Esta canción es instrumental.", color = Color.White) }
                    song != null && song.lines.isNotEmpty() -> {
                        itemsIndexed(song.lines) { index, line ->
                            Text(line.text.ifBlank { "♪" }, style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White.copy(alpha = if (index == active) 1f else 0.4f),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (state.durationMs > 0) onSeek((line.timeMs.toFloat() / state.durationMs).coerceIn(0f, 1f))
                                })
                        }
                        item { Text("Sincronizada · ${song.source}", color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    }
                    !song?.plain.isNullOrBlank() -> {
                        item { Text(song?.plain.orEmpty(), style = MaterialTheme.typography.titleMedium, color = Color.White) }
                        item { Text("Letra sin sincronización", color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall) }
                    }
                    else -> item { Text("No encontramos la letra de esta canción.", color = Color.White) }
                }
            }
        }
    }
    if (showSleepTimer) {
        SleepTimerDialog(
            timer = sleepTimer,
            hasTrack = state.hasCurrent,
            onSelectMinutes = { minutes ->
                onStartSleepTimer(minutes)
                showSleepTimer = false
            },
            onEndOfTrack = {
                onSleepAtEndOfTrack()
                showSleepTimer = false
            },
            onCancel = {
                onCancelSleepTimer()
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false },
        )
    }

    if (showDownloadDialog) DownloadTypeDialog(state.title.orEmpty(), { showDownloadDialog = false }) { type ->
        showDownloadDialog = false
        onDownload(type)
    }
}

private val SeekThumbDiameter = 12.dp

private fun Modifier.playerContentWidth() = padding(horizontal = 20.dp).widthIn(max = 400.dp).fillMaxWidth()

private fun Float.speedLabel(): String =
    toString().removeSuffix(".0").replace('.', ',')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RelatedSongsSheet(
    track: Track,
    loadRelated: suspend (Track) -> List<Track>,
    onDismiss: () -> Unit,
    onPlay: (Track, List<Track>) -> Unit,
) {
    var songs by remember(track.id) { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(track.id) {
        songs = loadRelated(track)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceVariant,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.75f)) {
            Text("Canciones similares", Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(track.title, Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                color = OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val results = songs
            when {
                results == null -> CircularProgressIndicator(
                    Modifier.align(Alignment.CenterHorizontally).padding(16.dp).size(28.dp),
                )
                results.isEmpty() -> Text("No encontramos sugerencias para esta canción.",
                    Modifier.padding(20.dp), color = OnSurfaceVariant)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
                    items(results, key = { it.id }) { song ->
                        TrackListItem(track = song, onClick = { onPlay(song, results) })
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTab(label: String, onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge,
            color = if (enabled) Secondary else OnSurfaceVariant.copy(alpha = 0.40f))
    }
}
