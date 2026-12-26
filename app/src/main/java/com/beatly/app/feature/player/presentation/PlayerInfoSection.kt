package com.beatly.app.feature.player.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.*
import com.beatly.app.core.designsystem.component.ArtistPortrait
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track
import com.beatly.app.core.player.PlayerUiState
import java.util.Locale

/** Tarjeta con título de sección, como las que aparecen al hacer scroll en Spotify. */
@Composable
private fun InfoCard(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (action != null) TextButton(onClick = onAction) { Text(action, color = Secondary) }
            }
            content()
        }
    }
}

@Composable
fun PlayerInfoSection(
    state: PlayerUiState,
    info: PlayerInfo,
    lyricPreview: List<String>,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onShowSimilar: () -> Unit,
    onPlayMore: (Track, List<Track>, String) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (lyricPreview.isNotEmpty()) {
            InfoCard("Letra", action = "Ver completa", onAction = onOpenLyrics) {
                lyricPreview.forEach {
                    Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val next = state.queue.getOrNull(state.currentIndex + 1)
        if (next != null) {
            InfoCard("A continuación", action = "Abrir cola", onAction = onOpenQueue) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ArtworkImage(next.artworkUrl, next.title, Modifier.size(48.dp), cornerRadius = 6.dp)
                    Column(Modifier.weight(1f)) {
                        Text(next.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(next.artist.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, color = OnSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        val artist = info.artist
        if (artist != null) {
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                Column {
                    Box(Modifier.fillMaxWidth().aspectRatio(1.6f)) {
                        ArtistPortrait(artist, Modifier.fillMaxSize(), cornerRadius = 0.dp)
                        Text("Acerca del artista", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
                    }
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(artist.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        if (artist.fanCount > 0) {
                            Text("${formatCount(artist.fanCount)} fans en Deezer", color = OnSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        info.bio?.let {
                            var expanded by remember(artist.id) { mutableStateOf(false) }
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = OnBackground,
                                maxLines = if (expanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (expanded) "Ver menos" else "Ver más", color = Secondary)
                            }
                        }
                        OutlinedButton(onClick = { onOpenArtist(artist.id) }) { Text("Ver artista") }
                    }
                }
            }
        } else if (info.loading) {
            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), color = Primary, strokeWidth = 2.dp)
            }
        }

        val track = state.currentTrack
        if (track != null) {
            InfoCard("Créditos") {
                CreditRow("Título", track.title)
                CreditRow("Artista", track.artist)
                (info.album?.title ?: track.album)?.let { CreditRow("Álbum", it) }
                info.album?.releaseDate?.takeIf { it.isNotBlank() }?.let { CreditRow("Lanzamiento", it) }
                track.durationSeconds?.let { CreditRow("Duración", com.beatly.app.core.common.formatDuration(it)) }
                val albumId = track.albumId
                if (albumId != null) {
                    TextButton(onClick = { onOpenAlbum(albumId) }, contentPadding = PaddingValues(0.dp)) {
                        Text("Ver álbum", color = Secondary)
                    }
                }
            }
        }

        if (info.moreFromArtist.isNotEmpty() && artist != null) {
            InfoCard("Más de ${artist.name}") {
                info.moreFromArtist.forEach { song ->
                    Box(Modifier.clip(RoundedCornerShape(8.dp))) {
                        TrackListItem(song, onClick = { onPlayMore(song, info.moreFromArtist, artist.name) }, horizontalPadding = 0.dp)
                    }
                }
            }
        }

        if (track != null) {
            Surface(onClick = onShowSimilar, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Canciones similares", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Ver", color = Secondary)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun CreditRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.width(96.dp), color = OnSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

internal fun formatCount(n: Long): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1f M", n / 1_000_000.0).replace(".0 ", " ")
    n >= 1_000 -> String.format(Locale.US, "%.1f K", n / 1_000.0).replace(".0 ", " ")
    else -> n.toString()
}
