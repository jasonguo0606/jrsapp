package com.jrsapp.ui.screen

import com.jrsapp.data.model.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class PlayerActionsTest {
    @Test fun fullscreenControlsAlwaysTimeOutAfterOneSecondUnlessADrawerIsOpen() {
        val flags = listOf(false, true)
        for (paused in flags) for (error in flags) for (player in flags) {
            assertEquals(1_000L, controlsHideDelayMillis(true, false, paused, error, player))
            assertNull(controlsHideDelayMillis(true, true, paused, error, player))
        }
    }

    @Test fun portraitControlsKeepTheirExistingTimeoutAndStayVisibleWhenUnavailable() {
        assertEquals(3_000L, controlsHideDelayMillis(false, false, false, false, true))
        assertNull(controlsHideDelayMillis(false, false, true, false, true))
        assertNull(controlsHideDelayMillis(false, false, false, true, true))
        assertNull(controlsHideDelayMillis(false, false, false, false, false))
    }

    @Test fun volumeAndBrightnessClampAtBothEnds() {
        assertEquals(1f, gestureLevel(.7f, -1200f, 1000), .001f)
        assertEquals(0f, gestureLevel(.5f, 900f, 1000), .001f)
        assertEquals(.75f, gestureLevel(.5f, -150f, 800), .001f)
    }

    @Test fun originalSizeNeverUpscalesOrStretches() {
        assertEquals(640 to 360, pictureBounds(PictureMode.Original, 1920, 1080, 640, 360))
        assertEquals(1280 to 720, pictureBounds(PictureMode.Original, 1600, 720, 1920, 1080))
        assertEquals(900 to 600, pictureBounds(PictureMode.Zoom, 900, 600, 640, 360))
        assertEquals(900 to 600, pictureBounds(PictureMode.Original, 900, 600, 0, 0))
    }

    @Test fun showCurrentThenLastThenLiveAcrossLeaguesWithoutDuplicates() {
        val now = Instant.parse("2026-12-14T02:59:40Z").toEpochMilli()
        fun match(id: String, time: String) =
            Match(id, "NBA", time, "A", "", "B", "", "", false, emptyList())
        val current = match("current", "09:00")
        val last = match("last", "10:00")
        val games = listOf(match("future", "11:00"), match("early", "06:00"),
            match("other", "08:00").copy(league = "CBA"), current, last, last)
        assertEquals(listOf("current", "last", "other"), channelList(current, last, games, now).map { it.id })
        assertEquals(listOf(current, last), channelList(current, last, emptyList(), now))
    }
}
