package com.ferik.music.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlphabeticalIndexTest {
    @Test
    fun build_firstOccurrencePerLetter() {
        val titles = listOf("Apple", "Avocado", "Banana", "99 Luftballons", "Mango")
        val map = AlphabeticalIndex.build(titles)
        assertEquals(0, AlphabeticalIndex.indexForLetter(map, "A"))
        assertEquals(2, AlphabeticalIndex.indexForLetter(map, "B"))
        assertEquals(3, AlphabeticalIndex.indexForLetter(map, "#"))
        assertEquals(4, AlphabeticalIndex.indexForLetter(map, "M"))
        assertNull(AlphabeticalIndex.indexForLetter(map, "Z"))
    }

    @Test
    fun build_emptyList() {
        assertEquals(emptyMap<String, Int>(), AlphabeticalIndex.build(emptyList()))
    }

    @Test
    fun formatDuration_cases() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:05", formatDuration(5_000))
        assertEquals("3:45", formatDuration(225_000))
        assertEquals("1:02:09", formatDuration(3_729_000))
    }

    @Test
    fun songCountLabel_singularAndPlural() {
        assertEquals("0 songs", songCountLabel(0))
        assertEquals("1 song", songCountLabel(1))
        assertEquals("2 songs", songCountLabel(2))
    }
}
