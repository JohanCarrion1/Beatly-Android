package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.beatly.app.core.common.formatDurationMs
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.player.SleepTimerState

@Composable
internal fun SleepTimerDialog(
    timer: SleepTimerState,
    hasTrack: Boolean,
    onSelectMinutes: (Int) -> Unit,
    onEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Temporizador de apagado") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                val status = when (timer) {
                    SleepTimerState.Off -> "Pausa la reproducción automáticamente."
                    SleepTimerState.EndOfTrack -> "La reproducción se pausará al terminar la canción."
                    is SleepTimerState.Countdown ->
                        "Tiempo restante ${formatDurationMs(timer.secondsRemaining * 1_000L)}"
                }
                Text(status, modifier = Modifier.padding(bottom = Dimens.SpaceSm))
                if (hasTrack) {
                    listOf(5, 15, 30, 45, 60).forEach { minutes ->
                        ListItem(
                            headlineContent = { Text("$minutes min") },
                            modifier = Modifier.fillMaxWidth().clickable { onSelectMinutes(minutes) },
                        )
                    }
                    ListItem(
                        headlineContent = { Text("Al terminar la canción") },
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onEndOfTrack),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        dismissButton = {
            if (timer != SleepTimerState.Off) {
                TextButton(onClick = onCancel) { Text("Desactivar") }
            }
        },
    )
}
