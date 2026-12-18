package com.jrsapp.ui.screen

import android.media.AudioManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jrsapp.ui.theme.JrsColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class Level(val brightness: Boolean, val value: Float)

@Composable
internal fun PlayerGestures(
    full: Boolean, locked: Boolean, casting: Boolean,
    onSingle: () -> Unit, onDouble: () -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    val single by rememberUpdatedState(onSingle)
    val togglePlayback by rememberUpdatedState(onDouble)
    var level by remember(full, locked) { mutableStateOf<Level?>(null) }
    var dragging by remember(full, locked) { mutableStateOf(false) }
    var videoHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(level, dragging) {
        if (level != null && !dragging) { delay(750); level = null }
    }
    val drag = if (!full || locked || activity == null) Modifier else Modifier.pointerInput(casting) {
        val stream = AudioManager.STREAM_MUSIC
        val volumeMax = audio?.getStreamMaxVolume(stream)?.coerceAtLeast(1) ?: 1
        var left = true
        var initial = 0f
        var distance = 0f
        detectVerticalDragGestures(
            onDragStart = { point ->
                left = point.x < size.width / 2f
                distance = 0f
                initial = if (left) {
                    val current = activity.window.attributes.screenBrightness
                    if (current >= 0) current else
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                } else (audio?.getStreamVolume(stream) ?: 0) / volumeMax.toFloat()
                dragging = true
            },
            onDragEnd = { dragging = false },
            onDragCancel = { dragging = false }
        ) { change, delta ->
            change.consume()
            distance += delta
            val value = gestureLevel(initial, distance, videoHeight)
            if (left) {
                activity.window.attributes = activity.window.attributes.apply {
                    screenBrightness = value.coerceAtLeast(.01f)
                }
                level = Level(true, value)
            } else if (!casting && audio != null) {
                val index = (value * volumeMax).roundToInt()
                if (index != audio.getStreamVolume(stream) && !audio.isVolumeFixed) {
                    try { audio.setStreamVolume(stream, index, 0) } catch (_: SecurityException) {
                        // Device policies can prevent media volume changes.
                    }
                }
                level = Level(false, audio.getStreamVolume(stream) / volumeMax.toFloat())
            }
        }
    }
    // Only the inset surface receives the initial down. An edge swipe stays outside
    // both detectors even after the finger moves into the middle of the video.
    val safeArea = if (full) Modifier.windowInsetsPadding(
        WindowInsets.safeGestures.union(WindowInsets.displayCutout)
            .union(WindowInsets(left = 24.dp, top = 48.dp, right = 24.dp, bottom = 32.dp))
    ) else Modifier
    Box(Modifier.fillMaxSize().onSizeChanged { videoHeight = it.height }.semantics {
        contentDescription = if (locked) "显示解锁按钮" else "播放画面"
        onClick(label = "切换控制栏") { single(); true }
    }, contentAlignment = Alignment.Center) {
        Spacer(Modifier.matchParentSize().then(safeArea).then(drag).pointerInput(full, locked, casting) {
            detectTapGestures(
                onTap = { single() },
                onDoubleTap = if (locked || casting) null else ({ togglePlayback() })
            )
        })
        level?.let { LevelIndicator(it) }
    }
}

@Composable
private fun LevelIndicator(level: Level) {
    Row(Modifier.background(Color.Black.copy(alpha = .8f), RoundedCornerShape(14.dp))
        .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val icon = when {
            level.brightness -> Icons.Default.Brightness6
            level.value == 0f -> Icons.Default.VolumeOff
            else -> Icons.Default.VolumeUp
        }
        Icon(icon, if (level.brightness) "亮度" else "音量", tint = Color.White, modifier = Modifier.size(21.dp))
        Box(Modifier.width(108.dp).height(4.dp).background(Color.White.copy(alpha = .25f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(level.value).background(JrsColors.Accent))
        }
        Text("${(level.value * 100).roundToInt()}%", color = Color.White, fontSize = 14.sp)
    }
}
