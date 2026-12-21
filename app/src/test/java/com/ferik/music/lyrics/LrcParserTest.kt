package com.ferik.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun parse_syncedLines() {
        val raw = """
            [ti:Test Song]
            [00:01.50]First line
            [00:05.00]Second line
            [01:02.25]Third line
        """.trimIndent()
        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(1500L, lines[0].timeMs)
        assertEquals("First line", lines[0].text)
        assertEquals(5000L, lines[1].timeMs)
        assertEquals(62_250L, lines[2].timeMs)
        assertTrue(LrcParser.isSynced(lines))
    }

    @Test
    fun parse_multipleTimestampsPerLine() {
        val lines = LrcParser.parse("[00:10.00][00:20.00]Repeated")
        assertEquals(listOf(10_000L, 20_000L), lines.map { it.timeMs })
        assertEquals(listOf("Repeated", "Repeated"), lines.map { it.text })
    }

    @Test
    fun parse_plainLyrics() {
        val lines = LrcParser.parse("Just some\nplain text\n")
        assertEquals(2, lines.size)
        assertFalse(LrcParser.isSynced(lines))
        assertEquals("Just some", lines[0].text)
    }

    @Test
    fun currentLineIndex() {
        val lines = LrcParser.parse("[00:01.00]A\n[00:05.00]B\n[00:09.00]C")
        assertEquals(-1, LrcParser.currentLineIndex(lines, 0))
        assertEquals(0, LrcParser.currentLineIndex(lines, 1000))
        assertEquals(0, LrcParser.currentLineIndex(lines, 4999))
        assertEquals(1, LrcParser.currentLineIndex(lines, 5000))
        assertEquals(2, LrcParser.currentLineIndex(lines, 60_000))
    }

    @Test
    fun parse_plainLyricsDropHeaderTags() {
        val lines = LrcParser.parse("[ti:Song]\n[ar:Someone]\nFirst plain line\nSecond")
        assertEquals(listOf("First plain line", "Second"), lines.map { it.text })
        assertFalse(LrcParser.isSynced(lines))
    }

    @Test
    fun parse_handlesCrLfAndTwoDigitMinutesWithoutFraction() {
        val lines = LrcParser.parse("[12:03]Late\r\n[00:01]Early")
        assertEquals(listOf(1000L, 723_000L), lines.map { it.timeMs })
        assertEquals(listOf("Early", "Late"), lines.map { it.text })
    }
}
