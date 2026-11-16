package com.beatly.app.feature.search.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.CallMade
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.component.artworkPlaceholderPalette
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.domain.model.Track

private val SEARCH_CATEGORIES = listOf("Música", "Podcasts", "Audiolibros", "Eventos en vivo")

private val EXPLORE_PLAYLISTS = listOf(
    "Éxitos del momento",
    "Nuevos lanzamientos",
    "Top Latino",
    "Para entrenar",
    "Chill",
    "Éxitos pop",
)

private val EXPLORE_EPISODES = listOf(
    "Charlas",
    "Comedia",
    "Noticias",
    "Ciencia",
    "True Crime",
    "Historia",
)

/** Spotify-style "before you search" screen: colourful category grid + discovery rows. */
@Composable
fun SearchExplore(
    recentTracks: List<Track>,
    recentSearches: List<String>,
    onRecentTrackClick: (Track) -> Unit,
    onRecentQueryClick: (String) -> Unit,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
    ) {
        if (recentTracks.isNotEmpty()) {
            item { ExploreHeader("Escuchado recientemente") }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
                ) {
                    items(recentTracks.take(12), key = { it.id }) { track ->
                        RecentTrackCard(track = track, onClick = { onRecentTrackClick(track) })
                    }
                }
            }
        }

        if (recentSearches.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Búsquedas recientes",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = OnBackground,
                    )
                }
            }
            items(recentSearches.take(12)) { query ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRecentQueryClick(query) }
                        .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.History, contentDescription = null, tint = OnBackground)
                    Text(
                        text = query,
                        style = MaterialTheme.typography.bodyLarge,
                        color = OnBackground,
                        modifier = Modifier.weight(1f).padding(horizontal = Dimens.SpaceMd),
                    )
                    Icon(Icons.AutoMirrored.Outlined.CallMade, contentDescription = "Buscar otra vez", tint = OnBackground)
                }
            }
        }

        item { ExploreHeader("Explora todo") }

        item {
            Column(
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                SEARCH_CATEGORIES.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
                    ) {
                        row.forEach { label ->
                            CategoryCard(
                                label = label,
                                onClick = { onCategoryClick(label) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(96.dp),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            ExploreRow(
                title = "Playlists que puedes ver",
                labels = EXPLORE_PLAYLISTS,
                onItemClick = onCategoryClick,
            )
        }

        item {
            ExploreRow(
                title = "Explorar episodios para ti",
                labels = EXPLORE_EPISODES,
                onItemClick = onCategoryClick,
            )
        }
    }
}

@Composable
private fun ExploreHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        color = OnBackground,
        modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
    )
}

@Composable
private fun RecentTrackCard(track: Track, onClick: () -> Unit) {
    Column(
        modifier = Modifier.width(150.dp).clickable(onClick = onClick),
    ) {
        ArtworkImage(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.fillMaxWidth().height(100.dp),
            cornerRadius = Dimens.RadiusMd,
        )
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = OnBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Dimens.SpaceXs),
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = OnBackground.copy(alpha = 0.68f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategoryCard(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Dimens.RadiusMd))
            .background(Brush.linearGradient(artworkPlaceholderPalette(label)))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = OnBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(Dimens.SpaceMd),
        )
    }
}

@Composable
private fun ExploreRow(
    title: String,
    labels: List<String>,
    onItemClick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = OnBackground,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
        ) {
            items(labels) { label ->
                ExploreCard(label = label, onClick = { onItemClick(label) })
            }
        }
    }
}

@Composable
private fun ExploreCard(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(150.dp)
            .height(150.dp)
            .clip(RoundedCornerShape(Dimens.RadiusMd))
            .background(Brush.linearGradient(artworkPlaceholderPalette(label)))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = OnBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(Dimens.SpaceMd),
        )
    }
}
