package com.beatly.app.feature.player.presentation

import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.normalizedArtworkUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PlayerColors(val accent: Color, val top: Color, val miniSurface: Color) {
    companion object {
        fun fromArtwork(artwork: Color?): PlayerColors {
            if (artwork == null) return PlayerColors(Primary, lerp(Background, Primary, 0.19f), SurfaceVariant)

            var accent: Color = artwork
            while (accent.luminance() < 0.42f) {
                accent = lerp(accent, Color.White, 0.14f)
            }
            return PlayerColors(
                accent = accent,
                top = lerp(Background, artwork, 0.32f),
                miniSurface = lerp(Background, artwork, 0.15f),
            )
        }
    }
}

/** Share a single palette between the full player and the mini player. */
@Composable
internal fun rememberPlayerColors(artworkUrl: String?, dynamic: Boolean): PlayerColors {
    val context = LocalContext.current
    val url = remember(artworkUrl, dynamic) { if (dynamic) artworkUrl.normalizedArtworkUrl() else null }
    var artwork by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(url, context) {
        artwork = if (url == null) {
            null
        } else {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(144)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request) as? SuccessResult
            val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap
            withContext(Dispatchers.Default) {
                bitmap?.let {
                    val palette = Palette.from(it).generate()
                    (palette.vibrantSwatch ?: palette.darkVibrantSwatch ?: palette.dominantSwatch)
                        ?.let { swatch -> Color(swatch.rgb) }
                }
            }
        }
    }
    val target = remember(artwork, url) { PlayerColors.fromArtwork(artwork.takeIf { url != null }) }
    val accent by animateColorAsState(target.accent, tween(360), label = "player accent")
    val top by animateColorAsState(target.top, tween(360), label = "player background")
    val mini by animateColorAsState(target.miniSurface, tween(360), label = "mini player background")
    return PlayerColors(accent, top, mini)
}
