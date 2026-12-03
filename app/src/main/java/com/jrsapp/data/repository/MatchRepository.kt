package com.jrsapp.data.repository

import android.content.Context
import android.util.Log
import com.jrsapp.data.model.Match
import com.jrsapp.data.parser.MatchParser
import com.jrsapp.data.parser.MatchScriptParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.TimeUnit

data class MatchFetchResult(
    val domain: String,
    val matches: List<Match>
)

class MatchRepository(
    context: Context? = null,
    private val client: OkHttpClient = buildClient()
) {

    private val preferences = context?.applicationContext
        ?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun preferredDomain(): String {
        val saved = preferences?.getString(KEY_LAST_WORKING_DOMAIN, null)
        return ALL_DOMAINS.firstOrNull { it.equals(saved, ignoreCase = true) } ?: PRIMARY_DOMAIN
    }

    suspend fun fetchAllMatches(domain: String = preferredDomain()): Result<List<Match>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val matches = fetchFromDomain(domain)
                if (matches.isNotEmpty()) rememberWorkingDomain(domain)
                matches
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e(TAG, "获取比赛列表失败 domain=$domain", it)
            }
        }

    suspend fun fetchAllMatchesWithFallback(
        preferredDomain: String = preferredDomain()
    ): Result<MatchFetchResult> = withContext(Dispatchers.IO) {
        val candidates = buildDomainOrder(preferredDomain)
        var firstEmptyResult: MatchFetchResult? = null
        var firstError: Throwable? = null

        for (domain in candidates) {
            try {
                val matches = fetchFromDomain(domain)
                if (matches.isNotEmpty()) {
                    rememberWorkingDomain(domain)
                    if (!domain.equals(preferredDomain, ignoreCase = true)) {
                        Log.i(TAG, "域名自动故障转移成功: $preferredDomain -> $domain")
                    }
                    return@withContext Result.success(MatchFetchResult(domain, matches))
                }
                Log.w(TAG, "域名 $domain 解析出 0 场比赛，尝试下一个备用节点")
                if (firstEmptyResult == null) {
                    firstEmptyResult = MatchFetchResult(domain, matches)
                }
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                Log.w(TAG, "域名 $domain 请求失败，尝试下一个备用节点: ${error.message}")
                if (firstError == null) firstError = error
            }
        }

        if (firstEmptyResult != null) {
            rememberWorkingDomain(firstEmptyResult.domain)
            return@withContext Result.success(firstEmptyResult)
        }

        Result.failure(firstError ?: IOException("所有节点均不可用"))
    }

    private fun fetchFromDomain(domain: String): List<Match> {
        val baseUrl = buildBaseUrl(domain)
        val (code, html) = fetch(baseUrl)
        Log.d(TAG, "domain=$domain HTTP状态码: $code  HTML长度: ${html.length}")
        Log.d(TAG, "含match-item: ${html.contains("match-item")}  含steam: ${html.contains("steam")}")
        val matches = MatchParser.parseMatches(html, baseUrl)
        if (matches.isNotEmpty()) return matches

        val scriptUrl = Jsoup.parse(html, baseUrl).select("script[src]")
            .map { it.attr("abs:src") }
            .firstOrNull { it.substringBefore('?').endsWith("/index.js") }
            ?: return matches
        val (_, script) = fetch(scriptUrl)
        return MatchParser.parseMatches(MatchScriptParser.render(html, script), baseUrl)
    }

    private fun rememberWorkingDomain(domain: String) {
        preferences?.edit()?.putString(KEY_LAST_WORKING_DOMAIN, domain)?.apply()
    }

    private fun buildDomainOrder(preferred: String): List<String> = buildList {
        add(preferred)
        ALL_DOMAINS.forEach { candidate ->
            if (none { it.equals(candidate, ignoreCase = true) }) {
                add(candidate)
            }
        }
    }

    private fun fetch(url: String): Pair<Int, String> {
        val request = Request.Builder().url(url).build()
        return client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}: $url")
            val body = resp.body?.string() ?: ""
            resp.code to body
        }
    }

    companion object {
        private const val TAG = "MatchRepository"
        private const val PREFS_NAME = "match_source"
        private const val KEY_LAST_WORKING_DOMAIN = "last_working_domain"
        const val PRIMARY_DOMAIN = "m.jrskk.com"
        val BACKUP_DOMAINS = listOf("www.jrs04.com", "www.jrs80.com", "www.jrs03.com")
        val ALL_DOMAINS = listOf(PRIMARY_DOMAIN) + BACKUP_DOMAINS

        fun buildBaseUrl(domain: String): String = "https://$domain"

        private fun buildClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .addInterceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                        .header("Connection", "keep-alive")
                        .header("Upgrade-Insecure-Requests", "1")
                        .header("Cache-Control", "no-cache")
                        .build()
                    chain.proceed(req)
                }
                .build()
        }
    }
}
