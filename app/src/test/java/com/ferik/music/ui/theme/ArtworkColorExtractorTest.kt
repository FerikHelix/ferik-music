package com.ferik.music.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtworkColorExtractorTest {
    @Test
    fun sampleSize_hugeCoverIsDownsampledButStaysAboveTarget() {
        // 3000x3000 -> 1/16 = 187px (>= 96); 1/32 would be 93px (< 96).
        assertEquals(16, ArtworkColorExtractor.sampleSizeFor(3000, 3000))
    }

    @Test
    fun sampleSize_smallOrInvalidCoversAreNotDownsampled() {
        assertEquals(1, ArtworkColorExtractor.sampleSizeFor(96, 96))
        assertEquals(1, ArtworkColorExtractor.sampleSizeFor(150, 150))
        assertEquals(1, ArtworkColorExtractor.sampleSizeFor(0, 0))
        assertEquals(1, ArtworkColorExtractor.sampleSizeFor(-1, 500))
    }

    @Test
    fun sampleSize_usesShortestSide() {
        // 4000x200: only 1/2 keeps the short side (100) >= 96.
        assertEquals(2, ArtworkColorExtractor.sampleSizeFor(4000, 200))
    }
}
