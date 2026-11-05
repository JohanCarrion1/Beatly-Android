package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track

@Composable
fun TrackActions(
    track: Track,
    isLiked: Boolean,
    downloadState: TrackDownloadUi,
    onToggleLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: (DownloadType) -> Unit,
    onCancelDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDownloadDialog by remember { mutableStateOf(false) }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        TrackLikeButton(isLiked = isLiked, onToggle = onToggleLike)
        IconButton(onClick = onAddToPlaylist) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.PlaylistAdd,
                contentDescription = "Añadir a playlist",
                tint = OnSurfaceVariant,
            )
        }
        TrackDownloadButton(
            state = downloadState,
            onDownload = { showDownloadDialog = true },
            onCancel = onCancelDownload,
            onRemove = onRemoveDownload,
        )
    }

    if (showDownloadDialog) {
        DownloadTypeDialog(
            title = track.title,
            onDismiss = { showDownloadDialog = false },
            onSelect = { type ->
                showDownloadDialog = false
                onDownload(type)
            },
        )
    }
}
