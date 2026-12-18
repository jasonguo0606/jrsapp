package com.jrsapp.ui.screen

import com.jrsapp.data.model.Match
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class PictureMode(val label: String, val hint: String) {
    Fit("适应屏幕", "保持比例，显示完整画面"),
    Zoom("铺满裁切", "填满屏幕，边缘可能被裁掉"),
    Original("原始尺寸", "小画面不放大，大画面等比缩小")
}

internal fun pictureBounds(mode: PictureMode, width: Int, height: Int, videoWidth: Int, videoHeight: Int): Pair<Int, Int> {
    if (mode != PictureMode.Original || videoWidth <= 0 || videoHeight <= 0) return width to height
    val scale = min(1f, min(width.toFloat() / videoWidth, height.toFloat() / videoHeight))
    return (videoWidth * scale).roundToInt().coerceAtLeast(1) to
        (videoHeight * scale).roundToInt().coerceAtLeast(1)
}

internal fun gestureLevel(start: Float, deltaY: Float, height: Int): Float =
    (start - deltaY / (.75f * height.coerceAtLeast(1))).coerceIn(0f, 1f)

internal fun controlsHideDelayMillis(
    full: Boolean, panelOpen: Boolean, paused: Boolean, hasError: Boolean, hasPlayer: Boolean
): Long? = when {
    panelOpen -> null
    full -> 1_000L
    paused || hasError || !hasPlayer -> null
    else -> 3_000L
}

internal fun channelList(current: Match, previous: Match?, matches: List<Match>, now: Long): List<Match> {
    val schedule = MatchSchedule.sections(matches, now, MatchSchedule.SITE_ZONE)
    val ongoing = schedule.ongoing.filter { (it.startMillis ?: Long.MAX_VALUE) <= now }.map { it.match }
    return buildList {
        add(current)
        previous?.let { last -> add(matches.firstOrNull { it.id == last.id } ?: last) }
        addAll(ongoing)
    }.distinctBy { it.id }
}
