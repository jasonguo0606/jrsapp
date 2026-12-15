package com.jrsapp.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext

private const val REPO = "jasonguo0606/jrsapp"
private const val API = "https://api.github.com/repos/$REPO/releases"
private const val MAX_APK_BYTES = 200L * 1024 * 1024
private val VERSION = Regex("""\d{1,6}\.\d{1,6}\.\d{1,6}""")
private val DIGEST = Regex("sha256:[0-9a-f]{64}")

internal data class Release(
    val version: String,
    val notes: String,
    val size: Long,
    val sha256: String,
    val downloadUrl: String,
    val retryUrl: String
) {
    fun newerThan(installed: String): Boolean {
        fun parts(s: String) = s.substringBefore('-').split('.').map(String::toInt)
        return parts(version).zip(parts(installed)).firstOrNull { (a, b) -> a != b }
            ?.let { (a, b) -> a > b } ?: false
    }

    companion object {
        fun parse(json: String, giteeRepo: String = ""): Release {
            val entry = JSONObject(json)
            require(!entry.optBoolean("draft") && !entry.getBoolean("prerelease"))
            val tag = entry.getString("tag_name")
            val version = tag.removePrefix("v")
            require(VERSION.matches(version))
            val assets = entry.getJSONArray("assets")
            val asset = (0 until assets.length()).map { assets.getJSONObject(it) }.single {
                it.optString("name") == "jrskan-$version.apk"
            }
            if (giteeRepo.isNotEmpty()) {
                val url = "https://gitee.com/$giteeRepo/releases/download/$tag/jrskan-$version.apk"
                require(asset.getString("browser_download_url") == url)
                // Gitee returns only the file name and URL. Our release script supplies
                // the length and SHA-256 in a separate line in the release description.
                val body = entry.getString("body")
                val marker = Regex("""(?m)^JRS-APK: ([0-9]+) ([0-9a-f]{64})[ \t]*\r?$""")
                val match = marker.findAll(body).single()
                val size = match.groupValues[1].toLong()
                require(size in 1..MAX_APK_BYTES)
                return Release(version, body.removeRange(match.range).trim().take(1200),
                    size, match.groupValues[2], url, url)
            }
            require(asset.getString("state") == "uploaded")
            val url = "https://github.com/$REPO/releases/download/$tag/jrskan-$version.apk"
            require(asset.getString("browser_download_url") == url)
            val id = asset.getLong("id")
            val size = asset.getLong("size")
            val digest = asset.getString("digest")
            require(id > 0 && size in 1..MAX_APK_BYTES && DIGEST.matches(digest))
            return Release(version, entry.optString("body").trim().take(1200), size,
                digest.substringAfter(':'), url, "$API/assets/$id")
        }
    }
}

internal class InvalidUpdate : Exception()

// Dedicated HTTPS client. Never use the stream parser's certificate or proxy settings.
internal class AppUpdateRepository(
    private val giteeRepo: String = "",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followSslRedirects(false)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    fun cancel() = client.dispatcher.cancelAll()

    private fun requestReleases(url: String): Response {
        val accept = if (giteeRepo.isEmpty()) "application/vnd.github+json" else "application/json"
        val request = Request.Builder().url(url)
            .header("Accept", accept).build()
        val call = client.newCall(request)
        call.timeout().timeout(12, TimeUnit.SECONDS)
        return call.execute()
    }

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val releases = if (giteeRepo.isEmpty()) API
            else "https://gitee.com/api/v5/repos/$giteeRepo/releases"
        requestReleases("$releases/latest").use { response ->
            if (response.code == 200) {
                return@withContext Release.parse(response.body?.string() ?: throw IOException(), giteeRepo)
            }
            if (giteeRepo.isEmpty() || response.code != 404) {
                throw IOException("Release HTTP ${response.code}")
            }
        }

        // Gitee returns 404 for both a new repository and an inaccessible one.
        currentCoroutineContext().ensureActive()
        requestReleases(releases).use { response ->
            if (response.code != 200) throw IOException("Release list HTTP ${response.code}")
            val list = JSONArray(response.body?.string() ?: throw IOException())
            if (list.length() != 0) throw IOException("Latest release unavailable")
            null
        }
    }

    suspend fun download(
        release: Release,
        directory: File,
        verifyApk: (File) -> Boolean,
        progress: (Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val ready = File(directory, "ready")
        ready.mkdirs()
        val apk = File(ready, "${release.sha256}.apk")
        val part = File(directory, "${release.sha256}.part")
        // A partial download belongs to the expected content, not a short-lived redirect URL.
        directory.listFiles()?.filter { it.extension == "part" && it != part }?.forEach { it.delete() }
        ready.listFiles()?.filter { it != apk }?.forEach { it.delete() }
        if (apk.isFile && validFile(apk, release) && verifyApk(apk)) return@withContext apk
        apk.delete()
        if (part.length() > release.size) part.delete()

        if (part.length() < release.size) {
            try {
                transfer(release.downloadUrl, release.size, part, coroutineContext, progress)
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                if (part.length() < release.size) {
                    transfer(release.retryUrl, release.size, part, coroutineContext, progress)
                }
            }
        }
        currentCoroutineContext().ensureActive()
        if (!validFile(part, release)) {
            part.delete()
            throw InvalidUpdate()
        }
        if (!part.renameTo(apk)) throw IOException("Unable to store APK")
        if (!verifyApk(apk)) {
            apk.delete()
            throw InvalidUpdate()
        }
        apk
    }

    private fun transfer(
        url: String, size: Long, part: File, context: CoroutineContext, progress: (Long) -> Unit
    ) {
        val offset = part.length()
        val request = Request.Builder().url(url)
            .header("Accept", "application/octet-stream")
            .header("Accept-Encoding", "identity")
            .apply { if (offset > 0) header("Range", "bytes=$offset-") }
            .build()
        context.ensureActive()
        client.newCall(request).execute().use { response ->
            val append = response.code == 206
            if (append && response.header("Content-Range") != "bytes $offset-${size - 1}/$size") {
                throw IOException("Invalid range")
            }
            if (!append && response.code != 200) {
                if (response.code == 416) part.delete()
                throw IOException("Asset HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException()
            var written = if (append) offset else 0L
            if (body.contentLength() >= 0 && body.contentLength() != size - written) {
                throw IOException("Unexpected content length")
            }
            val input = body.byteStream()
            FileOutputStream(part, append).use { output ->
                val buffer = ByteArray(64 * 1024)
                progress(written)
                while (true) {
                    context.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (written + count > size) throw InvalidUpdate()
                    output.write(buffer, 0, count)
                    written += count
                    progress(written)
                }
            }
            if (written != size) throw IOException("Incomplete download")
        }
    }

    private fun validFile(file: File, release: Release): Boolean {
        if (file.length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == release.sha256
    }
}
