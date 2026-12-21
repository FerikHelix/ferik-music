package com.ferik.music.lyrics

import java.io.File
import java.io.InputStream
import java.nio.charset.Charset

/**
 * Minimal embedded-lyrics reader (design Decision 7): ID3v2 `USLT` frames
 * (MP3) and FLAC Vorbis-comment `LYRICS` (FLAC). Ogg Vorbis/opus embedded
 * lyrics are not parsed in v1 — those tracks fall through to the LRCLIB
 * lookup. Stream-based: never loads the whole audio file into memory.
 */
object EmbeddedLyricsReader {

    fun readEmbeddedLyrics(file: File): String? = runCatching {
        file.inputStream().use { readLyrics(it) }
    }.getOrNull()

    fun readLyrics(input: InputStream): String? {
        val buffered = input.buffered()
        val magic = ByteArray(4)
        if (!readFully(buffered, magic)) return null
        return when {
            magic[0] == 'I'.code.toByte() && magic[1] == 'D'.code.toByte() && magic[2] == '3'.code.toByte() ->
                readId3Lyrics(buffered, magic)
            magic[0] == 'f'.code.toByte() && magic[1] == 'L'.code.toByte() &&
                magic[2] == 'a'.code.toByte() && magic[3] == 'C'.code.toByte() ->
                readFlacLyrics(buffered)
            else -> null
        }
    }

    // -- ID3v2 -------------------------------------------------------------

    private fun readId3Lyrics(input: InputStream, magic: ByteArray): String? {
        // Bytes 4..9 complete the 10-byte header: version(2) flags(1) syncsafe size(4).
        val rest = ByteArray(6)
        if (!readFully(input, rest)) return null
        val versionMajor = magic[3].toInt() and 0xFF
        val flags = rest[1].toInt() and 0xFF
        val tagSize = syncsafeInt(rest, 2)
        if (tagSize <= 0) return null

        var remaining = tagSize
        if (flags and 0x40 != 0) {
            // Extended header: skip its declared size (v2.3: 4 bytes; v2.4: syncsafe).
            val extHeader = ByteArray(4)
            if (!readFully(input, extHeader) || remaining < 4) return null
            val extSize = if (versionMajor >= 4) syncsafeInt(extHeader, 0) else bigEndianInt(extHeader, 0)
            val skip = minOf(extSize, remaining - 4)
            skipBytes(input, skip.toLong())
            remaining -= 4 + skip
        }

        while (remaining >= 10) {
            val frameHeader = ByteArray(10)
            if (!readFully(input, frameHeader)) return null
            remaining -= 10
            val frameId = String(frameHeader, 0, 4, Charsets.US_ASCII)
            if (frameId.isBlank() || frameHeader[0] == 0.toByte()) {
                skipBytes(input, remaining.toLong()); return null
            }
            val frameSize = if (versionMajor >= 4) {
                syncsafeInt(frameHeader, 4)
            } else {
                bigEndianInt(frameHeader, 4)
            }
            // Malformed size: bail out rather than reading into audio data.
            if (frameSize < 0 || frameSize > remaining) return null
            if (frameId == "USLT") {
                val frameBytes = ByteArray(frameSize)
                if (!readFully(input, frameBytes)) return null
                return parseUslt(frameBytes)?.takeIf { it.isNotBlank() }
            }
            skipBytes(input, frameSize.toLong())
            remaining -= frameSize
        }
        return null
    }

    private fun parseUslt(frame: ByteArray): String? {
        if (frame.size < 4) return null
        val encoding = frame[0].toInt() and 0xFF
        val charset: Charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16 // BOM-aware
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        val doubleNull = encoding == 1 || encoding == 2
        var i = 4 // skip encoding byte + 3-byte language
        while (i < frame.size) {
            val isNull = frame[i] == 0.toByte() && (!doubleNull || i + 1 >= frame.size || frame[i + 1] == 0.toByte())
            if (isNull) {
                i += if (doubleNull) 2 else 1
                break
            }
            i++
        }
        if (i >= frame.size) return null
        return String(frame, i, frame.size - i, charset).trim('\u0000', ' ', '\n', '\r')
    }

    // -- FLAC Vorbis comment -------------------------------------------------

    private fun readFlacLyrics(input: InputStream): String? {
        while (true) {
            val header = ByteArray(4)
            if (!readFully(input, header)) return null
            val lastBlock = header[0].toInt() and 0x80 != 0
            val type = header[0].toInt() and 0x7F
            val length = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or (header[3].toInt() and 0xFF)
            if (type == 4) {
                val block = ByteArray(length)
                if (!readFully(input, block)) return null
                return parseVorbisComment(block)
            }
            skipBytes(input, length.toLong())
            if (lastBlock) return null
        }
    }

    private fun parseVorbisComment(block: ByteArray): String? {
        var offset = 0
        fun readLeInt(): Int {
            if (offset + 4 > block.size) return -1
            val v = (block[offset].toInt() and 0xFF) or
                ((block[offset + 1].toInt() and 0xFF) shl 8) or
                ((block[offset + 2].toInt() and 0xFF) shl 16) or
                ((block[offset + 3].toInt() and 0xFF) shl 24)
            offset += 4
            return v
        }
        val vendorLength = readLeInt()
        if (vendorLength < 0) return null
        offset += vendorLength
        val count = readLeInt()
        if (count < 0) return null
        repeat(count) {
            val len = readLeInt()
            if (len < 0 || offset + len > block.size) return null
            val entry = String(block, offset, len, Charsets.UTF_8)
            offset += len
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase()
                if (key == "LYRICS" || key == "UNSYNCEDLYRICS") {
                    return entry.substring(eq + 1).takeIf { it.isNotBlank() }
                }
            }
        }
        return null
    }

    // -- helpers ---------------------------------------------------------------

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var read = 0
        while (read < target.size) {
            val n = input.read(target, read, target.size - read)
            if (n < 0) return false
            read += n
        }
        return true
    }

    private fun skipBytes(input: InputStream, count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else {
                if (input.read() < 0) return
                remaining--
            }
        }
    }

    private fun syncsafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun bigEndianInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
}
