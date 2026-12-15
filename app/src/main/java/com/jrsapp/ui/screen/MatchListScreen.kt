package com.jrsapp.ui.screen

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jrsapp.data.model.F1Session
import com.jrsapp.data.model.Match
import com.jrsapp.ui.theme.JrsColors
import com.jrsapp.ui.theme.JrsFonts
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.format.TextStyle
import java.util.Locale

private const val CLOCK_TICK_MILLIS = 30_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MatchListScreen(
    onMatchClick: (Match) -> Unit,
    onChannelClick: (F1Session?) -> Unit,
    f1ViewModel: F1ScheduleViewModel = viewModel(),
    viewModel: MatchListViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val filter  by viewModel.filter.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val day = Instant.ofEpochMilli(nowMillis).atZone(F1Session.BEIJING).toLocalDate()
    val f1Schedule by f1ViewModel.schedule.collectAsStateWithLifecycle()
    LaunchedEffect(filter, day) {
        if (filter == LeagueFilter.F1) f1ViewModel.load(day)
    }

    LaunchedEffect(lifecycleOwner, filter) {
        if (filter == LeagueFilter.F1) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refreshIfStale()
                delay(60_000)
            }
        }
    }
    // 「已开赛 x 分钟」和倒计时随时间推进
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(CLOCK_TICK_MILLIS)
            }
        }
    }

    // Only user-initiated refreshes should cover the list with an indicator.
    val isF1 = filter == LeagueFilter.F1
    var refreshTask by remember(isF1) { mutableStateOf<Job?>(null) }
    val refresh: () -> Unit = {
        if (refreshTask == null) {
            refreshTask = if (isF1) f1ViewModel.load(day, refresh = true) else viewModel.loadMatches()
        }
    }
    LaunchedEffect(refreshTask) {
        refreshTask?.join()
        refreshTask = null
    }
    val messages = remember { SnackbarHostState() }
    Scaffold(
        topBar = { ListHeader(onRefresh = refresh, messages = messages) },
        snackbarHost = { UpdateMessageHost(messages) },
        containerColor = JrsColors.Background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LeagueSegmentedControl(selected = filter, onSelect = { viewModel.setFilter(it) })

            PullToRefreshBox(
                isRefreshing = refreshTask != null,
                onRefresh = refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                if (filter == LeagueFilter.F1) {
                    F1ScheduleContent(f1Schedule, onChannelClick)
                } else when (val state = uiState) {
                    is MatchListUiState.Loading -> CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = JrsColors.Accent
                    )

                    is MatchListUiState.Error -> ErrorView(
                        message = state.message,
                        onRetry = { viewModel.loadMatches() },
                        currentDomain = state.currentDomain,
                        backupDomains = state.backupDomains,
                        onSwitchDomain = viewModel::switchDomain,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    is MatchListUiState.Success -> MatchListContent(
                        state = state,
                        filter = filter,
                        nowMillis = nowMillis,
                        onMatchClick = onMatchClick
                    )
                }
            }
        }
    }
}

@Composable
private fun ListHeader(onRefresh: () -> Unit, messages: SnackbarHostState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JrsColors.Background)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "JRS",
                color = JrsColors.Accent,
                fontFamily = JrsFonts.CondensedBold,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
                letterSpacing = 1.sp
            )
            Text(
                text = "体育直播",
                color = JrsColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 5.dp)
            )
        }
        HomeActionsMenu(onRefresh, messages)
    }
}

@Composable
private fun LeagueSegmentedControl(selected: LeagueFilter, onSelect: (LeagueFilter) -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(JrsColors.Card)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LeagueFilter.entries.forEach { f ->
            val isSelected = f == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isSelected) JrsColors.Accent else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(f) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = f.label,
                    color = if (isSelected) JrsColors.OnAccent else JrsColors.TextSecondary,
                    fontSize = 15.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = if (f == LeagueFilter.ALL) null else JrsFonts.Condensed
                )
            }
        }
    }
}

@Composable
private fun MatchListContent(
    state: MatchListUiState.Success,
    filter: LeagueFilter,
    nowMillis: Long,
    onMatchClick: (Match) -> Unit
) {
    val sections = remember(state.matches, nowMillis) {
        MatchSchedule.sections(state.matches, nowMillis, MatchSchedule.SITE_ZONE)
    }
    var earlierExpanded by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        StatusLine(state = state, nowMillis = nowMillis)
        if (state.refreshError != null) {
            Text(
                text = "更新失败，仍显示上次比赛列表",
                color = JrsColors.Accent,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.matches.isEmpty()) {
                item {
                    Box(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无 ${filter.label} 比赛", color = JrsColors.TextSecondary, fontSize = 14.sp)
                    }
                }
                return@LazyColumn
            }
            ongoingSection(sections.ongoing, onMatchClick)
            upcomingSection(sections.upcoming, nowMillis, onMatchClick)
            earlierSection(
                matches = sections.earlier,
                expanded = earlierExpanded,
                onToggle = { earlierExpanded = !earlierExpanded },
                onMatchClick = onMatchClick
            )
        }
    }
}

private fun LazyListScope.ongoingSection(matches: List<TimedMatch>, onMatchClick: (Match) -> Unit) {
    if (matches.isEmpty()) return
    item(key = "ongoing-header") {
        SectionHeader(title = "进行中", count = matches.size, caption = "开赛 4 小时内", showDot = true)
    }
    items(matches, key = { "ongoing-${it.match.id}" }) { item ->
        OngoingMatchCard(item = item, onClick = { onMatchClick(item.match) })
    }
}

private fun LazyListScope.upcomingSection(
    matches: List<TimedMatch>,
    nowMillis: Long,
    onMatchClick: (Match) -> Unit
) {
    if (matches.isEmpty()) return
    item(key = "upcoming-header") { SectionHeader(title = "即将开始", count = matches.size) }
    items(matches, key = { "upcoming-${it.match.id}" }) { item ->
        val countdown = MatchSchedule.countdownLabel(item.startMillis, nowMillis, MatchSchedule.SITE_ZONE)
        CompactMatchRow(
            match = item.match,
            subtitle = "${item.match.league} · $countdown",
            onClick = { onMatchClick(item.match) }
        )
    }
}

private fun LazyListScope.earlierSection(
    matches: List<TimedMatch>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onMatchClick: (Match) -> Unit
) {
    if (matches.isEmpty()) return
    item(key = "earlier-toggle") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = if (expanded) "收起" else "展开", onClick = onToggle),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("开赛超过 4 小时 · ${matches.size} 场", color = JrsColors.TextSecondary, fontSize = 13.sp)
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = JrsColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
    if (!expanded) return
    items(matches, key = { "earlier-${it.match.id}" }) { item ->
        CompactMatchRow(
            match = item.match,
            subtitle = "${item.match.league} · ${startDateLabel(item.startMillis)}",
            onClick = { onMatchClick(item.match) }
        )
    }
}

@Composable
private fun SectionHeader(title: String, count: Int, caption: String? = null, showDot: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showDot) Box(Modifier.size(8.dp).background(JrsColors.Accent, CircleShape))
            Text(title, color = JrsColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(
                text = "$count",
                color = JrsColors.TextMuted,
                fontFamily = JrsFonts.Condensed,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        }
        if (caption != null) Text(caption, color = JrsColors.TextMuted, fontSize = 11.sp)
    }
}

@Composable
private fun StatusLine(state: MatchListUiState.Success, nowMillis: Long) {
    val today = Instant.ofEpochMilli(nowMillis).atZone(MatchSchedule.SITE_ZONE).toLocalDate()
    val weekday = today.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.CHINA)
    val updated = if (state.refreshing) "正在更新比赛…" else
        "更新于 ${DateFormat.format("HH:mm", state.updatedAtMillis)}"
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("${today.monthValue}月${today.dayOfMonth}日 $weekday · $updated", color = JrsColors.TextMuted, fontSize = 12.sp)
        Text("共 ${state.matches.size} 场", color = JrsColors.TextMuted, fontSize = 12.sp)
    }
}

private fun startDateLabel(startMillis: Long?): String {
    if (startMillis == null) return "时间待定"
    val date = Instant.ofEpochMilli(startMillis).atZone(MatchSchedule.SITE_ZONE).toLocalDate()
    return "${date.monthValue}月${date.dayOfMonth}日"
}

@Composable
private fun ErrorView(
    message: String,
    onRetry: () -> Unit,
    currentDomain: String,
    backupDomains: List<String>,
    onSwitchDomain: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("比赛列表加载失败", color = JrsColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(text = message, color = JrsColors.TextSecondary, fontSize = 13.sp)
        Text(
            text = "当前节点：$currentDomain",
            color = JrsColors.TextMuted,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace
        )
        Button(
            onClick = onRetry,
            modifier = Modifier.heightIn(min = 44.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = JrsColors.Accent)
        ) {
            Text("重试", color = JrsColors.OnAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (backupDomains.isNotEmpty()) {
            Text(text = "备用节点", color = JrsColors.TextSecondary, fontSize = 13.sp)
            backupDomains.forEach { domain ->
                OutlinedButton(
                    onClick = { onSwitchDomain(domain) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = JrsColors.TextPrimary),
                    border = BorderStroke(1.dp, JrsColors.Outline)
                ) {
                    Text(domain, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
