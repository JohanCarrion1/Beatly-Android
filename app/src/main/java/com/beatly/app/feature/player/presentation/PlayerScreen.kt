package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.beatly.app.core.common.LyricsClient
import com.beatly.app.core.common.formatDurationMs
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnPrimary
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.DownloadTypeDialog
import com.beatly.app.core.designsystem.component.TrackDownloadButton
import com.beatly.app.core.designsystem.component.TrackLikeButton
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.player.PlayerUiState
import com.beatly.app.core.player.RepeatMode
import com.beatly.app.core.player.SleepTimerState
import kotlinx.coroutines.launch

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
    onRemoveDownload: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val dominant = rememberDominantColor(state.artworkUrl)
    val scope = rememberCoroutineScope()
    var showLyrics by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    var lyrics by remember { mutableStateOf<String?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf((dominant ?: SurfaceVariant).copy(alpha = 0.55f), Background),
                ),
            ),
    ) {
        BeatlyTopBar(
            // Como YouTube Music: la pantalla de reproducción no lleva título, solo la flecha
            // de volver; el botón de repetir vive arriba y la cola pasa a los controles.
            title = "",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
            actions = {
                IconButton(
                    onClick = { showSleepTimer = true },
                    enabled = state.hasCurrent || sleepTimer != SleepTimerState.Off,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Bedtime,
                        contentDescription = "Temporizador de apagado",
                        tint = if (sleepTimer != SleepTimerState.Off) Primary else OnSurfaceVariant,
                    )
                }
                IconButton(onClick = onRepeatToggle) {
                    Icon(
                        imageVector = if (state.repeatMode == RepeatMode.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        contentDescription = "Repetir",
                        tint = if (state.repeatMode != RepeatMode.OFF) Primary else OnSurfaceVariant,
                    )
                }
            },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Dimens.SpaceLg)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ArtworkImage(
                url = state.artworkUrl,
                contentDescription = state.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = Dimens.RadiusLg,
                iconSize = Dimens.IconLg,
            )

            Spacer(Modifier.height(Dimens.SpaceXl))

            Text(
                text = state.title ?: "Sin reproducción",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Dimens.SpaceXs))
            Text(
                text = state.artist.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(Dimens.SpaceSm))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                TrackLikeButton(isLiked = isLiked, onToggle = onToggleLike)
                TrackDownloadButton(
                    state = downloadState,
                    onDownload = { showDownloadDialog = true },
                    onCancel = onCancelDownload,
                    onRemove = onRemoveDownload,
                )
                if (state.currentTrack != null) {
                    TextButton(onClick = {
                        showLyrics = true
                        lyrics = null
                        lyricsLoading = true
                        scope.launch {
                            val track = state.currentTrack
                            lyrics = track?.let { LyricsClient.fetch(it.artist, it.title) }
                            lyricsLoading = false
                        }
                    }) {
                        Text(text = "Letra", color = Primary)
                    }
                }
            }

            Spacer(Modifier.height(Dimens.SpaceMd))

            Slider(
                value = if (state.durationMs > 0L) {
                    (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                },
                onValueChange = onSeek,
                valueRange = 0f..1f,
                enabled = state.hasCurrent,
                colors = SliderDefaults.colors(
                    thumbColor = Primary,
                    activeTrackColor = Primary,
                    inactiveTrackColor = SurfaceVariant,
                ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatDurationMs(state.positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
                Text(
                    text = formatDurationMs(state.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
            }

            Spacer(Modifier.height(Dimens.SpaceMd))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onShuffleToggle) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = "Aleatorio",
                        tint = if (state.shuffleEnabled) Primary else OnSurfaceVariant,
                    )
                }
                IconButton(onClick = onPrevious) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = "Anterior",
                        modifier = Modifier.size(Dimens.IconLg),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(Dimens.PlayButtonSize),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Reproducir",
                        modifier = Modifier.size(Dimens.IconLg),
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Siguiente",
                        modifier = Modifier.size(Dimens.IconLg),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = onQueueClick, enabled = state.queue.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                        contentDescription = "Cola de reproducción",
                        modifier = Modifier.size(Dimens.IconLg),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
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

    if (showLyrics) {
        AlertDialog(
            onDismissRequest = { showLyrics = false },
            title = { Text(text = "Letra") },
            text = {
                if (lyricsLoading) {
                    CircularProgressIndicator(color = Primary)
                } else {
                    Text(
                        text = lyrics ?: "Letra no disponible.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLyrics = false }) {
                    Text(text = "Cerrar", color = Primary)
                }
            },
        )
    }

    if (showDownloadDialog) {
        DownloadTypeDialog(
            title = state.title ?: "",
            onDismiss = { showDownloadDialog = false },
            onSelect = { type ->
                showDownloadDialog = false
                onDownload(type)
            },
        )
    }
}
