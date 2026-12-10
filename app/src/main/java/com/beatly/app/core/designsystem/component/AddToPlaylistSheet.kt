package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Mint
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.domain.model.Playlist
import com.beatly.app.core.domain.model.Track

@Composable
fun AddToPlaylistSheet(
    track: Track,
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
    onCreate: (String) -> Unit,
) {
    var creating by rememberSaveable(track.id) { mutableStateOf(false) }
    BeatlySheet(
        title = if (creating) "Nueva playlist" else "Añadir a playlist",
        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
        onDismiss = onDismiss,
        accent = if (creating) Primary else Secondary,
        onBack = if (creating) ({ creating = false }) else null,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkImage(track.artworkUrl, track.title, Modifier.size(48.dp), cornerRadius = 12.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (creating) {
            PlaylistNameForm(onConfirm = onCreate)
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 330.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "create") {
                    PlaylistChoice("Nueva playlist", Primary, isCreate = true) { creating = true }
                }
                items(playlists, key = { it.id }) { playlist ->
                    val accents = listOf(Secondary, Mint, Color(0xFFFFB5D9))
                    val accent = accents[Math.floorMod(playlist.name.hashCode(), accents.size)]
                    PlaylistChoice(playlist.name, accent, isCreate = false) { onSelect(playlist.id) }
                }
            }
        }
    }
}

@Composable
private fun PlaylistChoice(text: String, accent: Color, isCreate: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = if (isCreate) accent.copy(alpha = 0.13f) else SurfaceVariant,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(accent, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (isCreate) Icons.Filled.Add else Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null, tint = Background)
            }
            Text(
                text, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleMedium,
                color = if (isCreate) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
                tint = accent, modifier = Modifier.size(18.dp))
        }
    }
}
