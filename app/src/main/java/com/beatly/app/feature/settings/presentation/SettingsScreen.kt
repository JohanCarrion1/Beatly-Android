package com.beatly.app.feature.settings.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.beatly.app.R
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Divider
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.component.BeatlyTextField
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.domain.model.AudioQuality
import com.beatly.app.core.domain.model.AutomaticDownload
import com.beatly.app.core.domain.model.TrackSource
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val email by viewModel.email.collectAsStateWithLifecycle()
    val downloadCount by viewModel.downloadCount.collectAsStateWithLifecycle()
    val enabledSources by viewModel.enabledSources.collectAsStateWithLifecycle()
    val invidiousInstances by viewModel.invidiousInstances.collectAsStateWithLifecycle()
    val jamendoClientId by viewModel.jamendoClientId.collectAsStateWithLifecycle()
    val autoplay by viewModel.autoplay.collectAsStateWithLifecycle()
    val automaticDownload by viewModel.automaticDownload.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val requestMusicStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setAutomaticDownload(AutomaticDownload.LOCAL)
    }
    val downloadQuality by viewModel.downloadQuality.collectAsStateWithLifecycle()

    val sources = remember {
        listOf(
            TrackSource.AUDIUS,
            TrackSource.INVIDIOUS,
            TrackSource.DEEZER,
            TrackSource.ARCHIVE,
            TrackSource.JAMENDO,
            TrackSource.CCMIXTER,
            TrackSource.PIXABAY,
            TrackSource.UPPBEAT,
            TrackSource.BANDCAMP,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        BeatlyTopBar(
            title = "Ajustes",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = onBack,
        )

        SectionHeader(
            title = "Cuenta",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        Text(
            text = email ?: "Sesión activa",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd),
        )
        TextButton(
            onClick = viewModel::logOut,
            modifier = Modifier.padding(horizontal = Dimens.SpaceSm),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                tint = Primary,
            )
            Text(text = "Cerrar sesión", color = Primary)
        }

        SettingsDivider()

        SectionHeader(
            title = "Almacenamiento",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        Text(
            text = "$downloadCount canciones descargadas",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd),
        )
        TextButton(
            onClick = viewModel::clearDownloads,
            enabled = downloadCount > 0,
            modifier = Modifier.padding(horizontal = Dimens.SpaceSm),
        ) {
            Icon(
                imageVector = Icons.Filled.DeleteSweep,
                contentDescription = null,
                tint = if (downloadCount > 0) Primary else OnSurfaceVariant,
            )
            Text(
                text = "Borrar todas las descargas",
                color = if (downloadCount > 0) Primary else OnSurfaceVariant,
            )
        }

        Column(modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm)) {
            Text("Descarga automática al escuchar", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Guarda las canciones cuando el audio completo está en caché.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            AutomaticDownload.entries.forEach { mode ->
                FilterChip(
                    selected = automaticDownload == mode,
                    onClick = {
                        if (mode == AutomaticDownload.LOCAL && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
                        ) {
                            requestMusicStorage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        } else {
                            viewModel.setAutomaticDownload(mode)
                        }
                    },
                    label = { Text(mode.label) },
                )
            }
            Spacer(Modifier.height(Dimens.SpaceSm))
            Text("Calidad al descargar de YouTube", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Automática ahorra datos en conexiones medidas. La app reutiliza audio completo si ya está en caché.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            AudioQuality.entries.forEach { quality ->
                FilterChip(
                    selected = downloadQuality == quality,
                    onClick = { viewModel.setDownloadQuality(quality) },
                    label = { Text(quality.label) },
                )
            }
        }
        SettingsDivider()

        SectionHeader(
            title = "Reproducción",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reproducción automática",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Recomienda música del mismo género según lo que escuchas",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
            Switch(checked = autoplay, onCheckedChange = viewModel::setAutoplay)
        }

        SettingsDivider()

        SectionHeader(
            title = "Fuentes de música",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        Text(
            text = "Activa o desactiva fuentes y configura tus claves. Los cambios se aplican al instante.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
        )

        sources.forEach { source ->
            SourceToggleRow(
                source = source,
                enabled = source in enabledSources,
                status = sourceStatus(source, jamendoClientId),
                onToggle = { viewModel.setSourceEnabled(source, it) },
            )

            when (source) {
                TrackSource.INVIDIOUS -> BeatlyTextField(
                    value = invidiousInstances,
                    onValueChange = viewModel::setInvidiousInstances,
                    label = "Instancias Invidious (separadas por coma)",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
                )

                TrackSource.JAMENDO -> BeatlyTextField(
                    value = jamendoClientId,
                    onValueChange = viewModel::setJamendoClientId,
                    label = "Jamendo Client ID (opcional)",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceXs),
                )

                else -> Unit
            }
        }

        SettingsDivider()

        SectionHeader(
            title = "Acerca de",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        InfoRow(label = "Aplicación", value = stringResource(R.string.app_name))
        InfoRow(label = "Versión", value = viewModel.appVersion)

        Spacer(Modifier.height(Dimens.SpaceXl))
    }
}

private fun sourceStatus(source: TrackSource, jamendoKey: String): String = when (source) {
    TrackSource.AUDIUS -> "Sin clave · audio completo"
    TrackSource.INVIDIOUS -> "Sin clave · audio completo · fallback de instancias"
    TrackSource.DEEZER -> "Sin clave · solo metadata y portadas"
    TrackSource.ARCHIVE -> "Sin clave · audio completo (archive.org)"
    TrackSource.JAMENDO -> if (jamendoKey.isBlank()) "Sin clave (opcional)" else "Configurada"
    TrackSource.CCMIXTER -> "Sin clave · audio completo"
    TrackSource.PIXABAY -> "Sin clave · audio completo"
    TrackSource.UPPBEAT -> "Sin clave · audio completo"
    TrackSource.BANDCAMP -> "Bloqueado por Cloudflare"
    TrackSource.JIOSAAVN -> "Sin clave · audio completo (resolución automática)"
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = Dimens.SpaceSm),
        color = Divider,
    )
}

@Composable
private fun SourceToggleRow(
    source: TrackSource,
    enabled: Boolean,
    status: String,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(Dimens.ArtworkBadge)
                    .clip(CircleShape)
                    .background(Color(source.badgeColor)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = source.badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(Dimens.SpaceSm))
            Column {
                Text(
                    text = source.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = OnSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
