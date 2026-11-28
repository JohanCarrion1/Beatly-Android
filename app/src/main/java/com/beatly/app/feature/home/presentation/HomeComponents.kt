package com.beatly.app.feature.home.presentation

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.LocalTrackMenu
import com.beatly.app.core.designsystem.component.MoodTile
import com.beatly.app.core.designsystem.component.PillButton
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track

private val QUICK_ROW_HEIGHT = 64.dp
private const val QUICK_ROWS = 4
private val CARD_SIZE = 160.dp

/** Swipeable pages of four song rows, with the next page peeking in from the side. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickPicksSection(
    title: String,
    tracks: List<Track>,
    onTrackClick: (Track) -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    overline: String? = null,
) {
    if (tracks.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            overline = overline,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        ) {
            PillButton("Reproducir todo", onPlayAll, outlined = true)
        }
        val rows = minOf(QUICK_ROWS, tracks.size)
        val gridState = rememberLazyGridState()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columnWidth = maxWidth * 0.88f
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                state = gridState,
                flingBehavior = rememberSnapFlingBehavior(gridState, SnapPosition.Start),
                modifier = Modifier.fillMaxWidth().height(QUICK_ROW_HEIGHT * rows),
                contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                items(tracks, key = { it.id }) { track ->
                    TrackListItem(
                        track = track,
                        onClick = { onTrackClick(track) },
                        modifier = Modifier.width(columnWidth),
                        horizontalPadding = 0.dp,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackCard(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openMenu = LocalTrackMenu.current
    Column(
        modifier = modifier
            .width(CARD_SIZE)
            .combinedClickable(onClick = onClick, onLongClick = { openMenu(track) }),
    ) {
        ArtworkImage(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.size(CARD_SIZE),
            cornerRadius = 6.dp,
        )
        Spacer(Modifier.height(Dimens.SpaceSm))
        Text(
            text = track.title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (track.artist.isNotBlank()) {
            Text(
                text = track.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HomeTracksSection(
    title: String,
    tracks: List<Track>,
    onTrackClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tracks.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(tracks, key = { it.id }) { track ->
                TrackCard(track = track, onClick = { onTrackClick(track) })
            }
        }
    }
}

/** A square entry to part of the library: liked songs, downloads or a playlist. */
data class LibraryEntry(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val colors: List<Color>,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryShelf(entries: List<LibraryEntry>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        SectionHeader(
            title = "De tu biblioteca",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(entries) { entry ->
                Column(
                    Modifier.width(CARD_SIZE).combinedClickable(onClick = entry.onClick),
                ) {
                    Box(
                        Modifier.size(CARD_SIZE).clip(RoundedCornerShape(6.dp))
                            .background(Brush.linearGradient(entry.colors)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(entry.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp))
                    }
                    Spacer(Modifier.height(Dimens.SpaceSm))
                    Text(entry.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(entry.subtitle, style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant,
                        maxLines = 1)
                }
            }
        }
    }
}

/** Moods and genres as a sideways grid of tiles. */
@Composable
fun GenreShelf(genres: List<String>, onClick: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        SectionHeader(
            title = "Estados de ánimo y géneros",
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyHorizontalGrid(
            rows = GridCells.Fixed(3),
            modifier = Modifier.fillMaxWidth().height(160.dp),
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            verticalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
        ) {
            items(genres) { genre ->
                MoodTile(genre, { onClick(genre) }, Modifier.width(168.dp))
            }
        }
    }
}
