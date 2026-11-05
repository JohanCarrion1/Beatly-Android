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
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = Dimens.SpaceLg),
        verticalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
    ) {
        item {
            Text(
                text = "Explora todo",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = OnBackground,
                modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            )
        }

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
