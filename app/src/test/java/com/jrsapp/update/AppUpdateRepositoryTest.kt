package com.jrsapp.update

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppUpdateRepositoryTest {
    @get:Rule val dir = TemporaryFolder()
    private val data = "signed-test-apk"
    private val digest = MessageDigest.getInstance("SHA-256").digest(data.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private val json = """
        {"tag_name":"v1.10.0","draft":false,"prerelease":false,"body":"修复更新",
         "assets":[{"name":"sources.zip"},{"name":"jrskan-1.10.0.apk","state":"uploaded",
         "browser_download_url":"https://github.com/jasonguo0606/jrsapp/releases/download/v1.10.0/jrskan-1.10.0.apk",
         "id":123,"size":${data.length},"digest":"sha256:$digest"}]}
    """.trimIndent()
    private val release get() = Release.parse(json)
    private val part get() = File(dir.root, "$digest.part")

    private fun repo(giteeRepo: String = "", handler: (Request) -> Response) = AppUpdateRepository(
        giteeRepo = giteeRepo,
        client = OkHttpClient.Builder().addInterceptor { handler(it.request()) }.build()
    )

    private fun Request.reply(body: String, range: String? = null) = Response.Builder()
        .request(this).protocol(Protocol.HTTP_1_1).message("test").body(body.toResponseBody())
        .code(if (range == null) 200 else 206)
        .apply { if (range != null) header("Content-Range", range) }.build()

    @Test fun comparesNumericVersionsAndIgnoresUnrelatedAssets() {
        assertTrue(release.newerThan("1.9.9"))
        assertFalse(release.newerThan("1.10.0"))
        assertFalse(release.newerThan("2.0.0"))
        assertEquals("1.10.0", Release.parse(json.replace("v1.", "1.")).version)
        assertEquals("修复更新", release.notes)
    }

    @Test fun rejectsPreviewDraftForeignUrlsAndMissingDigest() {
        listOf(
            json.replace("\"draft\":false", "\"draft\":true"),
            json.replace("\"prerelease\":false", "\"prerelease\":true"),
            json.replace("github.com/", "example.com/"),
            json.replace("sha256:$digest", "unavailable"),
            json.replace("jrskan-", "preview-"),
            json.replace("v1.10.0", "1.10.0-beta.1")
        ).forEach { assertTrue(runCatching { Release.parse(it) }.isFailure) }
    }

    @Test fun loadsLatestPublicReleaseWithoutTokens() = runBlocking {
        val client = repo {
            assertEquals("https://api.github.com/repos/jasonguo0606/jrsapp/releases/latest", it.url.toString())
            assertNull(it.header("Authorization"))
            it.reply(json)
        }
        assertEquals(release, client.latest())
    }

    @Test fun resumesAfterNetworkFailureUsingTheOtherOfficialEndpoint() = runBlocking {
        var calls = 0
        val client = repo {
            if (calls++ == 0) {
                assertEquals(release.downloadUrl, it.url.toString())
                part.writeText(data.take(6))
                throw IOException("connection closed after six bytes")
            } else {
                assertEquals(release.retryUrl, it.url.toString())
                assertEquals("bytes=6-", it.header("Range"))
                it.reply(data.drop(6), "bytes 6-${data.lastIndex}/${data.length}")
            }
        }
        val result = client.download(release, dir.root, { true }) {}
        assertEquals(data, result.readText())
        assertEquals(2, calls)
        assertFalse(part.exists())
    }

    @Test fun restartsWhenRangeIsIgnoredAndValidatesCachedFileBeforeReuse() = runBlocking {
        part.writeText("old")
        var calls = 0
        var checks = 0
        val client = repo {
            calls++
            assertEquals("bytes=3-", it.header("Range"))
            it.reply(data)
        }
        repeat(2) {
            val result = client.download(release, dir.root, { checks++; true }) {}
            assertEquals(data, result.readText())
        }
        assertEquals(1, calls)
        assertEquals(2, checks)
    }

    @Test fun wrongRangeCannotCorruptThePartialDownload() = runBlocking {
        part.writeText("sig")
        val result = runCatching {
            repo { it.reply(data.drop(3), "bytes 4-15/16") }.download(release, dir.root, { true }) {}
        }
        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("sig", part.readText())
    }

    @Test fun rejectsBothDigestAndApkIdentityMismatch() = runBlocking {
        val badHash = runCatching {
            repo { it.reply("x".repeat(data.length)) }
                .download(release, dir.root, { error("must check digest first") }) {}
        }
        assertTrue(badHash.exceptionOrNull() is InvalidUpdate)
        assertFalse(part.exists())
        val badIdentity = runCatching {
            repo { it.reply(data) }.download(release, dir.root, { false }) {}
        }
        assertTrue(badIdentity.exceptionOrNull() is InvalidUpdate)
        assertTrue(dir.root.walk().none { it.extension == "apk" })
    }

    private val giteeJson get() = """
        {"tag_name":"1.10.0","prerelease":false,"body":"改进播放\r\n\r\nJRS-APK: ${data.length} $digest\r\n",
          "assets":[{"name":"jrskan-1.10.0.apk","browser_download_url":
          "https://gitee.com/jrs/downloads/releases/download/1.10.0/jrskan-1.10.0.apk"}]}
    """.trimIndent()

    @Test fun giteeChecksAndDownloadsNeverContactGitHub() = runBlocking {
        val calls = mutableListOf<String>()
        val mock = OkHttpClient.Builder().addInterceptor {
            val request = it.request()
            calls += request.url.toString()
            assertNull(request.header("Authorization"))
            request.reply(if (calls.size == 1) giteeJson else data)
        }.build()
        val client = AppUpdateRepository("jrs/downloads", mock)
        val info = checkNotNull(client.latest())
        assertEquals("改进播放", info.notes)
        assertEquals(digest, info.sha256)
        assertEquals(data.length.toLong(), info.size)
        assertEquals(info.downloadUrl, info.retryUrl)
        assertEquals(data, client.download(info, dir.root, { true }) {}.readText())
        assertEquals(listOf("https://gitee.com/api/v5/repos/jrs/downloads/releases/latest",
            "https://gitee.com/jrs/downloads/releases/download/1.10.0/jrskan-1.10.0.apk"), calls)
    }

    @Test fun newPublicGiteeRepositoryHasNoRelease() = runBlocking {
        val calls = mutableListOf<String>()
        val releases = "https://gitee.com/api/v5/repos/jrs/downloads/releases"
        val client = repo("jrs/downloads") {
            calls += it.url.toString()
            assertNull(it.header("Authorization"))
            assertEquals("application/json", it.header("Accept"))
            if (calls.size == 1) it.reply("""{"message":"404 Not Found"}""").newBuilder().code(404).build()
            else it.reply("[]")
        }
        assertNull(client.latest())
        assertEquals(listOf("$releases/latest", releases), calls)
    }

    @Test fun inaccessibleOrInconsistentGiteeRepositoryIsAnError() = runBlocking {
        for ((code, body) in listOf(404 to "[]", 403 to "[]", 200 to "{}", 200 to "[$giteeJson]")) {
            val client = repo("jrs/downloads") {
                if (it.url.encodedPath.endsWith("/latest")) it.reply("").newBuilder().code(404).build()
                else it.reply(body).newBuilder().code(code).build()
            }
            assertTrue(runCatching { client.latest() }.isFailure)
        }
    }

    @Test fun serverFailureDoesNotTriggerEmptyListCheck() = runBlocking {
        var requests = 0
        val client = repo("jrs/downloads") {
            requests++
            it.reply("").newBuilder().code(503).build()
        }
        assertTrue(runCatching { client.latest() }.exceptionOrNull() is IOException)
        assertEquals(1, requests)
    }

    @Test fun giteeRequiresMatchingOwnerAndIntegrityMetadata() {
        listOf(giteeJson.replace(digest, "bad"), giteeJson.replace("jrs/downloads", "other/downloads"),
            giteeJson.replace("JRS-APK:", "bad"), giteeJson.replace("https:", "http:")).forEach {
            assertTrue(runCatching { Release.parse(it, "jrs/downloads") }.isFailure)
        }
    }
}
