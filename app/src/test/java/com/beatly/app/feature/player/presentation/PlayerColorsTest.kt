package com.beatly.app.feature.player.presentation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerColorsTest {
    @Test
    fun playerHasItsOwnColorsForDifferentCovers() {
        val blue = PlayerColors.fromArtwork(Color(0xFF165275))
        val red = PlayerColors.fromArtwork(Color(0xFF86262D))

        assertTrue(blue.accent.blue > blue.accent.red)
        assertTrue(red.accent.red > red.accent.blue)
        assertNotEquals(blue.top, red.top)
        assertNotEquals(blue.miniSurface, red.miniSurface)
    }

    @Test
    fun brightensDarkCoversAndPreservesContrastForControls() {
        listOf(Color.Black, Color(0xFF00394A), Color(0xFF300408), Color.White).forEach { cover ->
            val colors = PlayerColors.fromArtwork(cover)
            assertTrue(contrast(colors.accent, Background) >= 4.5f)
            assertTrue(contrast(colors.accent, colors.miniSurface) >= 4.5f)
            assertTrue(contrast(Color.White, colors.top) >= 4.5f)
        }
    }

    @Test
    fun defaultAppColorsApplyWithoutArtwork() {
        val default = PlayerColors.fromArtwork(null)

        assertEquals(Primary, default.accent)
        assertEquals(SurfaceVariant, default.miniSurface)
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }
}
