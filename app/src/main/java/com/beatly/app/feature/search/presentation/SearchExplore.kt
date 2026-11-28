package com.beatly.app.feature.search.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.component.MoodTile
import com.beatly.app.core.designsystem.component.SectionHeader
import com.beatly.app.core.designsystem.component.TrackListItem
import com.beatly.app.core.domain.model.Track

private val EXPLORE_TILES = listOf(
    "Éxitos del momento", "Nuevos lanzamientos", "Top Latino", "Para entrenar", "Chill",
    "Éxitos pop", "Reggaetón", "Rock en español", "Salsa", "Cumbia", "Huayno", "Baladas",
    "Electrónica", "Hip Hop",
)

private const val MAX_SEARCHES = 6
private const val MAX_RECENT = 6

/** What the search tab shows before typing: past searches, recent songs, moods and genres. */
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
    ) {
        items(recentSearches.take(MAX_SEARCHES)) { query ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRecentQueryClick(query) }
                    .padding(horizontal = Dimens.SpaceMd, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = OnSurfaceVariant)
                Text(
                    text = query,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = Dimens.SpaceMd),
                )
                Icon(Icons.Filled.NorthWest, contentDescription = "Buscar otra vez", tint = OnSurfaceVariant)
            }
        }

        if (recentTracks.isNotEmpty()) {
            item { ExploreHeader("Escuchado recientemente") }
            items(recentTracks.take(MAX_RECENT), key = { it.id }) { track ->
                TrackListItem(track = track, onClick = { onRecentTrackClick(track) })
            }
        }

        item { ExploreHeader("Estados de ánimo y géneros") }
        items(EXPLORE_TILES.chunked(2)) { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.SpaceMd, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                row.forEach { label ->
                    MoodTile(label, { onCategoryClick(label) }, Modifier.weight(1f))
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ExploreHeader(title: String) {
    Column {
        SectionHeader(
            title = title,
            modifier = Modifier.padding(horizontal = Dimens.SpaceMd, vertical = 12.dp),
        )
    }
}
