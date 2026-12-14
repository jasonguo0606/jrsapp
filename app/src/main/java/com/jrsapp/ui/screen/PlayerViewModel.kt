package com.jrsapp.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jrsapp.data.model.DlnaDevice
import com.jrsapp.data.model.Match
import com.jrsapp.data.model.PlaybackEvent
import com.jrsapp.data.model.StreamLink
import com.jrsapp.data.model.VideoSource
import com.jrsapp.data.parser.PlaybackPageParser
import com.jrsapp.data.repository.DlnaRepository
import com.jrsapp.data.repository.PlaybackRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI

internal data class PlaybackSelection(
    val event: PlaybackEvent,
    val line: Int = 0,
    val subLines: List<StreamLink> = emptyList(),
    val sub: Int = -1,
    val automatic: Boolean = true,
    val sources: List<VideoSource> = emptyList(),
    val attempt: Long = 0,
    val recovered: Boolean = false
) {
    val source get() = sources.firstOrNull()
    val match get() = (event as? PlaybackEvent.Basketball)?.match
    val page get() = subLines.getOrNull(sub) ?: event.lines.getOrNull(line)
    fun resolving() = copy(sources = emptyList(), attempt = 0)
}

internal data class WebRequest(val id: Long, val url: String)

internal data class PlayerUiState(
    val target: PlaybackSelection,
    // A selection becomes current only after the renderer produces its first frame.
    val confirmed: PlaybackSelection? = null,
    val previousMatch: Match? = null,
    val loadingPlaybackPage: Boolean = false,
    val webRequest: WebRequest? = null,
    val errorMessage: String? = null,
    val notice: String? = null,
    val failedUrls: Set<String> = emptySet(),
    val dlnaDevices: List<DlnaDevice> = emptyList(),
    val discoveringDevices: Boolean = false,
    val selectedDlnaDevice: DlnaDevice? = null,
    val castingInProgress: Boolean = false,
    val castMessage: String? = null
) {
    val display get() = if (target.source == null) confirmed else target
    val switching get() = confirmed != null && target.attempt != confirmed.attempt
    val casting get() = selectedDlnaDevice != null
}

internal class PlayerViewModel(
    event: PlaybackEvent,
    private val playbackRepository: PlaybackRepository = PlaybackRepository(),
    private val dlnaRepository: DlnaRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(PlayerUiState(PlaybackSelection(event)))
    val uiState = _uiState.asStateFlow()
    private val state get() = _uiState.value
    private var request: Job? = null
    private var sequence = 0L
    private var webResult: CompletableDeferred<String>? = null

    init { start(state.target, loadPage = event is PlaybackEvent.Basketball) }

    fun switchMatch(match: Match) {
        if (state.casting || state.castingInProgress || state.target.match == null) return
        if (match.id == state.target.match?.id && state.errorMessage == null) return
        val current = state.confirmed
        if (current?.match?.id == match.id) {
            cancelSwitch()
            return
        }
        start(PlaybackSelection(PlaybackEvent.Basketball(match)), loadPage = true)
    }

    fun selectLine(index: Int) {
        val selection = state.target
        if (index !in selection.event.lines.indices || state.castingInProgress) return
        if (index == selection.line && state.errorMessage == null) return
        start(PlaybackSelection(selection.event, line = index), loadPage = true)
    }

    fun selectSubLine(index: Int) {
        val selection = state.target
        if (index !in selection.subLines.indices || state.castingInProgress) return
        if (index == selection.sub && selection.source != null) {
            setAutomatic(false)
            return
        }
        start(selection.copy(sub = index, automatic = false, recovered = false))
    }

    private fun setAutomatic(enabled: Boolean) {
        _uiState.update {
            val target = it.target.copy(automatic = enabled)
            it.copy(target = target, confirmed = if (it.switching) it.confirmed else it.confirmed?.copy(automatic = enabled))
        }
    }

    fun selectAuto() {
        if (state.castingInProgress) return
        if (state.target.source != null) setAutomatic(true) else {
            setAutomatic(true)
            retry()
        }
    }

    fun retry() {
        val target = state.target
        val sub = if (target.automatic && target.subLines.isNotEmpty()) 0 else target.sub
        start(target.copy(sub = sub, recovered = false),
            loadPage = target.match != null && target.subLines.isEmpty())
    }

    fun cancelSwitch() {
        val original = state.confirmed ?: return
        request?.cancel()
        _uiState.update { it.copy(target = original, webRequest = null, loadingPlaybackPage = false, notice = null) }
    }

    fun clearNotice() = _uiState.update { it.copy(notice = null) }

    // Only one resolution job owns the pending selection. Cancellation also closes its HTTP call.
    private fun start(selection: PlaybackSelection, loadPage: Boolean = false) {
        request?.cancel()
        // A second tap while the previous page is loading gets its own timeout as well.
        val initial = selection.resolving().copy(attempt = ++sequence)
        _uiState.update {
            it.copy(target = initial, webRequest = null, loadingPlaybackPage = loadPage,
                errorMessage = null, notice = null)
        }
        request = viewModelScope.launch {
            try {
                var next = initial
                if (loadPage) {
                    val url = initial.page?.url ?: error("未找到对应直播线路")
                    val page = playbackRepository.loadPlaybackPage(url).getOrThrow()
                    if (page.subLines.isEmpty() && page.hasFilteredCommentary) {
                        error("当前比赛没有可用的非主播解说线路")
                    }
                    if (page.subLines.isNotEmpty()) next = next.copy(subLines = page.subLines, sub = 0)
                }
                while (true) {
                    currentCoroutineContext().ensureActive()
                    _uiState.update { it.copy(target = next, loadingPlaybackPage = false, webRequest = null) }
                    val url = next.page?.url ?: error("未找到对应直播线路")
                    try {
                        val sources = resolve(url)
                        currentCoroutineContext().ensureActive()
                        if (sources.isEmpty()) error("当前线路未解析到可播放视频源")
                        activate(next.copy(sources = sources))
                        return@launch
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        markFailed(url)
                        next = next.following() ?: throw e
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                fail(e.message ?: "加载线路失败，请重试或换线")
            }
        }
    }

    private fun PlaybackSelection.following(): PlaybackSelection? =
        if (automatic && sub >= 0 && sub + 1 < subLines.size)
            copy(sub = sub + 1, recovered = false) else null

    private suspend fun resolve(url: String): List<VideoSource> {
        val path = runCatching { URI(url).path.orEmpty().lowercase() }.getOrDefault("")
        if (!path.startsWith("/play/vxt/") && !path.startsWith("/play/txf/")) {
            return playbackRepository.resolveVideoSources(url).getOrThrow()
        }
        val result = CompletableDeferred<String>()
        val web = WebRequest(++sequence, url)
        webResult = result
        _uiState.update { it.copy(webRequest = web) }
        try {
            val encrypted = withTimeoutOrNull(15_000) { result.await() } ?: error("当前线路获取播放地址超时")
            return PlaybackPageParser.extractVideoSources("", encrypted).take(1).map { it.copy(referer = null) }
        } finally {
            if (webResult === result) webResult = null
        }
    }

    fun onWebPlayerSource(web: WebRequest, encrypted: String) {
        if (state.webRequest == web) webResult?.complete(encrypted)
    }

    private fun activate(selection: PlaybackSelection) {
        val target = selection.copy(attempt = ++sequence)
        _uiState.update { it.copy(target = target, webRequest = null, loadingPlaybackPage = false) }
        state.selectedDlnaDevice?.let { device -> sendToDevice(device, target, recast = true) }
    }

    fun onFirstFrame(attempt: Long) {
        confirmSelection(attempt)
    }

    private fun confirmSelection(attempt: Long) {
        val selection = state.target
        if (attempt != selection.attempt || selection.source == null || state.confirmed?.attempt == attempt) return
        _uiState.update { old ->
            val previous = old.confirmed?.match?.takeIf { it.id != selection.match?.id }
            old.copy(confirmed = selection, previousMatch = previous ?: old.previousMatch,
                failedUrls = old.failedUrls - selection.page?.url.orEmpty(),
                notice = if (previous != null) selection.event.title else old.notice)
        }
    }

    fun onPlaybackError(attempt: Long) {
        val selection = state.target
        if (attempt != selection.attempt || selection.source == null) return
        // A failed current stream is no longer a viable rollback destination.
        if (state.confirmed?.attempt == attempt) _uiState.update { it.copy(confirmed = null) }
        when {
            !selection.recovered -> start(selection.copy(recovered = true))
            selection.sources.size > 1 -> activate(selection.copy(sources = selection.sources.drop(1)))
            else -> {
                selection.page?.let { markFailed(it.url) }
                selection.following()?.let { start(it) } ?: fail("当前线路视频连接失败，请重试或切换线路")
            }
        }
    }

    fun onSwitchTimeout(attempt: Long) {
        if (state.switching && state.target.attempt == attempt) {
            request?.cancel()
            fail("切换超时")
        }
    }

    private fun markFailed(url: String) = _uiState.update { it.copy(failedUrls = it.failedUrls + url) }

    private fun fail(message: String) {
        val old = state.confirmed
        state.target.page?.let { markFailed(it.url) }
        _uiState.update {
            it.copy(target = old ?: it.target.resolving(), webRequest = null, loadingPlaybackPage = false,
                notice = if (old != null) "切换失败，已返回原线路" else null,
                errorMessage = when {
                    old != null -> null
                    it.target.event is PlaybackEvent.Videoland -> "纬来体育暂时无法播放，请重试"
                    else -> message
                })
        }
    }

    fun discoverDevices() {
        if (state.discoveringDevices) return
        _uiState.update { it.copy(discoveringDevices = true, castMessage = null) }
        viewModelScope.launch {
            val result = dlnaRepository.discoverDevices()
            val devices = result.getOrDefault(emptyList())
            _uiState.update {
                it.copy(discoveringDevices = false, dlnaDevices = devices,
                    castMessage = result.exceptionOrNull()?.message ?:
                        if (devices.isEmpty()) "未发现可用投屏设备，请确认电视与手机在同一 Wi-Fi" else null)
            }
        }
    }

    fun castToDevice(device: DlnaDevice) {
        if (state.castingInProgress || state.switching || state.target.source == null) {
            _uiState.update { it.copy(castMessage = "请等待当前线路加载完成") }
            return
        }
        sendToDevice(device, state.target, recast = false)
    }

    private fun sendToDevice(device: DlnaDevice, target: PlaybackSelection, recast: Boolean) {
        val source = target.source ?: return
        _uiState.update { it.copy(castingInProgress = true, castMessage = null) }
        viewModelScope.launch {
            val result = dlnaRepository.startCasting(device, source, target.event.title)
            _uiState.update {
                if (result.isSuccess) it.copy(selectedDlnaDevice = device, castingInProgress = false,
                    castMessage = "正在投屏到 ${device.friendlyName}")
                else it.copy(selectedDlnaDevice = if (recast) null else it.selectedDlnaDevice,
                    castingInProgress = false, castMessage = result.exceptionOrNull()?.message ?: "投屏失败")
            }
            // A receiver has no local renderer. Commit its selection on command acknowledgement.
            if (result.isSuccess && recast) confirmSelection(target.attempt)
        }
    }

    fun stopCasting() {
        val device = state.selectedDlnaDevice ?: return
        if (state.castingInProgress) return
        _uiState.update { it.copy(castingInProgress = true, castMessage = null) }
        viewModelScope.launch {
            val result = dlnaRepository.stopCasting(device)
            _uiState.update {
                if (result.isSuccess) it.copy(selectedDlnaDevice = null, castingInProgress = false, castMessage = "已停止投屏")
                else it.copy(castingInProgress = false, castMessage = result.exceptionOrNull()?.message ?: "停止投屏失败")
            }
        }
    }

    fun clearCastMessage() = _uiState.update { it.copy(castMessage = null) }
}

internal class PlayerViewModelFactory(
    private val event: PlaybackEvent,
    private val dlnaRepository: DlnaRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        PlayerViewModel(event, dlnaRepository = dlnaRepository) as T
}
