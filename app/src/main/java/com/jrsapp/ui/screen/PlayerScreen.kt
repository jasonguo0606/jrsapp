package com.jrsapp.ui.screen

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.media3.ui.AspectRatioFrameLayout
import com.jrsapp.data.model.Match
import com.jrsapp.data.model.VideoSource
import com.jrsapp.data.repository.DlnaRepository
import java.io.ByteArrayInputStream
import kotlinx.coroutines.delay

private const val PLAYER_TAG = "NativePlayer"

private val PBgBase    = Color(0xFF030303)
private val PBgCard    = Color(0xFF0C0C0C)
private val PBdrCard   = Color(0xFF242424)
private val PBdrLive   = Color(0xFF2A1A00)
private val PDivider   = Color(0xFF242424)
private val PAmber     = Color(0xFFF5A623)
private val PTextTeam  = Color(0xFFF2F2F2)
private val PTextSub   = Color(0xFF929292)
private val PTextStream = Color(0xFF4FC3F7)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    match: Match,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val dlnaRepository = remember(context) { DlnaRepository(context) }
    val viewModel: PlayerViewModel = viewModel(
        key = match.id,
        factory = PlayerViewModelFactory(match, dlnaRepository)
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val player = rememberNativePlayer(uiState.currentSource, viewModel::onPlaybackError)
    val webView = remember(context, uiState.webPageUrl) {
        uiState.webPageUrl?.let { url ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val uri = request?.url ?: return null
                        if (uri.path?.endsWith("/paps.html", ignoreCase = true) != true ||
                            uri.getQueryParameter("id").isNullOrBlank()
                        ) return null
                        Log.d(PLAYER_TAG, "web player handoff host=${uri.host}")
                        view?.post { viewModel.onWebPlayerSource(url, uri.toString()) }
                        return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                }
                webChromeClient = WebChromeClient()
                setBackgroundColor(android.graphics.Color.BLACK)
                loadUrl(url)
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(uiState.webPageUrl) {
        uiState.webPageUrl?.let { pageUrl ->
            delay(15000)
            viewModel.onWebPlayerTimeout(pageUrl)
        }
    }
    DisposableEffect(webView, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> webView?.onPause()
                Lifecycle.Event.ON_RESUME -> webView?.onResume()
                else -> Unit
            }
        }
        if (webView != null) lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView?.let {
                (it.parent as? ViewGroup)?.removeView(it)
                it.stopLoading()
                it.destroy()
            }
        }
    }
    var userPaused by remember(player) { mutableStateOf(false) }
    val isFullscreenState = rememberSaveable { mutableStateOf(false) }
    val isFullscreen = isFullscreenState.value
    val activity = context.findActivity()
    var showCastDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.castMessage) {
        if (uiState.castMessage != null) {
            delay(2200)
            viewModel.clearCastMessage()
        }
    }

    DisposableEffect(activity, isFullscreen) {
        activity?.requestedOrientation =
            if (isFullscreen) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (isFullscreen) {
            activity?.enterImmersiveMode()
        } else {
            activity?.exitImmersiveMode()
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            activity?.exitImmersiveMode()
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreenState.value = false
        } else {
            onBack()
        }
    }

    if (showCastDialog) {
        CastDeviceDialog(
            devices = uiState.dlnaDevices,
            discovering = uiState.discoveringDevices,
            currentDevice = uiState.selectedDlnaDevice?.friendlyName,
            onDismiss = { showCastDialog = false },
            onRefresh = viewModel::discoverDevices,
            onSelect = { device ->
                viewModel.castToDevice(device)
                showCastDialog = false
            }
        )
    }

    if (isFullscreen) {
        FullscreenPlayerLayout(
            source = uiState.currentSource,
            player = player,
            webView = webView,
            userPaused = userPaused,
            onUserPauseChange = { userPaused = it },
            resolving = uiState.loadingPlaybackPage || uiState.resolvingSource,
            errorMessage = uiState.errorMessage,
            onRetry = viewModel::retry,
            onExitFullscreen = { isFullscreenState.value = false },
            isCasting = uiState.selectedDlnaDevice != null
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PBgBase)
            .verticalScroll(rememberScrollState())
    ) {
        Column {
            CenterAlignedTopAppBar(
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${match.homeTeam} vs ${match.awayTeam}",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PTextTeam
                        )
                        Text(
                            text = match.league,
                            fontSize = 12.sp,
                            color = PTextSub,
                            letterSpacing = 1.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = PTextTeam)
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showCastDialog = true
                            viewModel.discoverDevices()
                        }
                    ) {
                        Icon(
                            Icons.Default.Cast,
                            contentDescription = "投屏",
                            tint = if (uiState.selectedDlnaDevice != null) PTextStream else PTextTeam
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PBgBase)
            )
            HorizontalDivider(thickness = 1.dp, color = PDivider)
        }

        if (uiState.selectedDlnaDevice != null || uiState.castMessage != null) {
            CastStatusCard(
                deviceName = uiState.selectedDlnaDevice?.friendlyName,
                message = uiState.castMessage,
                busy = uiState.castingInProgress,
                onStop = viewModel::stopCasting,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }

        NativePlayerSection(
            source = uiState.currentSource,
            player = player,
            webView = webView,
            userPaused = userPaused,
            onUserPauseChange = { userPaused = it },
            resolving = uiState.loadingPlaybackPage || uiState.resolvingSource,
            errorMessage = uiState.errorMessage,
            onRetry = viewModel::retry,
            fullscreen = false,
            onToggleFullscreen = { isFullscreenState.value = true },
            isCasting = uiState.selectedDlnaDevice != null
        )

        Spacer(modifier = Modifier.height(28.dp))
        PlayerSectionTitle("切换线路")
        Spacer(modifier = Modifier.height(14.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            match.streamUrls.forEachIndexed { index, link ->
                val isSelected = index == uiState.selectedLineIndex
                Box(
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .border(1.dp, if (isSelected) PAmber else PBdrCard)
                        .background(if (isSelected) Color(0xFF241808) else PBgCard)
                        .clickable { viewModel.selectLine(index) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = link.label,
                        color = if (isSelected) PAmber else PTextSub,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        when {
            uiState.loadingPlaybackPage -> {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "正在加载直播线路…",
                    color = PTextSub,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            uiState.subLines.isNotEmpty() -> {
                Spacer(modifier = Modifier.height(28.dp))
                PlayerSectionTitle("选择直播线路")
                Spacer(modifier = Modifier.height(14.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.subLines.forEachIndexed { index, link ->
                        val isSelected = index == uiState.selectedSubLineIndex
                        Box(
                            modifier = Modifier
                                .heightIn(min = 46.dp)
                                .border(1.dp, if (isSelected) PTextStream else PBdrCard)
                                .background(if (isSelected) Color(0xFF081923) else PBgCard)
                                .clickable { viewModel.selectSubLine(index) }
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = link.label,
                                color = if (isSelected) PTextStream else PTextSub,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun PlayerSectionTitle(title: String) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(modifier = Modifier.size(width = 18.dp, height = 2.dp).background(PAmber))
        Text(title, color = PTextTeam, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NativePlayerSection(
    source: VideoSource?,
    player: ExoPlayer?,
    webView: WebView?,
    userPaused: Boolean,
    onUserPauseChange: (Boolean) -> Unit,
    resolving: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    isCasting: Boolean
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (fullscreen) 0.dp else 16.dp),
        shape = RoundedCornerShape(0.dp),
        color = Color.Black,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (fullscreen) null else BorderStroke(1.dp, PBdrCard)
    ) {
        Box(
            modifier = if (fullscreen) {
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black)
            }
        ) {
            when {
                source != null && player != null -> NativePlayer(
                    exoPlayer = player,
                    userPaused = userPaused,
                    onUserPauseChange = onUserPauseChange,
                    fullscreen = fullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    isCasting = isCasting,
                    modifier = Modifier.fillMaxSize()
                )
                webView != null -> WebSourceResolverView(webView)
                resolving -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = PAmber, modifier = Modifier.size(30.dp))
                    Text("正在接入直播…", color = PTextSub, fontSize = 13.sp)
                }
                errorMessage != null -> PlayerErrorView(
                    message = errorMessage,
                    onRetry = onRetry,
                    modifier = Modifier.align(Alignment.Center)
                )
                else -> Text(
                    text = "暂无可播放视频源",
                    color = PTextSub,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun WebSourceResolverView(webView: WebView) {
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView
            },
            modifier = Modifier.size(1.dp)
        )
        CircularProgressIndicator(
            modifier = Modifier.align(Alignment.Center),
            color = PAmber
        )
    }
}

@Composable
private fun rememberNativePlayer(
    source: VideoSource?,
    onPlaybackError: (VideoSource) -> Unit
): ExoPlayer? {
    val context = LocalContext.current
    val onPlaybackErrorState = rememberUpdatedState(onPlaybackError)
    val player = remember(source?.url, source?.referer) {
        source?.let { videoSource ->
            val dataSourceFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                .setDefaultRequestProperties(buildPlayerRequestHeaders(videoSource))

            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .apply {
                    Log.d(PLAYER_TAG, "prepare source type=${videoSource.type}")
                    val mediaItemBuilder = MediaItem.Builder().setUri(videoSource.url)
                    mediaMimeType(videoSource)?.let(mediaItemBuilder::setMimeType)
                    setMediaItem(mediaItemBuilder.build())
                    addListener(buildPlayerLogger(this) { onPlaybackErrorState.value(videoSource) })
                    playWhenReady = true
                    prepare()
                }
        }
    }
    DisposableEffect(player) {
        onDispose { player?.release() }
    }
    return player
}

@Composable
private fun NativePlayer(
    exoPlayer: ExoPlayer,
    userPaused: Boolean,
    onUserPauseChange: (Boolean) -> Unit,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    isCasting: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    var keepScreenOn by remember(exoPlayer) { mutableStateOf(exoPlayer.shouldKeepScreenOnForPlayback()) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val userPausedState = rememberUpdatedState(userPaused)
    val isCastingState = rememberUpdatedState(isCasting)

    DisposableEffect(lifecycleOwner, exoPlayer) {
        var resumeAtLiveEdge = false
        val observer = LifecycleEventObserver { _, event ->
            val shouldPlay = !userPausedState.value && !isCastingState.value
            if (event == Lifecycle.Event.ON_STOP && shouldPlay) {
                // 直播退后台直接停止拉流；点播只暂停，保留进度
                resumeAtLiveEdge = exoPlayer.isCurrentMediaItemLive
                if (resumeAtLiveEdge) exoPlayer.stop() else exoPlayer.pause()
            }
            if (event == Lifecycle.Event.ON_RESUME && shouldPlay) {
                if (resumeAtLiveEdge) {
                    resumeAtLiveEdge = false
                    // 重新设置同一媒体项会重置进度，拿到新播放列表后从直播最新位置开始
                    exoPlayer.currentMediaItem?.let { exoPlayer.setMediaItem(it) }
                }
                when (exoPlayer.playbackState) {
                    Player.STATE_IDLE -> { exoPlayer.prepare(); exoPlayer.play() }
                    Player.STATE_ENDED -> { exoPlayer.seekToDefaultPosition(); exoPlayer.prepare(); exoPlayer.play() }
                    else -> exoPlayer.play()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isCasting, userPaused, exoPlayer) {
        if (isCasting) {
            exoPlayer.pause()
        } else if (!userPaused && exoPlayer.playbackState != Player.STATE_ENDED) {
            exoPlayer.play()
        }
    }

    DisposableEffect(exoPlayer, activity) {
        val syncKeepScreenOn = {
            keepScreenOn = exoPlayer.shouldKeepScreenOnForPlayback()
            activity?.setPlaybackKeepScreenOn(keepScreenOn)
        }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                syncKeepScreenOn()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                syncKeepScreenOn()
            }
        }
        exoPlayer.addListener(listener)
        syncKeepScreenOn()
        onDispose {
            exoPlayer.removeListener(listener)
            activity?.setPlaybackKeepScreenOn(false)
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { playerView ->
                playerView.player = exoPlayer
            },
            modifier = Modifier.fillMaxSize()
        )

        PlayerControlOverlay(
            exoPlayer = exoPlayer,
            fullscreen = fullscreen,
            onToggleFullscreen = onToggleFullscreen,
            isCasting = isCasting,
            onUserPlayPauseToggle = { onUserPauseChange(exoPlayer.isPlaying) },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun PlayerControlOverlay(
    exoPlayer: ExoPlayer,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    isCasting: Boolean,
    onUserPlayPauseToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3000)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { controlsVisible = !controlsVisible }
            )
        }
    ) {
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(Color(0x80000000), CircleShape)
                    .clickable {
                        if (isCasting) return@clickable
                        onUserPlayPauseToggle()
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = if (exoPlayer.isPlaying) "暂停" else "播放",
                    tint = Color.White,
                    modifier = Modifier.size(if (exoPlayer.isPlaying) 0.dp else 32.dp)
                )
                if (exoPlayer.isPlaying) {
                    Text(
                        text = "II",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            BottomControlBar(
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen
            )
        }
    }
}

@Composable
private fun BottomControlBar(
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0x99000000))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onToggleFullscreen,
            modifier = Modifier.size(48.dp)
        ) {
            Text(
                text = if (fullscreen) "退出" else "全屏",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun FullscreenPlayerLayout(
    source: VideoSource?,
    player: ExoPlayer?,
    webView: WebView?,
    userPaused: Boolean,
    onUserPauseChange: (Boolean) -> Unit,
    resolving: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onExitFullscreen: () -> Unit,
    isCasting: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        NativePlayerSection(
            source = source,
            player = player,
            webView = webView,
            userPaused = userPaused,
            onUserPauseChange = onUserPauseChange,
            resolving = resolving,
            errorMessage = errorMessage,
            onRetry = onRetry,
            fullscreen = true,
            onToggleFullscreen = onExitFullscreen,
            isCasting = isCasting
        )

        IconButton(
            onClick = onExitFullscreen,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.46f))
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "退出全屏",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun CastStatusCard(
    deviceName: String?,
    message: String?,
    busy: Boolean,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, if (deviceName != null) PBdrLive else PBdrCard)
            .background(PBgCard)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Cast,
                contentDescription = null,
                tint = PTextStream,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = deviceName?.let { "投屏到 $it" } ?: "投屏状态",
                    color = PTextTeam,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    letterSpacing = 0.5.sp
                )
                val detail = when {
                    busy -> "正在通信..."
                    !message.isNullOrBlank() -> message
                    else -> "电视端正在拉取当前线路"
                }
                Text(
                    text = detail,
                    color = PTextSub,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
            if (deviceName != null) {
                OutlinedButton(
                    onClick = onStop,
                    enabled = !busy,
                    border = BorderStroke(1.dp, PAmber),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "STOP",
                        color = PAmber,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CastDeviceDialog(
    devices: List<com.jrsapp.data.model.DlnaDevice>,
    discovering: Boolean,
    currentDevice: String?,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (com.jrsapp.data.model.DlnaDevice) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PBgCard,
        title = {
            Text(
                text = "选择投屏设备",
                color = PAmber,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (currentDevice != null) {
                    Text(
                        text = "当前设备：$currentDevice",
                        color = PTextStream,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.sp
                    )
                }
                if (discovering) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = PAmber
                        )
                        Text(
                            text = "正在搜索同一 Wi-Fi 下的电视...",
                            color = PTextSub,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (!discovering && devices.isEmpty()) {
                    Text(
                        text = "暂未发现设备，请刷新后重试。",
                        color = PTextSub,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                devices.forEach { device ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, PBdrCard)
                            .background(PBgBase)
                            .clickable { onSelect(device) }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Column {
                            Text(
                                text = device.friendlyName,
                                color = PTextTeam,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            val subtitle = listOfNotNull(device.manufacturer, device.modelName).joinToString(" / ")
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    color = PTextSub,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(
                onClick = onRefresh,
                border = BorderStroke(1.dp, PBdrCard)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = PTextSub,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("刷新", color = PTextSub, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        },
        dismissButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = PAmber)
            ) {
                Text("关闭", color = Color.Black, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp)
            }
        }
    )
}

private fun playbackStateName(state: Int): String =
    when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> "UNKNOWN($state)"
    }

private fun buildPlayerRequestHeaders(source: VideoSource): Map<String, String> =
    buildMap {
        source.referer?.let { put("Referer", it) }
        extractOrigin(source.referer)?.let { put("Origin", it) }
        put("Accept", "*/*")
        put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        put("Connection", "keep-alive")
    }

private fun extractOrigin(referer: String?): String? =
    referer?.let {
        runCatching {
            val uri = Uri.parse(it)
            "${uri.scheme}://${uri.host}" + uri.port.takeIf { port -> port > 0 }?.let { port -> ":$port" }.orEmpty()
        }.getOrNull()
    }

private fun mediaMimeType(source: VideoSource): String? =
    when (source.type) {
        com.jrsapp.data.model.VideoSourceType.HLS -> "application/x-mpegURL"
        com.jrsapp.data.model.VideoSourceType.MP4 -> "video/mp4"
        com.jrsapp.data.model.VideoSourceType.FLV -> "video/x-flv"
        com.jrsapp.data.model.VideoSourceType.UNKNOWN -> null
    }

private fun buildPlayerLogger(player: ExoPlayer, onError: () -> Unit): Player.Listener =
    object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            Log.d(
                PLAYER_TAG,
                "state=${playbackStateName(playbackState)} isPlaying=${player.isPlaying} playWhenReady=${player.playWhenReady}"
            )
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(PLAYER_TAG, "playerError code=${error.errorCodeName}")
            onError()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            Log.d(PLAYER_TAG, "isPlayingChanged=$isPlaying")
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            Log.d(
                PLAYER_TAG,
                "videoSize=${videoSize.width}x${videoSize.height} ratio=${videoSize.pixelWidthHeightRatio}"
            )
        }
    }

private fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private fun Activity.enterImmersiveMode() {
    window.decorView.systemUiVisibility = (
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        )
}

private fun Activity.exitImmersiveMode() {
    window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
}

private fun ExoPlayer.shouldKeepScreenOnForPlayback(): Boolean =
    playWhenReady && playbackState != Player.STATE_IDLE && playbackState != Player.STATE_ENDED

private fun Activity.setPlaybackKeepScreenOn(enabled: Boolean) {
    if (enabled) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
private fun PlayerErrorView(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "当前线路播放失败",
            color = PTextTeam,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = message,
            color = PTextSub,
            fontSize = 12.sp
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = 44.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PAmber)
        ) {
            Text(
                text = "重试",
                color = Color.Black,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
