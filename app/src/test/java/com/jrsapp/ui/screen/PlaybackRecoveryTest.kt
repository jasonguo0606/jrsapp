package com.jrsapp.ui.screen

import com.jrsapp.data.model.Match
import com.jrsapp.data.model.StreamLink
import org.junit.Assert.*
import org.junit.Test

class PlaybackRecoveryTest {
    @Test fun firstFrameDeadlineDoesNotDependOnBufferingFlag() {
        val watch = PlaybackWatchdog(1_000)
        assertNull(watch.sample(8_999, 0, true))
        assertEquals(PlaybackWatchdog.Event.NO_FIRST_FRAME, watch.sample(9_000, 0, false))
    }

    @Test fun onlyContinuousBufferingOrFrozenVideoTriggersRecovery() {
        val watch = PlaybackWatchdog(0)
        assertNull(watch.sample(500, 1, false))
        assertNull(watch.sample(6_000, 1, true))
        assertNull(watch.sample(6_500, 2, false))
        assertNull(watch.sample(12_000, 2, false))
        assertEquals(PlaybackWatchdog.Event.STALLED, watch.sample(12_500, 2, false))
        val buffering = PlaybackWatchdog(0)
        buffering.sample(500, 1, false)
        assertEquals(PlaybackWatchdog.Event.STALLED, buffering.sample(6_500, 2, true))
    }

    @Test fun briefPlaybackCannotResetBudgetAndHealthyVideoResetsOnlyOnce() {
        val watch = PlaybackWatchdog(0)
        for (i in 1L..30) assertNull(watch.sample(i * 500, i, false))
        assertNull(watch.sample(15_500, 30, true))
        for (i in 32L..61) assertNull(watch.sample(i * 500, i, false))
        assertEquals(PlaybackWatchdog.Event.STABLE, watch.sample(31_000, 62, false))
        assertNull(watch.sample(31_500, 63, false))
    }

    @Test fun recoveryHasBothAnAttemptLimitAndAnActiveTimeLimit() {
        var clock = 0L
        val plan = PlaybackRecovery { clock }
        repeat(8) { assertTrue(plan.allowAttempt()) }
        assertFalse(plan.allowAttempt())
        plan.reset()
        assertTrue(plan.allowAttempt())
        clock = 40_000
        plan.setRunning(false)
        clock += 90_000
        plan.setRunning(true)
        assertTrue(plan.allowAttempt())
        clock += 5_000
        assertFalse(plan.allowAttempt())
    }

    @Test fun automaticRecoveryStaysWithinTheMatchAndStopsWhenLinesRunOut() {
        val lines = listOf(
            StreamLink("主线路", "https://example.com/one"),
            StreamLink("备用线路", "https://example.com/two")
        )
        val match = Match("1", "NBA", "10:00", "A", "", "B", "", "", true, lines)
        val plan = PlaybackRecovery { 0L }
        val first = PlaybackSelection(match)
        assertNull(plan.next(first.copy(automatic = false)))
        val next = requireNotNull(plan.next(first))
        assertEquals(match, next.match)
        assertEquals(lines.last(), next.page)
        assertNull(plan.next(next))
    }
}
