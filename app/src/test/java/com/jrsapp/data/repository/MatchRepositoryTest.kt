package com.jrsapp.data.repository

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MatchRepositoryTest {

    private val sampleMatchHtml = """
        <ul data-lid="1001,1,1001" data-stype="zqlq">
          <li class="lab_events"><span class="name">NBA</span></li>
          <li class="lab_time">12-03 08:00</li>
          <li class="lab_team_home"><strong class="name">湖人</strong></li>
          <li class="lab_team_away"><strong class="name">勇士</strong></li>
          <li class="lab_channel">
            <a href="http://m.sportsteam586.com/play/steam1001.html">直播①</a>
          </li>
        </ul>
    """.trimIndent()

    private fun repository(handler: (String) -> Pair<Int, String>): MatchRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val host = chain.request().url.host
            val (code, body) = handler(host)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("mock")
                .body(body.toResponseBody())
                .build()
        }.build()
        return MatchRepository(RuntimeEnvironment.getApplication(), client)
    }

    @Test
    fun fallsBackToBackupDomainOnFailureAndPersistsWorkingDomain() = runBlocking {
        val requested = mutableListOf<String>()
        val repo = repository { host ->
            requested += host
            if (host == "www.jrs80.com") 200 to sampleMatchHtml else 503 to ""
        }

        val first = repo.fetchAllMatchesWithFallback().getOrThrow()
        assertEquals("www.jrs80.com", first.domain)
        assertEquals(1, first.matches.size)
        assertEquals(listOf("m.jrskk.com", "www.jrs04.com", "www.jrs80.com"), requested)

        // 重建 repository 后应优先使用上次成功的域名
        requested.clear()
        val reopened = repository { host ->
            requested += host
            if (host == "www.jrs80.com") 200 to sampleMatchHtml else 503 to ""
        }
        assertEquals("www.jrs80.com", reopened.preferredDomain())
        val second = reopened.fetchAllMatchesWithFallback().getOrThrow()
        assertEquals("www.jrs80.com", second.domain)
        assertEquals(listOf("www.jrs80.com"), requested)
    }

    @Test
    fun fallsBackWhenPrimaryReturnsEmptyHtml() = runBlocking {
        val requested = mutableListOf<String>()
        val repo = repository { host ->
            requested += host
            when (host) {
                "m.jrskk.com" -> 200 to "<html><body>maintenance</body></html>"
                "www.jrs04.com" -> 200 to sampleMatchHtml
                else -> 503 to ""
            }
        }

        val result = repo.fetchAllMatchesWithFallback().getOrThrow()
        assertEquals("www.jrs04.com", result.domain)
        assertEquals(1, result.matches.size)
        assertEquals(listOf("m.jrskk.com", "www.jrs04.com"), requested)
        assertEquals("www.jrs04.com", repo.preferredDomain())
    }

    @Test
    fun returnsEmptySuccessWhenAllDomainsReachableWithNoMatches() = runBlocking {
        val repo = repository { _ -> 200 to "<html><body>empty</body></html>" }
        val result = repo.fetchAllMatchesWithFallback().getOrThrow()
        assertEquals(MatchRepository.PRIMARY_DOMAIN, result.domain)
        assertTrue(result.matches.isEmpty())
    }

    @Test
    fun returnsFailureWhenAllDomainsFail() = runBlocking {
        val requested = mutableListOf<String>()
        val repo = repository { host ->
            requested += host
            502 to ""
        }

        val result = repo.fetchAllMatchesWithFallback()
        assertTrue(result.isFailure)
        assertEquals(MatchRepository.ALL_DOMAINS, requested)
    }
}
