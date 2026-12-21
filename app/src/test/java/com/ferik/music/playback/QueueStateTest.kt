package com.ferik.music.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueStateTest {
    @Test
    fun repeatMode_cycles() {
        assertEquals(RepeatMode.ALL, RepeatMode.OFF.next())
        assertEquals(RepeatMode.ONE, RepeatMode.ALL.next())
        assertEquals(RepeatMode.OFF, RepeatMode.ONE.next())
    }

    @Test
    fun repeatMode_mapsToPlayerAndBack() {
        assertEquals(Player.REPEAT_MODE_OFF, RepeatMode.OFF.toPlayerMode())
        assertEquals(Player.REPEAT_MODE_ALL, RepeatMode.ALL.toPlayerMode())
        assertEquals(Player.REPEAT_MODE_ONE, RepeatMode.ONE.toPlayerMode())
        RepeatMode.values().forEach {
            assertEquals(it, RepeatMode.fromPlayerMode(it.toPlayerMode()))
        }
    }

    @Test
    fun previous_restartsTrackOnlyAfterThreeSeconds() {
        assertFalse(QueuePolicy.previousRestartsTrack(0))
        assertFalse(QueuePolicy.previousRestartsTrack(3000))
        assertTrue(QueuePolicy.previousRestartsTrack(3001))
    }

    @Test
    fun errorSkip_skipsWhenNextExists() {
        assertTrue(QueuePolicy.shouldSkipAfterError(hasNext = true, consecutiveErrors = 1, queueSize = 5))
    }

    @Test
    fun errorSkip_stopsAtEndOfQueue() {
        assertFalse(QueuePolicy.shouldSkipAfterError(hasNext = false, consecutiveErrors = 1, queueSize = 5))
    }

    @Test
    fun errorSkip_stopsWhenEveryItemFailedInARow() {
        // Repeat-all with a fully broken queue must not spin forever.
        assertTrue(QueuePolicy.shouldSkipAfterError(hasNext = true, consecutiveErrors = 2, queueSize = 3))
        assertFalse(QueuePolicy.shouldSkipAfterError(hasNext = true, consecutiveErrors = 3, queueSize = 3))
    }

    @Test
    fun errorSkip_doesNotSkipWhenStreamServiceUnreachable() {
        assertFalse(
            QueuePolicy.shouldSkipAfterError(
                hasNext = true, consecutiveErrors = 1, queueSize = 20, streamUnreachable = true,
            ),
        )
    }
}
