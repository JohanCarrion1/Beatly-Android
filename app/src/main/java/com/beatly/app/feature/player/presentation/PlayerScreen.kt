package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    var showLyrics by remember(state.mediaId) { mutableStateOf(false) }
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
    val blueBackground = lerp(Background, Primary, 0.19f)
    val playerTop = coverTint?.let { lerp(blueBackground, it, 0.05f) } ?: blueBackground
    val openMenu = LocalTrackMenu.current
    // While dragging, the bar follows the finger and seeks once on release.
    var dragged by remember(state.mediaId) { mutableStateOf<Float?>(null) }
    val played = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .background(Brush.verticalGradient(0f to playerTop, 0.68f to Background))
            .windowInsetsPadding(WindowInsets.safeDrawing),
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

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val artworkSize = minOf((maxWidth - 48.dp).coerceAtLeast(0.dp), maxHeight * 0.62f, 400.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Small screens scroll instead of squeezing the controls.
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ArtworkImage(state.artworkUrl, state.title, Modifier.size(artworkSize), cornerRadius = 8.dp)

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
                            "${(downloadState.progress * 100).toInt()} %", onCancelDownload, icon = Icons.Filled.Close)
                        TrackDownloadUi.Downloaded -> PillButton(
                            "Descargada", { state.currentTrack?.let(openMenu) }, icon = Icons.Filled.DownloadDone,
                        )
                        else -> PillButton("Descargar", { showDownloadDialog = true }, icon = Icons.Filled.Download)
                    }
                    PillButton("Radio", onStartRadio, icon = Icons.Filled.Radio)
                    PillButton("Compartir", {
                        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, "${state.title.orEmpty()} — ${state.artist.orEmpty()}")
                        }
                        context.startActivity(android.content.Intent.createChooser(share, "Compartir canción"))
                    }, icon = Icons.Filled.Share)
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
                        thumb = { Box(Modifier.size(12.dp).background(Primary, CircleShape)) },
                        track = { slider ->
                            Box(Modifier.fillMaxWidth().height(3.dp).background(OnSurfaceVariant.copy(alpha = 0.28f))) {
                                Box(Modifier.fillMaxWidth(slider.value.coerceIn(0f, 1f)).height(3.dp).background(Primary))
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
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onShuffleToggle) { Icon(Icons.Filled.Shuffle, "Aleatorio", tint = if (state.shuffleEnabled) Primary else Color.White) }
                    IconButton(onClick = onPrevious, enabled = state.hasPrevious) { Icon(Icons.Filled.SkipPrevious, "Anterior", Modifier.size(36.dp)) }
                    FilledIconButton(
                        onClick = onPlayPause,
                        enabled = state.hasCurrent,
                        modifier = Modifier.size(70.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = Primary, contentColor = OnPrimary),
                    ) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(Modifier.size(26.dp), color = OnPrimary, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                if (state.isPlaying) "Pausar" else "Reproducir",
                                Modifier.size(36.dp),
                            )
                        }
                    }
                    IconButton(onClick = onNext, enabled = state.hasNext) { Icon(Icons.Filled.SkipNext, "Siguiente", Modifier.size(36.dp)) }
                    IconButton(onClick = onRepeatToggle) { Icon(if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        "Repetir", tint = if (state.repeatMode == RepeatMode.OFF) Color.White else Primary) }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            PlayerTab("A continuación", onQueueClick, state.queue.isNotEmpty(), Modifier.weight(1f))
            PlayerTab("Letra", { showLyrics = true }, state.hasCurrent, Modifier.weight(1f))
        }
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

@Composable
private fun PlayerTab(label: String, onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge,
            color = if (enabled) Secondary else OnSurfaceVariant.copy(alpha = 0.40f))
    }
}
