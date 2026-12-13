package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.vector.ImageVector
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
    info: PlayerInfo = PlayerInfo(),
    onOpenArtist: (String) -> Unit = {},
    onOpenAlbum: (String) -> Unit = {},
    onPlayMore: (Track, List<Track>, String) -> Unit = { _, _, _ -> },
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .background(Brush.verticalGradient(0f to playerTop, 0.68f to Background))
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
    val pageHeight = maxHeight
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Primera pantalla: justo lo que cabe, como Spotify. Lo demás aparece al hacer scroll.
      Column(Modifier.fillMaxWidth().height(pageHeight), horizontalAlignment = Alignment.CenterHorizontally) {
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

        Column(
            modifier = Modifier.weight(1f).playerContentWidth().padding(top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                ArtworkImage(
                    state.artworkUrl, state.title,
                    Modifier.aspectRatio(1f), cornerRadius = 8.dp,
                )
            }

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
                    IconButton(onClick = onToggleLike, enabled = state.hasCurrent) {
                        Icon(
                            if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            if (isLiked) "Quitar de Me gusta" else "Me gusta",
                            tint = if (isLiked) Primary else OnBackground,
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
            }

            Column {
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
                } else if (state.isRecovering) {
                    Text("Buscando otra fuente de audio…", color = OnSurfaceVariant,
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
            val retryDownload = downloadState is TrackDownloadUi.Failed
            val isDownloaded = downloadState == TrackDownloadUi.Downloaded
            val downloading = downloadState as? TrackDownloadUi.Downloading
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PlayerAction(
                    if (isDownloaded) "Guardada" else if (retryDownload) "Reintentar" else "Descargar",
                    if (isDownloaded) Icons.Filled.DownloadDone else if (retryDownload) Icons.Filled.Refresh else Icons.Filled.Download,
                    Modifier.weight(1f),
                    enabled = state.hasCurrent && downloading == null,
                ) {
                    if (isDownloaded) state.currentTrack?.let(openMenu) else showDownloadDialog = true
                }
                PlayerAction("Radio", Icons.Filled.Radio, Modifier.weight(1f), state.hasCurrent, onStartRadio)
                PlayerAction("${state.playbackSpeed.speedLabel()} ×", Icons.Filled.Speed, Modifier.weight(1f), state.hasCurrent) {
                    showSpeed = true
                }
                PlayerAction("Compartir", Icons.Filled.Share, Modifier.weight(1f), state.hasCurrent) {
                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(android.content.Intent.EXTRA_TEXT, "${state.title.orEmpty()} — ${state.artist.orEmpty()}")
                    }
                    context.startActivity(android.content.Intent.createChooser(share, "Compartir canción"))
                }
            }

            if (downloading != null) {
                DownloadProgressRow(downloading, onCancelDownload)
            }
            (downloadState as? TrackDownloadUi.Failed)?.message?.let { message ->
                Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(Modifier.fillMaxWidth()) {
                PlayerTab("Cola", onQueueClick, state.queue.isNotEmpty(), Modifier.weight(1f))
                PlayerTab("Letra", { showLyrics = true }, state.hasCurrent, Modifier.weight(1f))
                PlayerTab("Similares", { showRelated = true }, state.currentTrack != null, Modifier.weight(1f))
            }

        }
      }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp)) {
            val preview = lyrics?.lines?.let { all ->
                val from = if (active >= 0) active else 0
                all.drop(from).take(3).map { it.text }.filter { it.isNotBlank() }
            }.orEmpty()
            PlayerInfoSection(
                state = state,
                info = info,
                lyricPreview = preview,
                onOpenLyrics = { showLyrics = true },
                onOpenQueue = onQueueClick,
                onOpenArtist = onOpenArtist,
                onOpenAlbum = onOpenAlbum,
                onShowSimilar = { showRelated = true },
                onPlayMore = onPlayMore,
            )
        }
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

private fun Modifier.playerContentWidth() = padding(horizontal = 16.dp).widthIn(max = 420.dp).fillMaxWidth()

private fun Float.speedLabel(): String =
    toString().removeSuffix(".0").replace('.', ',')

@Composable
private fun PlayerAction(
    label: String,
    icon: ImageVector,
    modifier: Modifier,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.heightIn(min = 56.dp).padding(horizontal = 3.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (enabled) Secondary else OnSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DownloadProgressRow(state: TrackDownloadUi.Downloading, onCancel: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(SurfaceVariant, RoundedCornerShape(14.dp)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(state.label, style = MaterialTheme.typography.labelMedium)
            val percent = state.percent
            if (percent == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Primary)
            } else {
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth(), color = Primary)
            }
        }
        IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancelar descarga") }
    }
}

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
