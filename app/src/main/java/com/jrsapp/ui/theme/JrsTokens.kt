package com.jrsapp.ui.theme

import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

// 方案 A「记分牌」：纯黑底 + 琥珀金，数字用窄体
object JrsColors {
    val Background = Color(0xFF0A0A0B)
    val Card = Color(0xFF16171A)
    val CardBorder = Color(0xFF24252A)
    val CardFooter = Color(0xFF1B1C20)
    val CompactCard = Color(0xFF121316)
    val CompactBorder = Color(0xFF1F2024)
    val Outline = Color(0xFF2A2B30)
    val Accent = Color(0xFFF5B83D)
    val AccentContainer = Color(0xFF2A2210)
    val AccentSelectedSurface = Color(0xFF1F1A0E)
    val OnAccent = Color(0xFF111113)
    val TextPrimary = Color(0xFFF4F4F5)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextMuted = Color(0xFF8B8B94)
    val TextFaint = Color(0xFF71717A)
    val Error = Color(0xFFFF7A7F)
}

object JrsFonts {
    // 系统自带的 Roboto Condensed，不额外打包字体文件
    // 单个 Typeface 包装成的 FontFamily 不响应 FontWeight，所以粗体单独建一个
    val Condensed: FontFamily = FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL))
    val CondensedBold: FontFamily = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
}
