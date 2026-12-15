package com.jrsapp.ui.screen

import android.content.pm.ActivityInfo
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jrsapp.data.model.Match
import com.jrsapp.data.model.PlaybackEvent
import com.jrsapp.data.repository.DlnaRepository
import com.jrsapp.ui.theme.JrsColors
import kotlinx.coroutines.delay

@Composable
fun PlayerScreen(event: PlaybackEvent, onMatchChanged: (Match) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    // AppNavGraph swaps screens without a NavController. Scope all requests to this visit.
    val owner = remember {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val factory = remember(owner) { PlayerViewModelFactory(event, DlnaRepository(context)) }
    val vm: PlayerViewModel = viewModel(viewModelStoreOwner = owner, factory = factory)
    val state by vm.uiState.collectAsStateWithLifecycle()
    val target = state.target
    val current = target.event
    var full by rememberSaveable { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var paused by rememberSaveable { mutableStateOf(false) }
    var detached by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("player", Context.MODE_PRIVATE) }
    var mode by remember {
        mutableStateOf(PictureMode.entries.find { it.name == prefs.getString("picture", null) } ?: PictureMode.Fit)
    }
    ObservePlaybackEnvironment(vm, paused)
    val player = rememberNativePlayer(state, vm, !paused && !state.casting) {
        paused = true
        detached = true
    }
    LaunchedEffect(state.confirmed?.match) {
        state.confirmed?.match?.let(onMatchChanged)
    }
    LaunchedEffect(detached) {
        if (detached) {
            delay(2000)
            detached = false
        }
    }
    LaunchedEffect(state.castMessage) {
        if (state.castMessage != null) {
            delay(2500)
            vm.clearCastMessage()
        }
    }
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            delay(2300)
            vm.clearNotice()
        }
    }
    PlayerWindow(full)
    BackHandler { if (full) full = false else onBack() }

    if (showCast) {
        CastDeviceDialog(
            devices = state.dlnaDevices, discovering = state.discoveringDevices,
            currentDevice = state.selectedDlnaDevice?.friendlyName,
            onDismiss = { showCast = false }, onRefresh = vm::discoverDevices,
            onSelect = { vm.castToDevice(it); showCast = false }
        )
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(JrsColors.Background)
        .then(if (full) Modifier else Modifier.verticalScroll(scroll))) {
        if (!full) {
            PlayerHeader(
                title = current.title,
                subtitle = when (current) {
                    is PlaybackEvent.Basketball -> listOf(current.match.league, headerTime(current.match.time))
                        .filter { it.isNotBlank() }.joinToString(" · ")
                    is PlaybackEvent.Videoland -> current.session?.let { "${it.format("M月d日 E HH:mm")} · 北京时间" }
                        ?: "频道直播"
                },
                isCasting = state.casting, onBack = onBack,
                onCast = if (target.match != null) ({
                    showCast = true
                    vm.discoverDevices()
                }) else null
            )
            if (state.casting || state.castMessage != null || state.castingInProgress) {
                CastStatusCard(
                    deviceName = state.selectedDlnaDevice?.friendlyName,
                    message = state.castMessage, busy = state.castingInProgress,
                    onStop = vm::stopCasting,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
        Box(
            modifier = (if (full) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            state.webRequest?.let { WebResolver(it, vm) }
            when {
                player != null -> VideoSurface(player, mode)
                state.errorMessage != null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    Text(state.errorMessage.orEmpty(), color = JrsColors.TextSecondary, fontSize = 13.sp, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = vm::retry, colors = ButtonDefaults.buttonColors(containerColor = JrsColors.Accent)) {
                            Text("重试", color = JrsColors.OnAccent)
                        }
                        if (!target.automatic && target.match != null) {
                            OutlinedButton(onClick = vm::selectAuto) { Text("自动选线", color = Color.White) }
                        }
                    }
                }
                !state.waitingForNetwork && !paused -> CircularProgressIndicator(Modifier.size(30.dp), color = JrsColors.Accent)
            }
            val message = when {
                detached -> "耳机已断开，播放已暂停"
                state.waitingForNetwork && !paused -> "网络已断开，等待恢复…"
                state.recoveryMessage != null && !paused -> state.recoveryMessage
                state.switching -> if (target.match?.id != state.confirmed?.match?.id) "正在切换比赛…" else "正在切换线路…"
                state.notice != null -> state.notice
                full && state.castMessage != null -> state.castMessage
                else -> null
            }
            if (message != null) {
                Text(message, color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopCenter)
                    .padding(top = 18.dp).background(Color.Black.copy(alpha = .78f), MaterialTheme.shapes.small)
                    .padding(horizontal = 14.dp, vertical = 8.dp))
            }
            PlayerControls(
                state, vm, player, full, paused, mode,
                onPause = { paused = it; detached = false },
                onFullscreen = { full = !full },
                onMode = { mode = it; prefs.edit().putString("picture", it.name).apply() }
            )
        }
        if (!full) when (current) {
            is PlaybackEvent.Basketball -> BasketballDetails(current.match, state, vm)
            is PlaybackEvent.Videoland -> F1ChannelInfo(current.session)
        }
    }
}

@Composable
private fun PlayerWindow(full: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    val window = activity.window
    DisposableEffect(activity) {
        val brightness = window.attributes.screenBrightness
        val orientation = activity.requestedOrientation
        onDispose {
            window.attributes = window.attributes.apply { screenBrightness = brightness }
            activity.requestedOrientation = orientation
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    LaunchedEffect(full) {
        activity.requestedOrientation = if (full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        if (full) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else bars.show(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun VideoSurface(player: ExoPlayer, mode: PictureMode) {
    var video by remember(player) { mutableStateOf(player.videoSize) }
    var awake by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) { video = videoSize }
            override fun onEvents(player: Player, events: Player.Events) {
                awake = player.playWhenReady && player.playbackState in listOf(Player.STATE_BUFFERING, Player.STATE_READY)
            }
        }
        player.addListener(listener)
        awake = player.playWhenReady && player.playbackState in listOf(Player.STATE_BUFFERING, Player.STATE_READY)
        onDispose { player.removeListener(listener) }
    }
    AndroidView(
        factory = { ctx -> PlayerView(ctx).apply {
            useController = false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
        } },
        update = {
            it.player = player
            it.keepScreenOn = awake
            it.resizeMode = if (mode == PictureMode.Zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                else AspectRatioFrameLayout.RESIZE_MODE_FIT
        },
        onRelease = { it.player = null },
        modifier = Modifier.layout { measurable, constraints ->
            val (width, height) = pictureBounds(mode, constraints.maxWidth, constraints.maxHeight,
                (video.width * video.pixelWidthHeightRatio).toInt(), video.height)
            val child = measurable.measure(Constraints.fixed(width, height))
            layout(width, height) { child.place(0, 0) }
        }
    )
}

@Composable
private fun BasketballDetails(match: Match, state: PlayerUiState, vm: PlayerViewModel) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) { value = System.currentTimeMillis(); delay(30_000) }
    }
    val target = state.target
    MatchInfoStrip(match, now)
    Spacer(Modifier.height(20.dp))
    PlayerSectionHeader("主线路", trailing = "共 ${match.streamUrls.size} 条")
    Spacer(Modifier.height(12.dp))
    val status = when {
        state.errorMessage != null -> "未连接"
        state.confirmed?.attempt == target.attempt -> "当前"
        state.waitingForNetwork -> "等待网络"
        else -> "已选择"
    }
    MainLineGrid(match.streamUrls, target.line, status, vm::selectLine)
    if (state.loadingPlaybackPage && !state.waitingForNetwork) {
        Text("正在加载直播源…", color = JrsColors.TextMuted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
    } else if (target.subLines.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        PlayerSectionHeader("直播源")
        Spacer(Modifier.height(12.dp))
        SubLineList(target.subLines, target.sub, vm::selectSubLine)
    }
    Spacer(Modifier.height(24.dp))
    if (!state.casting && !state.castingInProgress) PlaybackTip(target.automatic, vm::selectAuto)
    Spacer(Modifier.height(24.dp).navigationBarsPadding())
}
