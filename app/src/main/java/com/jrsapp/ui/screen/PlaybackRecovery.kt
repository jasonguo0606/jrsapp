package com.jrsapp.ui.screen

import android.os.SystemClock
import com.jrsapp.data.model.StreamLink

/** The renderer can keep advancing audio and the playhead while video is frozen. */
internal class PlaybackWatchdog(startMs: Long) {
    enum class Event { NO_FIRST_FRAME, STALLED, STABLE }

    private var lastProgressMs = startMs
    private var lastFrame = 0L
    private var healthySince: Long? = null
    private var stableReported = false

    fun sample(nowMs: Long, frames: Long, buffering: Boolean): Event? {
        if (frames == 0L) {
            return if (nowMs - lastProgressMs >= 8_000) Event.NO_FIRST_FRAME else null
        }
        if (buffering || frames == lastFrame) {
            healthySince = null
            return if (nowMs - lastProgressMs >= 6_000) Event.STALLED else null
        }
        lastFrame = frames
        lastProgressMs = nowMs
        val start = healthySince ?: nowMs.also { healthySince = it }
        if (!stableReported && nowMs - start >= 15_000) {
            stableReported = true
            return Event.STABLE
        }
        return null
    }
}

/** One bounded recovery run. A brief flash of video must not replenish the budget. */
internal class PlaybackRecovery(private val now: () -> Long = SystemClock::elapsedRealtime) {
    private val failedPages = mutableSetOf<String>()
    private var steps = 0
    private var startedAt: Long? = null
    private var suspendedAt: Long? = null

    fun setRunning(running: Boolean) {
        if (!running) {
            if (suspendedAt == null) suspendedAt = now()
            return
        }
        val paused = suspendedAt ?: return
        startedAt = startedAt?.plus(now() - paused)
        suspendedAt = null
    }

    fun reset() {
        failedPages.clear()
        steps = 0
        startedAt = null
    }

    fun allowAttempt(): Boolean {
        val time = now()
        val start = startedAt ?: time.also { startedAt = it }
        if (steps >= 8 || time - start >= 45_000) return false
        steps++
        return true
    }

    fun next(selection: PlaybackSelection): PlaybackSelection? = with(selection) {
        if (!automatic || match == null) return null
        page?.let { failedPages.add(it.url) }
        if (sub >= 0) {
            subLines.nextUntried(sub)?.let { return copy(sub = it, recovered = false) }
        }
        event.lines.getOrNull(line)?.let { failedPages.add(it.url) }
        event.lines.nextUntried(line)?.let { PlaybackSelection(event, line = it) }
    }

    private fun List<StreamLink>.nextUntried(current: Int): Int? =
        (1 until size).map { (current + it) % size }.firstOrNull { get(it).url !in failedPages }
}
