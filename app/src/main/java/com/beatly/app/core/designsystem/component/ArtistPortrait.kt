package com.beatly.app.core.designsystem.component

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.domain.model.Artist
import com.beatly.app.core.domain.repository.CatalogRepository
import com.beatly.app.core.domain.util.networkResult
import org.koin.compose.koinInject

@Composable
internal fun ArtistPortrait(
    artist: Artist,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dimens.RadiusSm,
    iconSize: Dp = Dimens.IconMd,
    catalog: CatalogRepository = koinInject(),
) {
    var portrait by remember(artist.id, artist.pictureUrl) { mutableStateOf<String?>(null) }

    LaunchedEffect(artist.id, artist.pictureUrl, catalog) {
        portrait = networkResult { catalog.artistPortrait(artist) }
    }

    ArtworkImage(
        url = portrait,
        contentDescription = artist.name,
        modifier = modifier,
        cornerRadius = cornerRadius,
        iconSize = iconSize,
        seed = artist.name,
        placeholderIcon = Icons.Outlined.PersonOutline,
    )
}
