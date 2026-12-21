package com.ferik.music.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkPaletteTest {

    @Test
    fun hslRoundTrip() {
        val original = Color(0xFF3366CC)
        val hsl = with(ArtworkPalette) { original.toHsl() }
        val roundTrip = ArtworkPalette.hslToColor(hsl.h, hsl.s, hsl.l)
        assertEquals(original.red, roundTrip.red, 0.01f)
        assertEquals(original.green, roundTrip.green, 0.01f)
        assertEquals(original.blue, roundTrip.blue, 0.01f)
    }

    @Test
    fun schemeForSeed_primaryContrastIsReadable() {
        val seeds = listOf(
            Color(0xFFFF0000), Color(0xFF00FF00), Color(0xFF0000FF),
            Color(0xFFFFFFFF), Color(0xFF000000), Color(0xFFFFD54F), Color(0xFF6750A4),
        )
        for (seed in seeds) {
            for (dark in listOf(true, false)) {
                val scheme = ArtworkPalette.schemeForSeed(seed, dark)
                val ratio = ArtworkPalette.contrastRatio(scheme.onPrimary, scheme.primary)
                assertTrue("seed=$seed dark=$dark ratio=$ratio", ratio >= 4.5)
                val surfaceRatio = ArtworkPalette.contrastRatio(scheme.onSurface, scheme.surface)
                assertTrue("surface seed=$seed dark=$dark ratio=$surfaceRatio", surfaceRatio >= 4.5)
            }
        }
    }
}
