package com.beatly.app.feature.search.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Surface
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.FollowButton
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.VerifiedBadge
import com.beatly.app.core.domain.model.Album
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.model.CatalogPlaylist
import com.beatly.app.core.domain.model.formatFans

private val CARD_WIDTH = 150.dp

/** Top result of an artist search: photo, name, followers and "Reproducir" / "Aleatorio". */
@Composable
fun ArtistHeroCard(
    artist: Artist,
    onArtistClick: () -> Unit,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm)
            .clip(RoundedCornerShape(12.dp))
            .background(Surface)
            .clickable(onClick = onArtistClick)
            .padding(Dimens.SpaceMd),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArtworkImage(
                url = artist.pictureUrl,
                contentDescription = artist.name,
                modifier = Modifier.size(72.dp),
                cornerRadius = 36.dp,
                iconSize = Dimens.IconLg,
                seed = artist.name,
            )
            Spacer(Modifier.width(Dimens.SpaceMd))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (artist.verified) {
                        Spacer(Modifier.width(Dimens.SpaceXs))
                        VerifiedBadge()
                    }
                }
                Text(
                    text = if (artist.fanCount > 0L) "Artista • ${formatFans(artist.fanCount)}" else "Artista",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(Dimens.SpaceMd))
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm)) {
            PillButton("Reproducir", onPlay, Modifier.weight(1f), Icons.Filled.PlayArrow, filled = true)
            PillButton("Aleatorio", onShuffle, Modifier.weight(1f), Icons.Filled.Shuffle, outlined = true)
        }
    }
}

@Composable
fun ArtistSection(
    title: String,
    artists: List<Artist>,
    onArtistClick: (Artist) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(artists, key = { it.id }) { artist ->
                ArtistCard(artist = artist, onClick = { onArtistClick(artist) })
            }
        }
    }
}

@Composable
fun ArtistCard(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showFollow: Boolean = true,
) {
    var following by remember(artist.id) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtworkImage(
            url = artist.pictureUrl,
            contentDescription = artist.name,
            modifier = Modifier.size(CARD_WIDTH),
            cornerRadius = CARD_WIDTH / 2,
            iconSize = Dimens.IconLg,
            seed = artist.name,
        )
        Spacer(Modifier.height(Dimens.SpaceSm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (artist.verified) {
                Spacer(Modifier.width(Dimens.SpaceXs))
                VerifiedBadge()
            }
        }
        Text(
            text = "Artista",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurfaceVariant,
            maxLines = 1,
        )
        if (showFollow) {
            Spacer(Modifier.height(Dimens.SpaceSm))
            FollowButton(following = following, onToggle = { following = !following })
        }
    }
}

@Composable
fun AlbumSection(
    title: String,
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (albums.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(album = album, onClick = { onAlbumClick(album) })
            }
        }
    }
}

@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
    ) {
        ArtworkImage(
            url = album.coverUrl,
            contentDescription = album.title,
            modifier = Modifier.size(CARD_WIDTH),
            cornerRadius = 6.dp,
            iconSize = Dimens.IconLg,
            seed = album.title,
        )
        Spacer(Modifier.height(Dimens.SpaceSm))
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        album.artistName?.takeIf { it.isNotBlank() }?.let { artist ->
            Text(
                text = artist,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PlaylistSection(
    title: String,
    playlists: List<CatalogPlaylist>,
    onPlaylistClick: (CatalogPlaylist) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (playlists.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(playlists, key = { it.id }) { playlist ->
                PlaylistCard(playlist = playlist, onClick = { onPlaylistClick(playlist) })
            }
        }
    }
}

@Composable
fun PlaylistCard(
    playlist: CatalogPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(onClick = onClick),
    ) {
        ArtworkImage(
            url = playlist.coverUrl,
            contentDescription = playlist.title,
            modifier = Modifier.size(CARD_WIDTH),
            cornerRadius = 6.dp,
            iconSize = Dimens.IconLg,
            seed = playlist.title,
        )
        Spacer(Modifier.height(Dimens.SpaceSm))
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = playlist.ownerName?.takeIf { it.isNotBlank() } ?: "Playlist",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
