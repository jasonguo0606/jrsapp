package com.jrsapp.ui.screen

import com.jrsapp.data.model.Match
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

data class TimedMatch(
    val match: Match,
    val startMillis: Long?,
    val minutesSinceStart: Long?
)

data class MatchSections(
    val ongoing: List<TimedMatch>,
    val upcoming: List<TimedMatch>,
    val earlier: List<TimedMatch>
)

/**
 * 网站数据没有比分和直播状态，只能按开赛时间推算分组：
 * 开赛后 4 小时内算「进行中」，未开赛算「即将开始」，超过 4 小时收进「开赛超过 4 小时」。
 */
object MatchSchedule {

    const val ONGOING_WINDOW_MINUTES = 240L

    // 网站展示的是北京时间，与设备时区无关
    val SITE_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    private val dateTimePattern = Regex("""(\d{1,2})-(\d{1,2})\s+(\d{1,2}):(\d{2})""")
    private val timeOnlyPattern = Regex("""(\d{1,2}):(\d{2})""")

    fun startMillis(time: String, nowMillis: Long, zone: ZoneId): Long? {
        val text = time.trim()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val start = dateTimePattern.matchEntire(text)?.let { m ->
            val (month, day, hour, minute) = m.destructured
            val clock = localTimeOrNull(hour.toInt(), minute.toInt()) ?: return null
            nearestYearDate(month.toInt(), day.toInt(), today)?.atTime(clock)
        } ?: timeOnlyPattern.matchEntire(text)?.let { m ->
            val (hour, minute) = m.destructured
            localTimeOrNull(hour.toInt(), minute.toInt())?.let { today.atTime(it) }
        } ?: return null
        return start.atZone(zone).toInstant().toEpochMilli()
    }

    fun sections(matches: List<Match>, nowMillis: Long, zone: ZoneId): MatchSections {
        val timed = matches.map { match ->
            val start = startMillis(match.time, nowMillis, zone)
            TimedMatch(match, start, start?.let { (nowMillis - it) / 60_000 })
        }
        val ongoing = timed.filter { it.minutesSinceStart in 0 until ONGOING_WINDOW_MINUTES }
        val earlier = timed.filter { (it.minutesSinceStart ?: -1) >= ONGOING_WINDOW_MINUTES }
        val upcoming = timed.filter { it.minutesSinceStart == null || it.minutesSinceStart < 0 }
        return MatchSections(
            ongoing = ongoing.sortedBy { it.startMillis },
            upcoming = upcoming.sortedWith(compareBy(nullsLast()) { it.startMillis }),
            earlier = earlier.sortedByDescending { it.startMillis }
        )
    }

    /** 播放页比赛信息条上的状态文字。 */
    fun statusLabel(time: String, nowMillis: Long, zone: ZoneId): String {
        val start = startMillis(time, nowMillis, zone) ?: return "时间待定"
        val minutes = (nowMillis - start) / 60_000
        return when {
            minutes >= ONGOING_WINDOW_MINUTES -> "开赛超过 4 小时"
            minutes >= 0 -> elapsedLabel(minutes)
            else -> "${countdownLabel(start, nowMillis, zone)}开赛"
        }
    }

    fun elapsedLabel(minutes: Long): String {
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            minutes <= 0 -> "刚刚开赛"
            hours == 0L -> "已开赛 $minutes 分钟"
            rest == 0L -> "已开赛 $hours 小时"
            else -> "已开赛 $hours 小时 $rest 分"
        }
    }

    fun countdownLabel(startMillis: Long?, nowMillis: Long, zone: ZoneId): String {
        if (startMillis == null) return "时间待定"
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val startDate = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
        val minutes = ((startMillis - nowMillis) / 60_000).coerceAtLeast(1)
        return when (startDate) {
            today -> if (minutes < 60) "$minutes 分钟后" else "${minutes / 60} 小时后"
            today.plusDays(1) -> "明天"
            else -> "${startDate.monthValue}月${startDate.dayOfMonth}日"
        }
    }

    private fun localTimeOrNull(hour: Int, minute: Int): LocalTime? =
        if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null

    // 网站时间不带年份：跨年时取离今天最近的那一年
    private fun nearestYearDate(month: Int, day: Int, today: LocalDate): LocalDate? =
        (today.year - 1..today.year + 1)
            .mapNotNull { year -> runCatching { LocalDate.of(year, month, day) }.getOrNull() }
            .minByOrNull { abs(it.toEpochDay() - today.toEpochDay()) }
}
