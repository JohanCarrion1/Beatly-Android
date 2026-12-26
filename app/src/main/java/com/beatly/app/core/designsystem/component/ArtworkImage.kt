package com.beatly.app.core.designsystem.component

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground

private val PLACEHOLDER_PALETTES = listOf(
    listOf(Color(0xFF7B1FA2), Color(0xFF311B92)),
    listOf(Color(0xFFAA7735), Color(0xFF492A19)),
    listOf(Color(0xFFE91E63), Color(0xFF880E4F)),
    listOf(Color(0xFF2196F3), Color(0xFF0D47A1)),
    listOf(Color(0xFFFF9800), Color(0xFFBF360C)),
    listOf(Color(0xFF00BCD4), Color(0xFF006064)),
    listOf(Color(0xFF9C27B0), Color(0xFF1A237E)),
    listOf(Color(0xFFF44336), Color(0xFF7F0000)),
    listOf(Color(0xFF673AB7), Color(0xFF311B92)),
    listOf(Color(0xFF009688), Color(0xFF1B5E20)),
)

fun artworkPlaceholderPalette(seed: Any?): List<Color> {
    val hash = (seed?.toString() ?: "").hashCode()
    return PLACEHOLDER_PALETTES[Math.floorMod(hash, PLACEHOLDER_PALETTES.size)]
}

@Composable
fun ArtworkImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dimens.RadiusSm,
    iconSize: Dp = Dimens.IconMd,
    seed: Any? = null,
    cacheOnDisk: Boolean = true,
    placeholderIcon: ImageVector = Icons.Filled.MusicNote,
) {
    val placeholder = remember(seed, contentDescription) {
        artworkPlaceholderPalette(seed ?: contentDescription ?: url)
    }

    Box(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(placeholder)),
        )

        Icon(
            imageVector = placeholderIcon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = OnBackground.copy(alpha = 0.65f),
        )

        val resolvedUrl = remember(url) { url.normalizedArtworkUrl() }

        if (resolvedUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(resolvedUrl)
                    .crossfade(true)
                    .diskCachePolicy(if (cacheOnDisk) CachePolicy.ENABLED else CachePolicy.DISABLED)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { if (cacheOnDisk) Log.d(TAG, "Portada OK: $resolvedUrl") },
                onError = { state ->
                    if (cacheOnDisk) Log.w(TAG, "Portada falló: $resolvedUrl (${state.result.throwable.message})")
                },
            )
        }
    }
}

/**
 * Coil only understands absolute URLs. Some feeds (notably ccMixter/Bandcamp scraping) can hand
 * back protocol-relative ("//host/x.jpg") or blank values; normalise them and treat blanks as "no
 * artwork" so the placeholder is shown deliberately instead of a broken image request.
 */
internal fun String?.normalizedArtworkUrl(): String? {
    val value = this?.trim().orEmpty()
    return when {
        value.isEmpty() -> null
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://") -> value.replaceFirst("http://", "https://")
        else -> value
    }
}

private const val TAG = "BeatlyArtwork"
