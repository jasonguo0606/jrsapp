package com.jrsapp.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jrsapp.data.model.Match
import com.jrsapp.data.model.StreamLink
import com.jrsapp.ui.theme.JrsColors
import com.jrsapp.ui.theme.JrsFonts

private const val MAIN_LINE_COLUMNS = 3
private val TileShape = RoundedCornerShape(14.dp)
private val MonthDayTime = Regex("""(\d{1,2})-(\d{1,2})\s+(.+)""")

// "11-03 08:00" → "11月3日 08:00"
internal fun headerTime(time: String): String =
    MonthDayTime.matchEntire(time.trim())?.destructured
        ?.let { (month, day, clock) -> "${month.toInt()}月${day.toInt()}日 $clock" }
        ?: time.trim()

@Composable
internal fun PlayerHeader(
    title: String,
    subtitle: String,
    isCasting: Boolean,
    onBack: () -> Unit,
    onCast: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircleIconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = JrsColors.TextPrimary)
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = title,
                color = JrsColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = JrsColors.TextMuted,
                fontFamily = JrsFonts.Condensed,
                fontSize = 13.sp,
                letterSpacing = 1.sp
            )
        }
        if (onCast == null) Spacer(Modifier.size(44.dp)) else CircleIconButton(onClick = onCast) {
            Icon(
                Icons.Default.Cast,
                contentDescription = if (isCasting) "投屏中" else "投屏",
                tint = if (isCasting) JrsColors.Accent else JrsColors.TextPrimary
            )
        }
    }
}

@Composable
private fun CircleIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp).background(JrsColors.Card, CircleShape)
    ) { content() }
}

@Composable
internal fun MatchInfoStrip(match: Match, nowMillis: Long) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JrsColors.CompactCard)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            TeamLogo(match.homeTeam, match.homeLogoUrl, 36.dp)
            Spacer(Modifier.width(10.dp))
            StripTeamName(match.homeTeam)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = "VS",
                color = JrsColors.TextFaint,
                fontFamily = JrsFonts.CondensedBold,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = 2.sp
            )
            Text(
                text = MatchSchedule.statusLabel(match.time, nowMillis, MatchSchedule.SITE_ZONE),
                color = JrsColors.Accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(JrsColors.AccentContainer)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            StripTeamName(
                name = match.awayTeam,
                modifier = Modifier.weight(1f, fill = false),
                textAlign = TextAlign.End
            )
            Spacer(Modifier.width(10.dp))
            TeamLogo(match.awayTeam, match.awayLogoUrl, 36.dp)
        }
    }
}

@Composable
private fun StripTeamName(
    name: String,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null
) {
    Text(
        text = name,
        color = JrsColors.TextPrimary,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
    )
}

@Composable
internal fun PlayerSectionHeader(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = JrsColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        if (trailing != null) Text(trailing, color = JrsColors.TextMuted, fontSize = 12.sp)
    }
}

@Composable
internal fun MainLineGrid(lines: List<StreamLink>, selectedIndex: Int, status: String, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lines.withIndex().chunked(MAIN_LINE_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (index, link) ->
                    MainLineTile(
                        label = link.label,
                        selected = index == selectedIndex,
                        status = status,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(MAIN_LINE_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MainLineTile(label: String, selected: Boolean, status: String, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(TileShape)
            .background(if (selected) JrsColors.Accent else JrsColors.Card)
            .then(if (selected) Modifier else Modifier.border(1.dp, JrsColors.Outline, TileShape))
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            color = if (selected) JrsColors.OnAccent else JrsColors.TextPrimary,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        if (selected) Text(status, color = JrsColors.OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun SubLineList(lines: List<StreamLink>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        lines.forEachIndexed { index, link ->
            SubLineRow(label = link.label, selected = index == selectedIndex, onClick = { onSelect(index) })
        }
    }
}

@Composable
private fun SubLineRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(TileShape)
            .background(if (selected) JrsColors.AccentSelectedSurface else JrsColors.Card)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) JrsColors.Accent else JrsColors.Outline,
                shape = TileShape
            )
            .semantics { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = if (selected) JrsColors.TextPrimary else JrsColors.TextSecondary,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        if (selected) {
            Box(
                modifier = Modifier.size(24.dp).background(JrsColors.Accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = null, tint = JrsColors.OnAccent, modifier = Modifier.size(16.dp))
            }
        } else {
            Box(Modifier.size(22.dp).border(1.5.dp, JrsColors.TextFaint, CircleShape))
        }
    }
}

@Composable
internal fun PlaybackTip(automatic: Boolean, onAuto: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(TileShape)
            .background(JrsColors.CompactCard)
            .then(if (automatic) Modifier else Modifier.clickable(role = Role.Button, onClick = onAuto))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Outlined.Info, contentDescription = null, tint = JrsColors.TextMuted, modifier = Modifier.size(20.dp))
        Text(
            text = if (automatic) "播放中断时会自动重连，必要时切换线路" else "已固定手选线路",
            color = JrsColors.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (!automatic) Text("恢复自动选线", color = JrsColors.Accent, fontSize = 13.sp)
    }
}
