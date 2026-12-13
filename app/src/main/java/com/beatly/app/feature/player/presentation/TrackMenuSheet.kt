package com.beatly.app.feature.player.presentation

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.data.download.TrackDownloadUi
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.Divider
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.AddToPlaylistSheet
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlySheet
import com.beatly.app.core.designsystem.component.DownloadTypeDialog
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.Track
import org.koin.androidx.compose.koinViewModel

private enum class MenuStep { OPTIONS, PLAYLIST, DOWNLOAD }

@Composable
fun TrackMenuSheet(
    track: Track,
    onDismiss: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onDownload: (Track, DownloadType) -> Unit,
    startInPlaylist: Boolean = false,
    viewModel: TrackMenuViewModel = koinViewModel(),
) {
    val likedIds by viewModel.likedIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    var step by remember(track.id, startInPlaylist) {
        mutableStateOf(if (startInPlaylist) MenuStep.PLAYLIST else MenuStep.OPTIONS)
    }
    val context = LocalContext.current
    val liked = track.id in likedIds
    val download = downloads[track.id] ?: TrackDownloadUi.None

    fun run(action: () -> Unit) {
        action()
        onDismiss()
    }

    when (step) {
        MenuStep.OPTIONS -> BeatlySheet("Opciones de canción", Icons.Filled.MoreHoriz, onDismiss) {
            Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArtworkImage(track.artworkUrl, track.title, Modifier.size(52.dp), cornerRadius = 4.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(track.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = Color.White)
                        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Divider)
                MenuOption(Icons.Filled.Radio, "Iniciar radio") { run { viewModel.startRadio(track) } }
                MenuOption(Icons.AutoMirrored.Filled.PlaylistPlay, "Reproducir a continuación") {
                    run { viewModel.playNext(track) }
                }
                MenuOption(Icons.AutoMirrored.Filled.QueueMusic, "Añadir a la cola") {
                    run { viewModel.addToQueue(track) }
                }
                MenuOption(
                    if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    if (liked) "Quitar de Me gusta" else "Me gusta",
                ) { viewModel.toggleLike(track) }
                MenuOption(Icons.AutoMirrored.Filled.PlaylistAdd, "Añadir a playlist") { step = MenuStep.PLAYLIST }
                when (download) {
                    is TrackDownloadUi.Downloading -> MenuOption(Icons.Filled.Close, "${download.label} · Cancelar") {
                        run { viewModel.cancelDownload(track.id) }
                    }
                    TrackDownloadUi.Downloaded -> {
                        MenuOption(Icons.Filled.Download, "Exportar MP3") {
                            run { onDownload(track, DownloadType.LOCAL) }
                        }
                        MenuOption(Icons.Filled.DownloadDone, "Eliminar descarga") {
                            run { viewModel.removeDownload(track.id) }
                        }
                    }
                    else -> MenuOption(Icons.Filled.Download, "Descargar") { step = MenuStep.DOWNLOAD }
                }
                track.artistId?.let { id ->
                    MenuOption(Icons.Filled.Person, "Ir al artista") { run { onOpenArtist(id) } }
                }
                track.albumId?.let { id ->
                    MenuOption(Icons.Filled.Album, "Ir al álbum") { run { onOpenAlbum(id) } }
                }
                MenuOption(Icons.Filled.Share, "Compartir") {
                    run {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}")
                        }
                        context.startActivity(Intent.createChooser(share, "Compartir canción"))
                    }
                }
                Spacer(Modifier.height(Dimens.SpaceSm))
            }
        }

        MenuStep.PLAYLIST -> AddToPlaylistSheet(
            track = track,
            playlists = playlists,
            onDismiss = onDismiss,
            onSelect = { id -> run { viewModel.addToPlaylist(id, track) } },
            onCreate = { name -> run { viewModel.createPlaylistAndAdd(name, track) } },
        )

        MenuStep.DOWNLOAD -> DownloadTypeDialog(track.title, onDismiss) { type ->
            run { onDownload(track, type) }
        }
    }
}

@Composable
private fun MenuOption(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = Dimens.SpaceLg, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Color.White,
            modifier = Modifier.padding(start = Dimens.SpaceLg))
    }
}
