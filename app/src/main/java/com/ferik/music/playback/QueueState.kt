package com.ferik.music.playback

import androidx.media3.common.Player

/** UI-level repeat mode; mapped to Media3 repeat modes by the controller. */
enum class RepeatMode {
    OFF, ALL, ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    /** The matching [Player] repeat constant. */
    fun toPlayerMode(): Int = when (this) {
        OFF -> Player.REPEAT_MODE_OFF
        ALL -> Player.REPEAT_MODE_ALL
        ONE -> Player.REPEAT_MODE_ONE
    }

    companion object {
        fun fromPlayerMode(mode: Int): RepeatMode = when (mode) {
            Player.REPEAT_MODE_ALL -> ALL
            Player.REPEAT_MODE_ONE -> ONE
            else -> OFF
        }
    }
}

/** Pure queue decisions, kept free of the player so they can be unit-tested. */
object QueuePolicy {
    /** Pressing Previous after this much playback restarts the track instead of going back. */
    const val RESTART_THRESHOLD_MS = 3000L

    fun previousRestartsTrack(positionMs: Long): Boolean = positionMs > RESTART_THRESHOLD_MS

    /**
     * After an unplayable item: skip to the next one only if there is one and we
     * have not failed on every item in the queue in a row (which would loop
     * forever under repeat-all). Never skip when the stream service itself was
     * unreachable (offline / upstream down): the next item would fail the same way.
     */
    fun shouldSkipAfterError(
        hasNext: Boolean,
        consecutiveErrors: Int,
        queueSize: Int,
        streamUnreachable: Boolean = false,
    ): Boolean = !streamUnreachable && hasNext && consecutiveErrors < queueSize
}
