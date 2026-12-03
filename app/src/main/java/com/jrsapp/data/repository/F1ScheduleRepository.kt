package com.jrsapp.data.repository

import android.content.Context
import com.jrsapp.R
import com.jrsapp.data.model.F1Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class F1Schedule(val sessions: List<F1Session>, val cached: Boolean, val incomplete: Boolean)

class F1ScheduleRepository(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
) {
    private val preferences = context.getSharedPreferences("f1_schedule", Context.MODE_PRIVATE)
    private val resources = context.resources

    suspend fun load(today: LocalDate, refresh: Boolean): F1Schedule = withContext(Dispatchers.IO) {
        val end = today.plusDays(14)
        var cached = false
        var incomplete = false
        val sessions = (today.year..end.minusDays(1).year).flatMap { year ->
            val saved = preferences.getString("season_$year", null)
            val age = System.currentTimeMillis() - preferences.getLong("updated_$year", 0)
            val freshCached = if (!refresh && saved != null && age in 0 until TimeUnit.HOURS.toMillis(6)) {
                parseSeasonOrNull(saved)
            } else null
            if (freshCached != null) {
                freshCached
            } else {
                try {
                    fetchSeason(year)
                } catch (error: Exception) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    val fallback = saved?.let(::parseSeasonOrNull) ?: readBundledSeason(year)
                    if (fallback == null) {
                        incomplete = true
                        emptyList()
                    } else {
                        cached = true
                        fallback
                    }
                }
            }
        }
        F1Schedule(sessions.filter {
            val date = it.start.atZone(F1Session.BEIJING).toLocalDate()
            date >= today && date < end
        }.sortedBy { it.start }, cached, incomplete)
    }

    private fun fetchSeason(year: Int): List<F1Session> {
        val request = Request.Builder().url("https://api.jolpi.ca/ergast/f1/$year/").build()
        return client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val json = response.body?.string() ?: throw IOException("缺少赛历")
            val sessions = parseSeason(json)
            preferences.edit().putString("season_$year", json)
                .putLong("updated_$year", System.currentTimeMillis()).apply()
            sessions
        }
    }

    private fun readBundledSeason(year: Int): List<F1Session>? {
        if (year != 2026) return null
        return runCatching {
            val json = resources.openRawResource(R.raw.f1_2026).bufferedReader().use { it.readText() }
            parseSeason(json)
        }.getOrNull()
    }

    companion object {
        private val phases = mapOf(
            "FirstPractice" to "第一次练习赛", "SecondPractice" to "第二次练习赛",
            "ThirdPractice" to "第三次练习赛", "SprintQualifying" to "冲刺排位赛",
            "Sprint" to "冲刺赛", "Qualifying" to "排位赛"
        )
        private val venues = mapOf(
            "Australian" to "澳大利亚", "Chinese" to "中国", "Japanese" to "日本",
            "Miami" to "迈阿密", "Canadian" to "加拿大", "Monaco" to "摩纳哥",
            "Barcelona" to "巴塞罗那", "Austrian" to "奥地利", "British" to "英国",
            "Belgian" to "比利时", "Hungarian" to "匈牙利", "Dutch" to "荷兰",
            "Italian" to "意大利", "Spanish" to "西班牙", "Azerbaijan" to "阿塞拜疆",
            "Singapore" to "新加坡", "United States" to "美国", "Mexico City" to "墨西哥城",
            "Brazilian" to "巴西", "São Paulo" to "圣保罗", "Las Vegas" to "拉斯维加斯",
            "Qatar" to "卡塔尔", "Abu Dhabi" to "阿布扎比", "Bahrain" to "巴林",
            "Saudi Arabian" to "沙特阿拉伯"
        )

        private fun parseSeasonOrNull(json: String): List<F1Session>? =
            runCatching { parseSeason(json) }.getOrNull()

        private fun parseSeason(json: String): List<F1Session> = buildList {
            val races = JSONObject(json).getJSONObject("MRData").getJSONObject("RaceTable").getJSONArray("Races")
            for (index in 0 until races.length()) {
                val race = races.optJSONObject(index) ?: continue
                val name = race.optString("raceName").takeIf { it.isNotBlank() } ?: continue
                val grandPrix = venues[name.removeSuffix(" Grand Prix")]?.plus("大奖赛") ?: name
                fun addSession(phase: String, data: JSONObject) {
                    val date = data.optString("date")
                    val time = data.optString("time")
                    if (date.isBlank() || time.isBlank()) return
                    val start = runCatching { Instant.parse("${date}T$time") }.getOrNull() ?: return
                    add(F1Session(grandPrix, phase, start))
                }
                phases.forEach { (key, phase) -> race.optJSONObject(key)?.let { addSession(phase, it) } }
                addSession("正赛", race)
            }
        }
    }
}
