package com.jrsapp.ui.screen

import android.os.Looper
import com.jrsapp.data.model.Match
import com.jrsapp.data.model.PlaybackEvent
import com.jrsapp.data.model.StreamLink
import com.jrsapp.data.repository.DlnaRepository
import com.jrsapp.data.repository.PlaybackRepository
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PlayerViewModelTest {
    private fun match(id: String) = Match(id, "NBA", "10:00", id, "", "B", "", "", false,
        listOf(StreamLink("线路 1", "https://sportsteam.example/play/steam$id.html"),
            StreamLink("线路 2", "https://sportsteam.example/play/steam404.html")))

    private val entered = CountDownLatch(1)
    private val release = CountDownLatch(1)
    private val finished = CountDownLatch(1)
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        if (path.endsWith("steam2.html")) {
            entered.countDown()
            release.await(4, TimeUnit.SECONDS)
            finished.countDown()
        }
        val code = if (path.endsWith("steam404.html")) 404 else 200
        val body = when {
            path.endsWith("steam8.html") -> """<a data-play="/play/vxt/?id=8">中文高清</a>"""
            path.endsWith("steam9.html") -> """<a data-play="/play/pao/?id=1">高清</a>
                <a data-play="/play/pao/?id=2">原声</a>"""
            else -> """<video src="https://cdn.example/live/test.m3u8"></video>"""
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(code).message("test").body(body.toResponseBody()).build()
    }.build()

    private fun player(vararg ids: String, active: Boolean = true): PlayerViewModel {
        val lines = ids.mapIndexed { index, id -> match(id).streamUrls.first().copy(label = "线路 ${index + 1}") }
        val event = PlaybackEvent.Basketball(match(ids.first()).copy(streamUrls = lines))
        return PlayerViewModel(event, PlaybackRepository(client),
            DlnaRepository(RuntimeEnvironment.getApplication()), initiallyActive = active)
    }

    private fun start(): PlayerViewModel {
        val vm = player("1", "404")
        await { vm.uiState.value.target.source != null }
        vm.onFirstFrame(vm.uiState.value.target.attempt)
        return vm
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(8)
        }
        assertTrue(condition())
    }

    @Test fun latestChannelWinsEvenWhenSameMediaUrlAndOldRequestFinishesLate() {
        val vm = start()
        val original = vm.uiState.value.confirmed!!
        vm.switchMatch(match("2"))
        try {
            await { entered.count == 0L }
            assertEquals(original, vm.uiState.value.display)
            vm.switchMatch(match("3"))
            await { vm.uiState.value.target.source != null }
            assertEquals(original, vm.uiState.value.confirmed)
            vm.onPlaybackError(original.attempt)
            vm.onFirstFrame(original.attempt)
            vm.onFirstFrame(vm.uiState.value.target.attempt)
        } finally {
            release.countDown()
        }
        await { finished.count == 0L && client.dispatcher.runningCallsCount() == 0 }
        assertEquals("3", vm.uiState.value.confirmed?.match?.id)
        assertEquals("1", vm.uiState.value.previousMatch?.id)
        assertFalse(vm.uiState.value.switching)
    }

    @Test fun failedLineAndMissingFirstFrameRestoreLastWorkingSelection() {
        val vm = start()
        val original = vm.uiState.value.confirmed!!
        vm.selectLine(1)
        await { vm.uiState.value.notice != null }
        assertEquals(original, vm.uiState.value.target)
        assertNull(vm.uiState.value.errorMessage)
        vm.switchMatch(match("3"))
        await { vm.uiState.value.target.source != null }
        val delayed = vm.uiState.value.target.attempt
        vm.onPlaybackError(delayed, firstFrameTimeout = true)
        vm.onFirstFrame(delayed)
        assertEquals(original, vm.uiState.value.target)
        assertNull(vm.uiState.value.previousMatch)
    }

    @Test fun staleWebCallbackCannotResolveANewerRequestForTheSamePage() {
        val vm = start()
        vm.switchMatch(match("8"))
        await { vm.uiState.value.webRequest != null }
        val first = vm.uiState.value.webRequest!!
        val staleAttempt = vm.uiState.value.target.attempt
        vm.cancelSwitch()
        vm.switchMatch(match("8"))
        await { vm.uiState.value.webRequest != null }
        val second = vm.uiState.value.webRequest!!
        assertNotEquals(first, second)
        vm.onPlaybackError(staleAttempt, firstFrameTimeout = true)
        vm.onWebPlayerSource(first, "https://cdn.example/stale.m3u8")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(second, vm.uiState.value.webRequest)
        vm.cancelSwitch()
        assertNull(vm.uiState.value.webRequest)
    }

    @Test fun manualSelectionAndAutomaticModeAreIndependentOfDisplayedFrame() {
        val vm = start()
        vm.switchMatch(match("9"))
        await { vm.uiState.value.target.source != null }
        vm.onFirstFrame(vm.uiState.value.target.attempt)
        vm.selectSubLine(1)
        await { vm.uiState.value.target.source != null }
        assertEquals(0, vm.uiState.value.confirmed?.sub)
        assertEquals(1, vm.uiState.value.target.sub)
        assertFalse(vm.uiState.value.target.automatic)
        vm.onFirstFrame(vm.uiState.value.target.attempt)
        vm.selectAuto()
        assertTrue(vm.uiState.value.confirmed!!.automatic)
        assertEquals(1, vm.uiState.value.confirmed?.sub)
    }

    @Test fun badPrimaryPageIsSkippedAndOnlyFirstFrameCommitsTheBackup() {
        val vm = player("404", "404", "3")
        await { vm.uiState.value.target.source != null }
        val ready = vm.uiState.value
        assertEquals(2, ready.target.line)
        assertNull(ready.confirmed)
        assertNotNull(ready.recoveryMessage)
        vm.onFirstFrame(ready.target.attempt)
        assertEquals(2, vm.uiState.value.confirmed?.line)
        assertNull(vm.uiState.value.recoveryMessage)
    }

    @Test fun retriesOnceThenExhaustsSubLinesBeforeChangingPrimaryAndStops() {
        val vm = player("9", "3", "404")
        val routes = listOf(0 to 0, 0 to 0, 0 to 1, 0 to 1, 1 to -1, 1 to -1)
        for (route in routes) {
            await { vm.uiState.value.target.source != null }
            val target = vm.uiState.value.target
            assertEquals(route, target.line to target.sub)
            vm.onFirstFrame(target.attempt)
            vm.onPlaybackError(target.attempt)
            vm.onPlaybackError(target.attempt)
        }
        await { vm.uiState.value.errorMessage != null }
        assertNull(vm.uiState.value.confirmed)
        assertNull(vm.uiState.value.display)
        assertNull(vm.uiState.value.recoveryMessage)
    }

    @Test fun manualMainDoesNotSilentlyChangeEvenWhenOtherLinesWork() {
        val vm = player("1", "3")
        await { vm.uiState.value.target.source != null }
        vm.selectLine(1)
        repeat(2) {
            await { vm.uiState.value.target.source != null }
            val selected = vm.uiState.value.target
            assertFalse(selected.automatic)
            vm.onFirstFrame(selected.attempt)
            vm.onPlaybackError(selected.attempt)
        }
        await { vm.uiState.value.errorMessage != null }
        assertEquals(1, vm.uiState.value.target.line)
        vm.selectAuto()
        await { vm.uiState.value.target.source != null }
        assertTrue(vm.uiState.value.target.automatic)
    }

    @Test fun offlineAndBackgroundDoNotConsumeRetriesOrReplaceAHealthyStream() {
        val vm = player("1", "3", active = false)
        vm.setPlaybackEnvironment(playing = true, connected = false)
        assertTrue(vm.uiState.value.waitingForNetwork)
        assertNull(vm.uiState.value.target.source)
        vm.setPlaybackEnvironment(playing = true, connected = true)
        await { vm.uiState.value.target.source != null }
        val attempt = vm.uiState.value.target.attempt
        vm.onFirstFrame(attempt)
        vm.setPlaybackEnvironment(playing = true, connected = false)
        vm.setPlaybackEnvironment(playing = true, connected = true)
        assertEquals(attempt, vm.uiState.value.target.attempt)
        vm.setPlaybackEnvironment(playing = false, connected = true)
        vm.onPlaybackError(attempt)
        assertEquals(attempt, vm.uiState.value.confirmed?.attempt)
        vm.setPlaybackEnvironment(playing = true, connected = false)
        vm.onPlaybackError(attempt)
        assertNull(vm.uiState.value.display)
        assertTrue(vm.uiState.value.failedUrls.isEmpty())
        vm.setPlaybackEnvironment(playing = false, connected = true)
        assertNull(vm.uiState.value.target.source)
        vm.setPlaybackEnvironment(playing = true, connected = true)
        await { vm.uiState.value.target.source != null }
        val after = vm.uiState.value
        assertFalse(after.waitingForNetwork)
        assertFalse(after.target.recovered)
        assertEquals(0, after.target.line)
        assertNotEquals(attempt, after.target.attempt)
    }

    @Test fun healthyPlaybackEarnsANewReconnectAndOldCallbacksCannotResetIt() {
        val vm = start()
        val first = vm.uiState.value.target.attempt
        vm.onPlaybackError(first)
        await { vm.uiState.value.target.source != null }
        val second = vm.uiState.value.target.attempt
        vm.onFirstFrame(second)
        vm.onPlaybackStable(first)
        assertTrue(vm.uiState.value.target.recovered)
        vm.onPlaybackStable(second)
        assertFalse(vm.uiState.value.target.recovered)
        vm.onPlaybackError(second)
        await { vm.uiState.value.target.source != null }
        assertEquals(0, vm.uiState.value.target.line)
        assertTrue(vm.uiState.value.target.recovered)
    }

    @Test fun goingOfflineCancelsLookupAndStaleWebResultCannotWinOnReconnect() {
        val vm = player("8", "3")
        await { vm.uiState.value.webRequest != null }
        val web = vm.uiState.value.webRequest!!
        vm.setPlaybackEnvironment(playing = true, connected = false)
        assertNull(vm.uiState.value.webRequest)
        vm.setPlaybackEnvironment(playing = true, connected = true)
        await { vm.uiState.value.webRequest != null }
        val replacement = vm.uiState.value.webRequest
        assertNotEquals(web, replacement)
        vm.onWebPlayerSource(web, "https://cdn.example/late.m3u8")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(replacement, vm.uiState.value.webRequest)
        vm.setPlaybackEnvironment(playing = false, connected = true)
    }

    @Test fun firstFrameTimeoutSkipsASecondWaitWhenABackupExists() {
        val vm = player("1", "3")
        await { vm.uiState.value.target.source != null }
        val old = vm.uiState.value.target.attempt
        vm.onPlaybackError(old, firstFrameTimeout = true)
        await { vm.uiState.value.target.source != null }
        vm.onFirstFrame(old)
        assertNull(vm.uiState.value.confirmed)
        assertEquals(1, vm.uiState.value.target.line)
        assertFalse(vm.uiState.value.target.recovered)
    }

    @Test fun firstFrameTimeoutOnTheOnlyRouteRetriesJustOnce() {
        val vm = player("1")
        repeat(2) {
            await { vm.uiState.value.target.source != null }
            vm.onPlaybackError(vm.uiState.value.target.attempt, firstFrameTimeout = true)
        }
        assertNotNull(vm.uiState.value.errorMessage)
    }
}
