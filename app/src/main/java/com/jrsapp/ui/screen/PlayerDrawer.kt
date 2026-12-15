package com.jrsapp.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jrsapp.ui.theme.JrsColors
import kotlinx.coroutines.delay

@Composable
internal fun PlayerDrawer(
    panel: PlayerPanel, state: PlayerUiState, vm: PlayerViewModel, mode: PictureMode,
    onMode: (PictureMode) -> Unit, onDismiss: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .32f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
        Column(
            Modifier.align(Alignment.CenterEnd).width((maxWidth * .42f).coerceIn(275.dp, 392.dp))
                .fillMaxHeight().background(JrsColors.CompactCard)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                .displayCutoutPadding().padding(horizontal = 14.dp)
        ) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(panel.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, "关闭", tint = JrsColors.TextSecondary)
                }
            }
            when (panel) {
                PlayerPanel.Matches -> MatchPicker(state, vm, onDismiss)
                PlayerPanel.Lines -> LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    linePicker(state, vm, onDismiss)
                }
                PlayerPanel.Picture -> LazyColumn {
                    items(PictureMode.entries) { item ->
                        Choice(item.label, item == mode, subtitle = item.hint) {
                            onMode(item)
                            onDismiss()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchPicker(state: PlayerUiState, vm: PlayerViewModel, onDismiss: () -> Unit) {
    val list: MatchListViewModel = viewModel()
    val matches by list.basketballMatches.collectAsStateWithLifecycle()
    val status by list.uiState.collectAsStateWithLifecycle()
    val current = state.confirmed?.match ?: state.target.match ?: return
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(list) {
        while (true) {
            list.refreshIfStale()
            now = System.currentTimeMillis()
            delay(60_000L)
        }
    }
    val channels = remember(matches, current, state.previousMatch, now) {
        channelList(current, state.previousMatch, matches, now)
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        items(channels, key = { it.id }) { match ->
            val label = when (match.id) {
                current.id -> "当前"
                state.target.match?.id -> "切换中"
                state.previousMatch?.id -> "上一场"
                else -> ""
            }
            Choice("${match.homeTeam} vs ${match.awayTeam}", current.id == match.id, label,
                "${match.league}  ·  ${clockText(match.time)}") {
                vm.switchMatch(match)
                onDismiss()
            }
        }
        val result = status
        if (result is MatchListUiState.Error || (result as? MatchListUiState.Success)?.refreshError != null) {
            item { TextButton(onClick = { list.loadMatches() }) { Text("赛程更新失败，点击重试", color = JrsColors.Accent) } }
        } else if (channels.size == 1) {
            item { GroupLabel(if (result is MatchListUiState.Loading || (result as? MatchListUiState.Success)?.refreshing == true)
                "正在更新赛程…" else "暂无其他进行中的比赛") }
        }
    }
}

private fun LazyListScope.linePicker(state: PlayerUiState, vm: PlayerViewModel, dismiss: () -> Unit) {
    val target = state.target
    val current = state.confirmed
    item {
        Choice("自动选择", target.automatic, if (target.automatic) "已开启" else "",
            subtitle = "播放失败时自动尝试其他直播源和主线路") {
            vm.selectAuto()
            dismiss()
        }
        GroupLabel("主线路")
    }
    item {
        target.event.lines.withIndex().chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (index, link) ->
                    val playing = current?.event?.id == target.event.id && current.line == index
                    val selectedLine = index == target.line
                    val tag = when {
                        playing -> "当前"
                        selectedLine && state.errorMessage == null -> "加载中"
                        link.url in state.failedUrls -> "重试"
                        else -> null
                    }
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (selectedLine) JrsColors.AccentContainer else JrsColors.CardBorder)
                            .semantics { selected = selectedLine }
                            .clickable(enabled = !state.castingInProgress) {
                                if (playing && state.switching) vm.cancelSwitch() else vm.selectLine(index)
                            }.heightIn(min = 52.dp).padding(4.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(link.label, color = if (selectedLine) JrsColors.Accent else JrsColors.TextPrimary,
                            fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (tag != null) Text(tag, color = JrsColors.TextSecondary, fontSize = 11.sp)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    if (state.loadingPlaybackPage) item { GroupLabel("正在加载直播源…") }
    else if (target.subLines.isNotEmpty()) {
        item { GroupLabel("直播源") }
        itemsIndexed(target.subLines) { index, link ->
            val playing = current?.page?.url == link.url
            val tag = when {
                playing -> "当前"
                link.url in state.failedUrls -> "失败 · 重试"
                index == target.sub -> "加载中"
                else -> ""
            }
            Choice(link.label, playing, tag) {
                if (playing && state.switching) vm.cancelSwitch() else vm.selectSubLine(index)
                dismiss()
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, color = JrsColors.TextMuted, fontSize = 13.sp,
        modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 6.dp))
}

@Composable
private fun Choice(
    title: String, active: Boolean, tag: String = "", subtitle: String? = null, onClick: () -> Unit
) {
    val color = if (active) JrsColors.Accent else JrsColors.TextPrimary
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp))
        .background(if (active) JrsColors.AccentContainer else Color.Transparent)
        .semantics { selected = active }.clickable(onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = JrsColors.TextSecondary,
                modifier = Modifier.padding(top = 3.dp))
        }
        if (tag.isNotEmpty()) Text(tag, fontSize = 12.sp, color = if (active) color else JrsColors.TextSecondary)
    }
}
