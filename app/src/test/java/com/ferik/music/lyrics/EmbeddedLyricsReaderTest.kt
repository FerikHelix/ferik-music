package com.ferik.music.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream

class EmbeddedLyricsReaderTest {

    private fun beInt(value: Int) = byteArrayOf(
        (value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte(),
    )

    private fun leInt(value: Int) = byteArrayOf(
        value.toByte(), (value ushr 8).toByte(), (value ushr 16).toByte(), (value ushr 24).toByte(),
    )

    private fun syncsafe(value: Int) = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    @Test
    fun readId3UsltUtf8() {
        val text = "[00:01.00]Hello from ID3"
        val frameContent = byteArrayOf(3) + "eng".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0) + text.toByteArray(Charsets.UTF_8)
        val frame = "USLT".toByteArray(Charsets.US_ASCII) + beInt(frameContent.size) +
            byteArrayOf(0, 0) + frameContent
        val header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0) +
            syncsafe(frame.size)
        val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 1, 2, 3)
        val result = EmbeddedLyricsReader.readLyrics(ByteArrayInputStream(header + frame + audio))
        assertEquals(text, result)
    }

    @Test
    fun readFlacVorbisCommentLyrics() {
        val entry = "LYRICS=[00:02.00]Hello from FLAC"
        val entryBytes = entry.toByteArray(Charsets.UTF_8)
        val block = leInt(0) + leInt(1) + leInt(entryBytes.size) + entryBytes
        val header = "fLaC".toByteArray(Charsets.US_ASCII) + byteArrayOf(
            0x84.toByte(), // last block, type 4 (Vorbis comment)
            (block.size ushr 16).toByte(), (block.size ushr 8).toByte(), block.size.toByte(),
        )
        val result = EmbeddedLyricsReader.readLyrics(ByteArrayInputStream(header + block))
        assertEquals("[00:02.00]Hello from FLAC", result)
    }

    @Test
    fun readUnknownFormatReturnsNull() {
        val result = EmbeddedLyricsReader.readLyrics(
            ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8))
        )
        assertNull(result)
    }
}
