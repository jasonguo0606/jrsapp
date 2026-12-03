package com.jrsapp.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.jrsapp.data.model.Match
import com.jrsapp.ui.theme.JrsColors
import com.jrsapp.ui.theme.JrsFonts

private val OngoingCardShape = RoundedCornerShape(18.dp)
private val CompactCardShape = RoundedCornerShape(16.dp)

internal fun clockText(time: String): String = time.substringAfter(' ', time).trim()

@Composable
internal fun OngoingMatchCard(item: TimedMatch, onClick: () -> Unit) {
    val match = item.match
    Surface(
        shape = OngoingCardShape,
        color = JrsColors.Card,
        border = BorderStroke(1.dp, JrsColors.CardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(OngoingCardShape)
            .clickable(onClickLabel = "观看 ${match.homeTeam} 对 ${match.awayTeam}", onClick = onClick)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LeagueText(match.league, fontSize = 14)
                ElapsedChip(MatchSchedule.elapsedLabel(item.minutesSinceStart ?: 0))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TeamColumn(match.homeTeam, match.homeLogoUrl, Modifier.weight(1f))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = clockText(match.time),
                        color = JrsColors.TextPrimary,
                        fontFamily = JrsFonts.CondensedBold,
                        fontWeight = FontWeight.Bold,
                        fontSize = 40.sp
                    )
                    Text("开赛", color = JrsColors.TextMuted, fontSize = 11.sp)
                }
                TeamColumn(match.awayTeam, match.awayLogoUrl, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(JrsColors.CardFooter)
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${match.streamUrls.size} 条播放线路", color = JrsColors.TextSecondary, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("观看直播", color = JrsColors.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = JrsColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun CompactMatchRow(match: Match, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(CompactCardShape)
            .background(JrsColors.CompactCard)
            .border(1.dp, JrsColors.CompactBorder, CompactCardShape)
            .clickable(onClickLabel = "查看 ${match.homeTeam} 对 ${match.awayTeam} 的播放线路", onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            TeamLogo(match.homeTeam, match.homeLogoUrl, 32.dp)
            Spacer(Modifier.width(10.dp))
            TeamName(match.homeTeam, fontSize = 15, weight = FontWeight.Medium)
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(min = 84.dp).padding(horizontal = 6.dp)
        ) {
            Text(
                text = clockText(match.time),
                color = JrsColors.TextPrimary,
                fontFamily = JrsFonts.CondensedBold,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
            Text(subtitle, color = JrsColors.TextMuted, fontSize = 11.sp, maxLines = 1)
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            TeamName(
                name = match.awayTeam,
                fontSize = 15,
                weight = FontWeight.Medium,
                modifier = Modifier.weight(1f, fill = false),
                textAlign = TextAlign.End
            )
            Spacer(Modifier.width(10.dp))
            TeamLogo(match.awayTeam, match.awayLogoUrl, 32.dp)
        }
    }
}

@Composable
internal fun LeagueText(league: String, fontSize: Int) {
    Text(
        text = league,
        color = JrsColors.TextSecondary,
        fontFamily = JrsFonts.Condensed,
        fontWeight = FontWeight.SemiBold,
        fontSize = fontSize.sp,
        letterSpacing = 1.sp
    )
}

@Composable
internal fun ElapsedChip(text: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(JrsColors.AccentContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.size(6.dp).background(JrsColors.Accent, CircleShape))
        Text(text, color = JrsColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TeamColumn(name: String, logoUrl: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TeamLogo(name, logoUrl, 48.dp)
        TeamName(name, fontSize = 15, weight = FontWeight.Bold)
    }
}

@Composable
private fun TeamName(
    name: String,
    fontSize: Int,
    weight: FontWeight,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null
) {
    Text(
        text = name,
        color = JrsColors.TextPrimary,
        fontSize = fontSize.sp,
        fontWeight = weight,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
    )
}

@Composable
internal fun TeamLogo(name: String, url: String, size: Dp) {
    if (url.isBlank()) {
        Box(
            modifier = Modifier.size(size).background(JrsColors.Outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name.take(1),
                color = JrsColors.TextPrimary,
                fontSize = (size.value * 0.38f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size)
        )
    }
}
