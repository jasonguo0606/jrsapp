package com.jrsapp.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import com.jrsapp.data.model.VideoSourceType
import com.jrsapp.ui.theme.JrsColors
import kotlinx.coroutines.delay

internal enum class PlayerPanel(val title: String) {
    Matches("切换比赛"), Lines("播放线路"), Picture("画面比例")
}

@Composable
internal fun PlayerControls(
    state: PlayerUiState,
    vm: PlayerViewModel,
    player: ExoPlayer?,
    full: Boolean,
    paused: Boolean,
    mode: PictureMode,
    onPause: (Boolean) -> Unit,
    onFullscreen: () -> Unit,
    onMode: (PictureMode) -> Unit
) {
    var locked by remember(full) { mutableStateOf(false) }
    var visible by remember(full) { mutableStateOf(true) }
    var panel by remember(full) { mutableStateOf<PlayerPanel?>(null) }
    var delayed by remember(player) { mutableStateOf(false) }
    val live = state.display?.source?.type != VideoSourceType.MP4
    val canPlay = (player != null || paused) && !state.casting
    val error = state.errorMessage != null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, paused, live, lifecycle) {
        if (player == null || !live) return@LaunchedEffect
        if (paused) { delayed = true; return@LaunchedEffect }
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val window = Timeline.Window()
            while (true) {
                if (player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable) {
                    val position = player.currentTimeline.getWindow(player.currentMediaItemIndex, window).defaultPositionMs
                    if (position != C.TIME_UNSET) delayed = position - player.currentPosition > 4000
                }
                delay(1500)
            }
        }
    }
    val hideDelay = controlsHideDelayMillis(full, panel != null, paused, error, player != null)
    // Loading, reconnecting and replacing the player must not restart the fullscreen timer.
    LaunchedEffect(visible, hideDelay, locked, paused) {
        if (visible && hideDelay != null) {
            delay(hideDelay)
            visible = false
        }
    }
    LaunchedEffect(full, error, paused) {
        if (!full && (error || paused)) visible = true
    }
    BackHandler(enabled = panel != null || locked) {
        if (panel != null) panel = null else locked = false
        visible = true
    }
    val toggle: () -> Unit = {
        if (canPlay && !locked) {
            if (!paused) player?.pause()
            if (paused && player?.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            onPause(!paused)
            visible = true
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (full || !error) {
            PlayerGestures(full, locked, state.casting,
                onSingle = { visible = !visible }, onDouble = toggle)
        }
        // Keep retry actions above the tap surface even when the controls have timed out.
        if (player == null && state.errorMessage != null && !locked) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp)
            ) {
                Text(state.errorMessage, color = JrsColors.TextSecondary, fontSize = 13.sp, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = vm::retry, colors = ButtonDefaults.buttonColors(containerColor = JrsColors.Accent)) {
                        Text("重试", color = JrsColors.OnAccent)
                    }
                    if (!state.target.automatic) {
                        OutlinedButton(onClick = vm::selectAuto) { Text("自动选线", color = Color.White) }
                    }
                }
            }
        }
        if (visible && panel == null) {
            if (full) {
                IconButton(
                    modifier = Modifier.align(Alignment.CenterStart).displayCutoutPadding()
                        .padding(start = 14.dp).background(Color.Black.copy(alpha = .62f), CircleShape),
                    onClick = { locked = !locked; visible = true }
                ) {
                    Icon(if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                        if (locked) "解锁" else "锁定", tint = if (locked) JrsColors.Accent else Color.White)
                }
            }
            if (!locked) {
                if (full) {
                    IconButton(
                        onClick = onFullscreen,
                        modifier = Modifier.align(Alignment.TopStart).displayCutoutPadding()
                            .padding(start = 14.dp, top = 12.dp).background(Color.Black.copy(alpha = .62f), CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "退出全屏", tint = Color.White)
                    }
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .87f))))
                    .displayCutoutPadding().padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = if (full) 8.dp else 0.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (canPlay) {
                        IconButton(onClick = toggle) {
                            Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                if (paused) "播放" else "暂停", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                        if (live && player != null) {
                            if (delayed || paused) {
                                ControlText("回到直播", color = JrsColors.Accent) {
                                    if (player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable) {
                                        player.seekToDefaultPosition()
                                    } else {
                                        player.currentMediaItem?.let { player.setMediaItem(it) }
                                        player.prepare()
                                    }
                                    onPause(false)
                                    player.play()
                                    delayed = false
                                }
                            } else {
                                Box(Modifier.size(7.dp).background(JrsColors.Accent, CircleShape))
                                Text("直播", color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    } else if (state.casting) Text("投屏中", color = JrsColors.Accent, modifier = Modifier.padding(start = 12.dp))
                    Spacer(Modifier.weight(1f))
                    if (full) {
                        if (!state.casting && !state.castingInProgress) ControlText("换台") { panel = PlayerPanel.Matches }
                        ControlText("线路") { panel = PlayerPanel.Lines }
                        ControlText("画面") { panel = PlayerPanel.Picture }
                    }
                    IconButton(onClick = onFullscreen) {
                        Icon(if (full) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            if (full) "退出全屏" else "全屏", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
        panel?.let {
            PlayerDrawer(it, state, vm, mode, onMode, onDismiss = { panel = null; visible = true })
        }
    }
}

@Composable
private fun ControlText(label: String, color: Color = Color.White, action: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).widthIn(min = 52.dp).clickable(onClick = action)
        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(label, color = color, fontSize = 15.sp, maxLines = 1)
    }
}
