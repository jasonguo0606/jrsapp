package com.jrsapp.data.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchParserTest {

    @Test
    fun summerLeagueIsClassifiedAsNba() {
        assertTrue(MatchParser.isNba("夏季联赛"))
    }

    @Test
    fun onlyBasketballLeaguesEnterTheMatchList() {
        val leagues = listOf("NBA", "CBA", "赛车", "夏季联赛", "足球", "国际篮球")
        assertEquals(listOf("NBA", "CBA", "夏季联赛", "国际篮球"), leagues.filter(MatchParser::isBasketball))
    }
}
