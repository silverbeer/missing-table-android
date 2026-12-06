package com.missingtable.scorer.data.api

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A Fest match's sides (SB-2056, web SB-2054). A team's page and a club day
 * carry `home_team_league` / `away_team_league`; a day page, and any server
 * before the change, does not. Both must decode, the latter to null.
 */
class TournamentMatchSidesDecodeTest {
    // As MtApp's.
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private fun page(extra: String) = """{"matches":[{"id":7,"age_group":{"id":7,"name":"U19"},
        "home_team":{"id":22,"name":"NEFC"},"away_team":{"id":31,"name":"NEFC South"},
        "home_team_league_name":"Academy"$extra}],"total":1,"limit":50,"offset":0}"""

    @Test
    fun `sides decode when sent`() {
        val m = json.decodeFromString<TournamentMatchPage>(
            page(""","home_team_league":"Homegrown","away_team_league":"Academy""""),
        ).matches.single()
        assertEquals("Homegrown", m.homeTeamLeague)
        assertEquals("Academy", m.awayTeamLeague)
    }

    @Test
    fun `explicit null sides decode to null`() {
        val m = json.decodeFromString<TournamentMatchPage>(
            page(""","home_team_league":null,"away_team_league":null"""),
        ).matches.single()
        assertNull(m.homeTeamLeague)
        assertNull(m.awayTeamLeague)
    }

    @Test
    fun `a page without sides still decodes, with no side`() {
        val m = json.decodeFromString<TournamentMatchPage>(page("")).matches.single()
        assertEquals(22, m.homeTeam?.id)
        // The team row's own league is not its Fest side.
        assertNull(m.homeTeamLeague)
        assertNull(m.awayTeamLeague)
    }
}
