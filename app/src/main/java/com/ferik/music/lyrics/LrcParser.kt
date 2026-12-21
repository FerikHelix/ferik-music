package com.ferik.music.lyrics

/** One lyric line; [timeMs] is null for plain (unsynced) lyrics. */
data class LyricLine(val timeMs: Long?, val text: String)

/**
 * Minimal LRC parser (pure, unit-tested): `[mm:ss.xx]text` lines, multiple
 * timestamps per line, metadata tags ignored, timestamp-less input treated
 * as plain lyrics.
 */
object LrcParser {

    /** `[ti:Title]`-style header tags: never lyric text. */
    private val metadataTagRegex = Regex("""\[[A-Za-z]+:[^\]]*]""")

    private val timestampRegex = Regex("""\[(\d+):(\d{1,2})(?:\.(\d{1,3}))?]""")

    fun parse(raw: String): List<LyricLine> {
        val normalised = raw.replace("\r\n", "\n").replace("\r", "\n")
        val synced = mutableListOf<LyricLine>()
        var sawTimestamp = false
        for (line in normalised.lines()) {
            val matches = timestampRegex.findAll(line)
            var firstMatch: MatchResult? = null
            for (match in matches) {
                sawTimestamp = true
                if (firstMatch == null) firstMatch = match
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    1 -> (fraction.toLongOrNull() ?: 0) * 100
                    2 -> (fraction.toLongOrNull() ?: 0) * 10
                    3 -> fraction.toLongOrNull() ?: 0
                    else -> 0
                }
                val text = timestampRegex.replace(line, "").trim()
                synced += LyricLine(timeMs = minutes * 60_000 + seconds * 1000 + millis, text = text)
            }
            if (firstMatch == null && !sawTimestamp && !metadataTagRegex.matches(line.trim())) {
                // Still collecting plain lines tentatively; discarded if any
                // timestamp shows up later in the file.
                synced += LyricLine(timeMs = null, text = line.trimEnd())
            }
        }
        return if (sawTimestamp) {
            synced.filter { it.timeMs != null }.sortedBy { it.timeMs }
        } else {
            synced.dropWhile { it.text.isBlank() }.dropLastWhile { it.text.isBlank() }
        }
    }

    fun isSynced(lines: List<LyricLine>): Boolean = lines.any { it.timeMs != null }

    /** Index of the last timed line at or before [positionMs], or -1. */
    fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val time = lines[mid].timeMs ?: return -1
            if (time <= positionMs) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return result
    }
}
