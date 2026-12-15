package com.jrsapp.ui.screen

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jrsapp.data.model.F1Session
import com.jrsapp.data.repository.F1Schedule
import com.jrsapp.data.repository.F1ScheduleRepository
import com.jrsapp.ui.theme.JrsColors
import com.jrsapp.ui.theme.JrsFonts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

class F1ScheduleViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = F1ScheduleRepository(application)
    private val result = MutableStateFlow<F1Schedule?>(null)
    val schedule = result.asStateFlow()
    private var requestedDay: LocalDate? = null
    private var loading: Job? = null

    fun load(day: LocalDate, refresh: Boolean = false): Job? {
        if (requestedDay == day && (loading?.isActive == true || !refresh)) return null
        loading?.cancel()
        if (requestedDay != day) result.value = null
        requestedDay = day
        loading = viewModelScope.launch {
            result.value = try {
                repository.load(day, refresh)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                result.value?.copy(cached = true) ?: F1Schedule(emptyList(), cached = false, incomplete = true)
            }
        }
        return loading
    }
}

@Composable
internal fun F1ScheduleContent(schedule: F1Schedule?, onOpen: (F1Session?) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("未来 14 天", color = JrsColors.TextSecondary, fontSize = 13.sp)
                Text("北京时间", color = JrsColors.TextMuted, fontSize = 13.sp)
            }
        }
        if (schedule == null) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = JrsColors.Accent) }
        } else {
            if (schedule.incomplete || schedule.cached) {
                item {
                    Text(
                        if (schedule.incomplete) "部分赛历未能加载，可下拉刷新" else "赛历更新失败，已显示已保存的赛程",
                        fontSize = 13.sp, color = JrsColors.Accent
                    )
                }
            }
            if (schedule.sessions.isEmpty() && !schedule.incomplete) {
                item { Text("未来 14 天暂无 F1 赛事", Modifier.padding(vertical = 20.dp), color = JrsColors.TextSecondary) }
            }
            schedule.sessions.groupBy { it.grandPrix }.forEach { (grandPrix, sessions) ->
                item(key = grandPrix) {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp)) {
                        Text(grandPrix, color = JrsColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        val first = sessions.first()
                        val last = sessions.last()
                        val range = when {
                            first.format("M月d日") == last.format("M月d日") -> first.format("M月d日")
                            first.format("M") == last.format("M") -> "${first.format("M月d日")} – ${last.format("d日")}"
                            else -> "${first.format("M月d日")} – ${last.format("M月d日")}"
                        }
                        Text(range, color = JrsColors.TextMuted, fontSize = 13.sp)
                    }
                }
                items(sessions, key = { "${it.grandPrix}-${it.start}-${it.phase}" }) { session ->
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(shape).background(JrsColors.Card)
                            .border(1.dp, JrsColors.CardBorder, shape)
                            .clickable(role = Role.Button) { onOpen(session) }
                            .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.width(83.dp)) {
                            Text(session.format("HH:mm"), color = JrsColors.TextPrimary, fontFamily = JrsFonts.CondensedBold, fontSize = 23.sp)
                            Text(session.format("MM/dd E"), color = JrsColors.TextMuted, fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(1.dp).height(32.dp).background(JrsColors.Outline))
                        Text(session.phase, Modifier.weight(1f).padding(start = 16.dp),
                            color = JrsColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = JrsColors.TextMuted)
                    }
                }
            }
        }
        item {
            TextButton(onClick = { onOpen(null) }) {
                Text("打开纬来体育频道", color = JrsColors.Accent)
            }
        }
    }
}

@Composable
internal fun F1ChannelInfo(session: F1Session?) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (session?.broadcastTime == null) "直播频道" else "本场频道", color = JrsColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Row(
            Modifier.fillMaxWidth().background(JrsColors.Card, RoundedCornerShape(14.dp)).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("纬来体育", Modifier.weight(1f), color = JrsColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            val label = session?.broadcastTime?.let { "$it 开播" } ?: "频道直播"
            Text(label, color = JrsColors.TextSecondary, fontSize = 13.sp)
            Icon(Icons.Default.Check, contentDescription = "已选频道", tint = JrsColors.Accent,
                modifier = Modifier.padding(start = 10.dp).size(20.dp))
        }
        if (session != null && session.broadcastTime == null) {
            Text("本场转播时间待确认。", color = JrsColors.TextMuted, fontSize = 13.sp)
        }
    }
}
