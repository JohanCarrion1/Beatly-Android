package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Error
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant

@Composable
fun TrackDownloadButton(
    state: TrackDownloadUi,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (state) {
        is TrackDownloadUi.Downloading -> IconButton(
            onClick = onCancel,
            modifier = modifier,
        ) {
            Box(Modifier.semantics { contentDescription = state.label }) {
                val percent = state.percent
                if (percent == null) {
                    CircularProgressIndicator(Modifier.size(Dimens.IconMd), color = Primary, strokeWidth = 2.dp)
                } else {
                    CircularProgressIndicator(
                        progress = { percent / 100f },
                        modifier = Modifier.size(Dimens.IconMd),
                        color = Primary,
                        trackColor = SurfaceVariant,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }

        TrackDownloadUi.Downloaded -> IconButton(
            onClick = onRemove,
            modifier = modifier,
        ) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Eliminar descarga",
                tint = Primary,
            )
        }

        is TrackDownloadUi.Failed -> IconButton(
            onClick = onDownload,
            modifier = modifier,
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = "Reintentar descarga",
                tint = Error,
            )
        }

        TrackDownloadUi.None -> IconButton(
            onClick = onDownload,
            modifier = modifier,
        ) {
            Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = "Descargar",
                tint = OnSurfaceVariant,
            )
        }
    }
}
