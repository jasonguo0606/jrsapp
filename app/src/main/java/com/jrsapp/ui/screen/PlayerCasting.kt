package com.jrsapp.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jrsapp.ui.theme.JrsColors

private val PBgBase    = JrsColors.Background
private val PBgCard    = JrsColors.CompactCard
private val PBdrCard   = JrsColors.CardBorder
private val PBdrLive   = JrsColors.AccentContainer
private val PAmber     = JrsColors.Accent
private val PTextTeam  = JrsColors.TextPrimary
private val PTextSub   = JrsColors.TextMuted
private val PTextStream = JrsColors.Accent

@Composable
internal fun CastStatusCard(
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
                        text = "停止",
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
internal fun CastDeviceDialog(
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
