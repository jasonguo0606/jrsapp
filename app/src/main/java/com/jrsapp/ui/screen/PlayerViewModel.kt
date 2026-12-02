package com.jrsapp.ui.screen

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jrsapp.data.model.DlnaDevice
import com.jrsapp.data.model.PlaybackEvent
import com.jrsapp.data.model.StreamLink
import com.jrsapp.data.model.VideoSource
import com.jrsapp.data.parser.PlaybackPageParser
import com.jrsapp.data.repository.DlnaRepository
import com.jrsapp.data.repository.PlaybackRepository
import com.jrsapp.util.redactedUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerUiState(
    val selectedLineIndex: Int = 0,
    val selectedSubLineIndex: Int = -1,
    val loadingPlaybackPage: Boolean = false,
    val resolvingSource: Boolean = false,
    val subLines: List<StreamLink> = emptyList(),
    val currentSource: VideoSource? = null,
    val webPageUrl: String? = null,
    val resolvedSources: List<VideoSource> = emptyList(),
    val errorMessage: String? = null,
    val dlnaDevices: List<DlnaDevice> = emptyList(),
    val discoveringDevices: Boolean = false,
    val selectedDlnaDevice: DlnaDevice? = null,
    val castingInProgress: Boolean = false,
    val castMessage: String? = null
)

class PlayerViewModel(
    private val event: PlaybackEvent,
    private val playbackRepository: PlaybackRepository = PlaybackRepository(),
    private val dlnaRepository: DlnaRepository
) : ViewModel() {

    private companion object {
        const val TAG = "PlayerViewModel"
    }

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()
    private var playbackRequestId = 0
    private var autoFallbackEnabled = false
    private var recoveryAttempted = false

    init {
        if (event is PlaybackEvent.Basketball) loadLinePage(0)
    }

    fun playChannel() {
        val state = _uiState.value
        if (event is PlaybackEvent.Videoland && state.currentSource == null && !state.resolvingSource) {
            resolvePrimaryLineDirectly(0, PlaybackEvent.Videoland.PAGE_URL)
        }
    }

    fun leaveChannel() {
        if (event is PlaybackEvent.Videoland) {
            ++playbackRequestId
            _uiState.value = PlayerUiState()
        }
    }

    fun discoverDevices() {
        if (_uiState.value.discoveringDevices) return
        _uiState.value = _uiState.value.copy(
            discoveringDevices = true,
            castMessage = null
        )
        viewModelScope.launch {
            dlnaRepository.discoverDevices()
                .onSuccess { devices ->
                    _uiState.value = _uiState.value.copy(
                        discoveringDevices = false,
                        dlnaDevices = devices,
                        castMessage = if (devices.isEmpty()) "未发现可用投屏设备，请确认电视与手机在同一 Wi-Fi" else null
                    )
                }
                .onFailure { throwable ->
                    _uiState.value = _uiState.value.copy(
                        discoveringDevices = false,
                        castMessage = throwable.message ?: "搜索投屏设备失败"
                    )
                }
        }
    }

    fun castToDevice(device: DlnaDevice) {
        val source = _uiState.value.currentSource
        if (source == null) {
            _uiState.value = _uiState.value.copy(
                castMessage = "当前还没有可投屏的视频源"
            )
            return
        }

        _uiState.value = _uiState.value.copy(
            castingInProgress = true,
            castMessage = null
        )
        viewModelScope.launch {
            dlnaRepository.startCasting(
                device = device,
                source = source,
                title = event.title
            ).onSuccess {
                _uiState.value = _uiState.value.copy(
                    selectedDlnaDevice = device,
                    castingInProgress = false,
                    castMessage = "正在投屏到 ${device.friendlyName}"
                )
            }.onFailure { throwable ->
                _uiState.value = _uiState.value.copy(
                    castingInProgress = false,
                    castMessage = throwable.message ?: "投屏失败"
                )
            }
        }
    }

    fun stopCasting() {
        val device = _uiState.value.selectedDlnaDevice ?: return
        _uiState.value = _uiState.value.copy(
            castingInProgress = true,
            castMessage = null
        )
        viewModelScope.launch {
            dlnaRepository.stopCasting(device)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        selectedDlnaDevice = null,
                        castingInProgress = false,
                        castMessage = "已停止投屏"
                    )
                }
                .onFailure { throwable ->
                    _uiState.value = _uiState.value.copy(
                        castingInProgress = false,
                        castMessage = throwable.message ?: "停止投屏失败"
                    )
                }
        }
    }

    fun clearCastMessage() {
        _uiState.value = _uiState.value.copy(castMessage = null)
    }

    fun selectLine(index: Int) {
        if (index == _uiState.value.selectedLineIndex) return
        loadLinePage(index)
    }

    fun selectSubLine(index: Int) {
        val state = _uiState.value
        if (index == state.selectedSubLineIndex && (state.resolvingSource || state.currentSource != null || state.webPageUrl != null)) return
        resolveSubLine(index, allowFallback = false)
    }

    fun retry() {
        if (event is PlaybackEvent.Videoland) {
            playChannel()
        } else if (_uiState.value.subLines.isNotEmpty()) {
            val index = if (autoFallbackEnabled) 0 else _uiState.value.selectedSubLineIndex.coerceAtLeast(0)
            resolveSubLine(index, allowFallback = autoFallbackEnabled)
        } else {
            loadLinePage(_uiState.value.selectedLineIndex)
        }
    }

    fun onWebPlayerSource(pageUrl: String, encryptedUrl: String) {
        if (_uiState.value.webPageUrl != pageUrl) return
        val source = PlaybackPageParser.extractVideoSources("", encryptedUrl)
            .firstOrNull()
            ?.copy(referer = null)
        if (source == null) {
            _uiState.value = _uiState.value.copy(webPageUrl = null)
            tryNextSubLine("当前线路未解析到可播放视频源")
            return
        }
        Log.d(TAG, "web player resolved host=${runCatching { java.net.URI(source.url).host }.getOrNull()}")
        _uiState.value = _uiState.value.copy(
            resolvingSource = false,
            webPageUrl = null,
            currentSource = source,
            resolvedSources = listOf(source)
        )
    }

    fun onWebPlayerTimeout(pageUrl: String) {
        if (_uiState.value.webPageUrl != pageUrl) return
        _uiState.value = _uiState.value.copy(webPageUrl = null)
        tryNextSubLine("当前线路获取播放地址超时")
    }

    fun onPlaybackError(source: VideoSource) {
        val state = _uiState.value
        if (state.currentSource?.url != source.url) return

        if (!recoveryAttempted) {
            val pageUrl = state.subLines.getOrNull(state.selectedSubLineIndex)?.url
                ?: event.lines.getOrNull(state.selectedLineIndex)?.url
            if (pageUrl != null) {
                recoveryAttempted = true
                val requestId = ++playbackRequestId
                _uiState.value = state.copy(
                    resolvingSource = true,
                    currentSource = null,
                    resolvedSources = emptyList(),
                    errorMessage = null
                )
                viewModelScope.launch {
                    playbackRepository.resolveVideoSources(pageUrl)
                        .onSuccess { sources ->
                            if (requestId != playbackRequestId) return@onSuccess
                            if (sources.isEmpty()) {
                                tryNextSubLine("当前线路视频连接失败，请重试或切换线路")
                            } else {
                                applyResolvedSources(
                                    index = state.selectedSubLineIndex,
                                    label = "recovery",
                                    url = pageUrl,
                                    sources = sources
                                )
                            }
                        }
                        .onFailure {
                            if (requestId != playbackRequestId) return@onFailure
                            tryNextSubLine("当前线路视频连接失败，请重试或切换线路")
                        }
                }
                return
            }
        }

        val nextSource = state.resolvedSources
            .dropWhile { it.url != source.url }
            .drop(1)
            .firstOrNull()
        if (nextSource != null) {
            _uiState.value = state.copy(currentSource = nextSource)
            recastIfNeeded(state.selectedDlnaDevice, nextSource)
        } else {
            tryNextSubLine("当前线路视频连接失败，请重试或切换线路")
        }
    }

    private fun tryNextSubLine(message: String) {
        val state = _uiState.value
        val nextIndex = state.selectedSubLineIndex + 1
        if (autoFallbackEnabled && state.selectedSubLineIndex >= 0 && nextIndex < state.subLines.size) {
            resolveSubLine(nextIndex, allowFallback = true)
        } else {
            _uiState.value = state.copy(
                resolvingSource = false,
                currentSource = null,
                webPageUrl = null,
                errorMessage = if (event is PlaybackEvent.Videoland) "纬来体育暂时无法播放，请重试" else message
            )
        }
    }

    private fun loadLinePage(index: Int) {
        val requestId = ++playbackRequestId
        recoveryAttempted = false
        val line = event.lines.getOrNull(index)
        Log.d(TAG, "loadLinePage index=$index line=${line?.label} url=${redactedUrl(line?.url)}")
        _uiState.value = _uiState.value.copy(
            selectedLineIndex = index,
            selectedSubLineIndex = -1,
            loadingPlaybackPage = true,
            resolvingSource = false,
            subLines = emptyList(),
            currentSource = null,
            webPageUrl = null,
            resolvedSources = emptyList(),
            errorMessage = null
        )

        if (line == null) {
            _uiState.value = _uiState.value.copy(
                loadingPlaybackPage = false,
                errorMessage = "未找到对应直播线路"
            )
            return
        }

        viewModelScope.launch {
            playbackRepository.loadPlaybackPage(line.url)
                .onSuccess { page ->
                    if (requestId != playbackRequestId) return@onSuccess
                    Log.d(TAG, "loadLinePage success index=$index subLines=${page.subLines.map { it.label }}")
                    if (page.subLines.isEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            loadingPlaybackPage = false
                        )
                        if (page.hasFilteredCommentary) {
                            _uiState.value = _uiState.value.copy(
                                errorMessage = "当前比赛没有可用的非主播解说线路"
                            )
                        } else {
                            resolvePrimaryLineDirectly(index, line.url)
                        }
                    } else {
                        _uiState.value = _uiState.value.copy(
                            loadingPlaybackPage = false,
                            subLines = page.subLines,
                            selectedSubLineIndex = 0
                        )
                        resolveSubLine(0, allowFallback = true)
                    }
                }
                .onFailure { throwable ->
                    if (requestId != playbackRequestId) return@onFailure
                    Log.e(TAG, "loadLinePage failure index=$index url=${redactedUrl(line.url)} (${throwable.javaClass.simpleName})")
                    _uiState.value = _uiState.value.copy(
                        loadingPlaybackPage = false,
                        errorMessage = throwable.message ?: "加载线路页面失败"
                    )
                }
        }
    }

    private fun resolvePrimaryLineDirectly(index: Int, url: String) {
        val requestId = ++playbackRequestId
        recoveryAttempted = false
        Log.d(TAG, "resolvePrimaryLineDirectly index=$index url=${redactedUrl(url)}")
        _uiState.value = _uiState.value.copy(
            resolvingSource = true,
            currentSource = null,
            webPageUrl = null,
            resolvedSources = emptyList(),
            errorMessage = null
        )

        viewModelScope.launch {
            playbackRepository.resolveVideoSources(url)
                .onSuccess { sources ->
                    if (requestId != playbackRequestId) return@onSuccess
                    applyResolvedSources(index = index, label = "primary", url = url, sources = sources)
                }
                .onFailure { throwable ->
                    if (requestId != playbackRequestId) return@onFailure
                    Log.e(TAG, "resolvePrimaryLineDirectly failure index=$index url=${redactedUrl(url)} (${throwable.javaClass.simpleName})")
                    _uiState.value = _uiState.value.copy(
                        resolvingSource = false,
                        errorMessage = throwable.message ?: "解析播放源失败"
                    )
                }
        }
    }

    private fun resolveSubLine(index: Int, allowFallback: Boolean) {
        val requestId = ++playbackRequestId
        autoFallbackEnabled = allowFallback
        recoveryAttempted = false
        val subLine = _uiState.value.subLines.getOrNull(index)
        Log.d(TAG, "resolveSubLine index=$index line=${subLine?.label} url=${redactedUrl(subLine?.url)}")
        _uiState.value = _uiState.value.copy(
            selectedSubLineIndex = index,
            resolvingSource = true,
            currentSource = null,
            webPageUrl = null,
            resolvedSources = emptyList(),
            errorMessage = null
        )

        if (subLine == null) {
            _uiState.value = _uiState.value.copy(
                resolvingSource = false,
                errorMessage = "未找到对应直播线路"
            )
            return
        }

        if (isWebPlayerPage(subLine.url)) {
            _uiState.value = _uiState.value.copy(
                webPageUrl = subLine.url
            )
            return
        }

        viewModelScope.launch {
            playbackRepository.resolveVideoSources(subLine.url)
                .onSuccess { sources ->
                    if (requestId != playbackRequestId) return@onSuccess
                    applyResolvedSources(index = index, label = subLine.label, url = subLine.url, sources = sources)
                }
                .onFailure { throwable ->
                    if (requestId != playbackRequestId) return@onFailure
                    Log.e(TAG, "resolveSubLine failure index=$index url=${redactedUrl(subLine.url)} (${throwable.javaClass.simpleName})")
                    tryNextSubLine(throwable.message ?: "解析播放源失败")
                }
        }
    }

    private fun applyResolvedSources(
        index: Int,
        label: String,
        url: String,
        sources: List<VideoSource>
    ) {
        Log.d(TAG, "resolve success index=$index label=$label url=${redactedUrl(url)} sources=${sources.map { redactedUrl(it.url) }}")
        if (sources.isEmpty() && _uiState.value.subLines.isNotEmpty()) {
            Log.d(TAG, "resolve empty sources index=$index label=$label")
            tryNextSubLine("高清线路没有可播放视频源，请稍后重试")
            return
        }
        _uiState.value = if (sources.isEmpty()) {
            _uiState.value.copy(resolvingSource = false, errorMessage = "当前线路未解析到可播放视频源")
        } else {
            _uiState.value.copy(
                resolvingSource = false,
                currentSource = sources.first(),
                webPageUrl = null,
                resolvedSources = sources
            ).also { state ->
                recastIfNeeded(state.selectedDlnaDevice, sources.first())
            }
        }
    }

    private fun isWebPlayerPage(url: String): Boolean {
        val path = runCatching { java.net.URI(url).path.orEmpty().lowercase() }.getOrDefault("")
        return path.startsWith("/play/vxt/") || path.startsWith("/play/txf/")
    }

    private fun recastIfNeeded(device: DlnaDevice?, source: VideoSource) {
        if (device == null) return
        _uiState.value = _uiState.value.copy(
            castingInProgress = true,
            castMessage = "线路已切换，正在重新投屏到 ${device.friendlyName}"
        )
        viewModelScope.launch {
            dlnaRepository.startCasting(
                device = device,
                source = source,
                title = event.title
            ).onSuccess {
                _uiState.value = _uiState.value.copy(
                    castingInProgress = false,
                    castMessage = "正在投屏到 ${device.friendlyName}"
                )
            }.onFailure { throwable ->
                _uiState.value = _uiState.value.copy(
                    selectedDlnaDevice = null,
                    castingInProgress = false,
                    castMessage = throwable.message ?: "重新投屏失败"
                )
            }
        }
    }
}

class PlayerViewModelFactory(
    private val event: PlaybackEvent,
    private val dlnaRepository: DlnaRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return PlayerViewModel(
            event = event,
            dlnaRepository = dlnaRepository
        ) as T
    }
}
