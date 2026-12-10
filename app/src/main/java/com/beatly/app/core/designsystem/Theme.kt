package com.beatly.app.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val BeatlyColorScheme = darkColorScheme(
    primary = Primary,
    onPrimary = OnPrimary,
    primaryContainer = Primary,
    onPrimaryContainer = OnPrimary,
    secondary = Secondary,
    onSecondary = Background,
    tertiary = Secondary,
    onTertiary = Background,
    background = Background,
    onBackground = OnBackground,
    surface = Surface,
    onSurface = OnBackground,
    surfaceVariant = SurfaceVariant,
    onSurfaceVariant = OnSurfaceVariant,
    surfaceContainerLowest = Background,
    surfaceContainerLow = Surface,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceVariant,
    surfaceContainerHighest = SurfaceVariant,
    outline = OnSurfaceVariant,
    error = Error,
    onError = Color.Black,
)

private val BeatlyShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(Dimens.RadiusSm),
    small = androidx.compose.foundation.shape.RoundedCornerShape(Dimens.RadiusSm),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(Dimens.RadiusMd),
    large = androidx.compose.foundation.shape.RoundedCornerShape(Dimens.RadiusLg),
)

@Composable
fun BeatlyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BeatlyColorScheme,
        typography = BeatlyTypography,
        shapes = BeatlyShapes,
        content = content,
    )
}
