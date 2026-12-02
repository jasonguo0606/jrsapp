package com.jrsapp.data.repository

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class F1ScheduleRepositoryTest {
    private fun repository(season: (String) -> String?): F1ScheduleRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val json = season(chain.request().url.encodedPath)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (json == null) 503 else 200).message("schedule")
                .body(json.orEmpty().toResponseBody()).build()
        }.build()
        return F1ScheduleRepository(RuntimeEnvironment.getApplication(), client)
    }

    private fun calendar(race: String) = """{"MRData":{"RaceTable":{"Races":[$race]}}}"""

    @Test
    fun includesSprintSessionsInBeijingDateWindowAcrossNewYear() = runBlocking {
        val paths = mutableListOf<String>()
        val repository = repository { path ->
            paths += path
            if (path.endsWith("2026/")) calendar("""
                {"raceName":"Night Grand Prix","date":"2026-12-30","time":"16:00:00Z",
                 "SprintQualifying":{"date":"2026-12-30","time":"14:00:00Z"},
                 "Sprint":{"date":"2026-12-30","time":"15:00:00Z"}}
            """) else calendar("""
                {"raceName":"Other Grand Prix","date":"2027-01-12","time":"16:00:00Z",
                 "Qualifying":{"date":"2027-01-12","time":"15:59:00Z"}}
            """)
        }
        val schedule = repository.load(LocalDate.parse("2026-12-30"), false)
        assertEquals(listOf("冲刺排位赛", "冲刺赛", "正赛", "排位赛"), schedule.sessions.map { it.phase })
        assertEquals("12/31 00:00", schedule.sessions[2].format("MM/dd HH:mm"))
        assertEquals(listOf("/ergast/f1/2026/", "/ergast/f1/2027/"), paths)
        assertFalse(schedule.cached)
        assertFalse(schedule.incomplete)
    }

    @Test
    fun offlineShowsUpcomingAbuDhabiWeekendAndOnlyConfirmedBroadcastTimes() = runBlocking {
        val repository = repository { null }
        val schedule = repository.load(LocalDate.parse("2026-12-02"), true)
        assertTrue(schedule.cached)
        assertEquals(5, schedule.sessions.size)
        assertEquals(listOf(null, null, null, "21:30", "20:30"), schedule.sessions.map { it.broadcastTime })
        assertEquals("12/05 22:00", schedule.sessions[3].format("MM/dd HH:mm"))
        val unknown = repository.load(LocalDate.parse("2027-03-01"), true)
        assertTrue(unknown.incomplete)
    }

    @Test
    fun refreshedEmptyCalendarSupersedesBundledAndIsUsedOffline() = runBlocking {
        var online = true
        val repository = repository { if (online) calendar("") else null }
        val date = LocalDate.parse("2026-12-02")
        assertTrue(repository.load(date, true).sessions.isEmpty())
        online = false
        val cached = repository.load(date, true)
        assertTrue(cached.cached)
        assertTrue(cached.sessions.isEmpty())
    }
}
