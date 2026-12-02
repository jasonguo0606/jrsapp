package com.jrsapp.ui.screen

import com.jrsapp.data.model.Match
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class MatchScheduleTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(text: String): Long =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun match(id: String, time: String) = Match(
        id = id, league = "NBA", time = time,
        homeTeam = "骑士", homeLogoUrl = "", awayTeam = "雷霆", awayLogoUrl = "",
        score = "", isLive = false, streamUrls = emptyList()
    )

    @Test
    fun parsesMonthDayTimeInCurrentYear() {
        val now = millis("2026-11-03T09:12")
        assertEquals(millis("2026-11-03T08:00"), MatchSchedule.startMillis("11-03 08:00", now, zone))
    }

    @Test
    fun picksNextYearForJanuaryMatchSeenInDecember() {
        val now = millis("2026-12-31T22:00")
        assertEquals(millis("2027-01-01T08:30"), MatchSchedule.startMillis("01-01 08:30", now, zone))
    }

    @Test
    fun timeWithoutDateMeansToday() {
        val now = millis("2026-11-03T09:12")
        assertEquals(millis("2026-11-03T19:35"), MatchSchedule.startMillis("19:35", now, zone))
    }

    @Test
    fun unparseableTimeGivesNull() {
        assertNull(MatchSchedule.startMillis("待定", millis("2026-11-03T09:12"), zone))
    }

    @Test
    fun groupsByFourHourWindow() {
        val now = millis("2026-11-03T12:00")
        val sections = MatchSchedule.sections(
            listOf(
                match("earlier", "11-03 07:59"),
                match("edge", "11-03 08:01"),
                match("ongoing", "11-03 08:30"),
                match("startsNow", "11-03 12:00"),
                match("later", "11-03 19:35"),
                match("soon", "11-03 12:30"),
                match("unknown", "待定")
            ),
            now, zone
        )
        assertEquals(listOf("edge", "ongoing", "startsNow"), sections.ongoing.map { it.match.id })
        assertEquals(listOf("soon", "later", "unknown"), sections.upcoming.map { it.match.id })
        assertEquals(listOf("earlier"), sections.earlier.map { it.match.id })
    }

    @Test
    fun exactlyFourHoursAfterStartIsEarlier() {
        val now = millis("2026-11-03T12:00")
        val sections = MatchSchedule.sections(listOf(match("m", "11-03 08:00")), now, zone)
        assertEquals(listOf("m"), sections.earlier.map { it.match.id })
    }

    @Test
    fun elapsedLabelUsesMinutesThenHours() {
        assertEquals("刚刚开赛", MatchSchedule.elapsedLabel(0))
        assertEquals("已开赛 42 分钟", MatchSchedule.elapsedLabel(42))
        assertEquals("已开赛 1 小时", MatchSchedule.elapsedLabel(60))
        assertEquals("已开赛 1 小时 12 分", MatchSchedule.elapsedLabel(72))
    }

    @Test
    fun statusLabelDescribesEachPhase() {
        val now = millis("2026-11-03T09:12")
        assertEquals("已开赛 1 小时 12 分", MatchSchedule.statusLabel("11-03 08:00", now, zone))
        assertEquals("10 小时后开赛", MatchSchedule.statusLabel("11-03 19:35", now, zone))
        assertEquals("明天开赛", MatchSchedule.statusLabel("11-04 08:30", now, zone))
        assertEquals("开赛超过 4 小时", MatchSchedule.statusLabel("11-03 05:00", now, zone))
        assertEquals("时间待定", MatchSchedule.statusLabel("待定", now, zone))
    }

    @Test
    fun countdownLabelCoversMinutesHoursTomorrowAndDate() {
        val now = millis("2026-11-03T09:12")
        assertEquals("18 分钟后", MatchSchedule.countdownLabel(millis("2026-11-03T09:30"), now, zone))
        assertEquals("10 小时后", MatchSchedule.countdownLabel(millis("2026-11-03T19:35"), now, zone))
        assertEquals("明天", MatchSchedule.countdownLabel(millis("2026-11-04T08:30"), now, zone))
        assertEquals("11月6日", MatchSchedule.countdownLabel(millis("2026-11-06T08:30"), now, zone))
        assertEquals("时间待定", MatchSchedule.countdownLabel(null, now, zone))
    }
}
