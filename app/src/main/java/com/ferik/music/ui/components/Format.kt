package com.ferik.music.ui.components

/** "3:45" / "1:02:09" formatting for durations (unit-tested). */
fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

/** "1 song" / "2 songs" (unit-tested). */
fun songCountLabel(count: Int): String = if (count == 1) "1 song" else "$count songs"
