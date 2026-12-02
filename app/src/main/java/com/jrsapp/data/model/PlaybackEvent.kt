package com.jrsapp.data.model

import java.io.Serializable

sealed interface PlaybackEvent {
    val id: String
    val title: String
    val lines: List<StreamLink>

    data class Basketball(val match: Match) : PlaybackEvent {
        override val id get() = match.id
        override val title get() = "${match.homeTeam} vs ${match.awayTeam}"
        override val lines get() = match.streamUrls
    }

    data class Videoland(val session: F1Session?) : PlaybackEvent, Serializable {
        override val id get() = "videoland-${session?.start ?: "channel"}"
        override val title get() = session?.let { "${it.grandPrix} · ${it.phase}" } ?: "纬来体育"
        override val lines get() = listOf(StreamLink("纬来体育", PAGE_URL))

        companion object {
            const val PAGE_URL = "https://m.jrskk.com/wlty.html"
        }
    }
}
