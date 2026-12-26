package com.beatly.app.feature.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.component.BeatlyTextField
import com.beatly.app.core.domain.model.TrackSource

private val configurableSources = listOf(
    TrackSource.AUDIUS, TrackSource.INVIDIOUS, TrackSource.DEEZER, TrackSource.ARCHIVE,
    TrackSource.JAMENDO, TrackSource.CCMIXTER, TrackSource.PIXABAY, TrackSource.UPPBEAT, TrackSource.BANDCAMP,
)

@Composable
internal fun SettingsSources(viewModel: SettingsViewModel) {
    val enabledSources by viewModel.enabledSources.collectAsStateWithLifecycle()
    val instances by viewModel.invidiousInstances.collectAsStateWithLifecycle()
    val jamendoClientId by viewModel.jamendoClientId.collectAsStateWithLifecycle()

    Text(
        "Los catálogos aportan resultados de búsqueda, metadatos y opciones de reproducción.",
        modifier = Modifier.padding(horizontal = 5.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SettingsPanel {
        configurableSources.forEachIndexed { index, source ->
            if (index > 0) SettingsDivider()
            SettingsToggle(
                title = source.displayName,
                subtitle = sourceDescription(source),
                checked = source in enabledSources,
                onToggle = { viewModel.setSourceEnabled(source, it) },
            ) {
                val color = Color(source.badgeColor)
                Box(
                    Modifier.size(38.dp).background(color.copy(alpha = 0.20f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        source.badge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            when (source) {
                TrackSource.INVIDIOUS -> BeatlyTextField(
                    value = instances,
                    onValueChange = viewModel::setInvidiousInstances,
                    label = "Instancias Invidious, separadas por coma",
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                )

                TrackSource.JAMENDO -> BeatlyTextField(
                    value = jamendoClientId,
                    onValueChange = viewModel::setJamendoClientId,
                    label = "Jamendo Client ID (opcional)",
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                )

                else -> Unit
            }
        }
    }
}

private fun sourceDescription(source: TrackSource): String = when (source) {
    TrackSource.INVIDIOUS -> "Resultados y reproducción de YouTube"
    TrackSource.DEEZER -> "Metadatos y portadas"
    TrackSource.JAMENDO -> "Identificador de cliente opcional"
    TrackSource.BANDCAMP -> "Disponibilidad según el catálogo"
    else -> "Catálogo de música"
}
