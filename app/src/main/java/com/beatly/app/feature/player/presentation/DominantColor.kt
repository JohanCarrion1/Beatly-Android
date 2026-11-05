package com.beatly.app.feature.player.presentation

import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest

/** Extracts the dominant color of [url] so the player background can match the artwork. */
@Composable
fun rememberDominantColor(url: String?): Color? {
    val context = LocalContext.current
    var color by remember(url) { mutableStateOf<Color?>(null) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank()) {
            color = null
            return@LaunchedEffect
        }
        val request = ImageRequest.Builder(context)
            .data(url)
            .allowHardware(false)
            .build()
        val result = runCatching { context.imageLoader.execute(request) }.getOrNull()
        val bitmap = (result?.drawable as? BitmapDrawable)?.bitmap
        color = bitmap?.let {
            val palette = Palette.from(it).generate()
            (palette.dominantSwatch ?: palette.vibrantSwatch ?: palette.mutedSwatch)
                ?.rgb
                ?.let { rgb -> Color(rgb) }
        }
    }

    return color
}
