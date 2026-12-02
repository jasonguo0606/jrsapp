package com.jrsapp.data.model

import java.io.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class F1Session(
    val grandPrix: String,
    val phase: String,
    val start: Instant
) : Serializable {
    fun format(pattern: String): String = DateTimeFormatter.ofPattern(pattern, Locale.CHINA)
        .withZone(BEIJING).format(start)

    // 2026 纬来节目表（北京时间）：https://sport.videoland.com.tw/event/20260301/
    val broadcastTime: String? get() = when {
        grandPrix == "阿布扎比大奖赛" && phase == "排位赛" && start == Instant.parse("2026-12-05T14:00:00Z") -> "21:30"
        grandPrix == "阿布扎比大奖赛" && phase == "正赛" && start == Instant.parse("2026-12-06T13:00:00Z") -> "20:30"
        else -> null
    }

    companion object {
        val BEIJING: ZoneId = ZoneId.of("Asia/Shanghai")
    }
}
