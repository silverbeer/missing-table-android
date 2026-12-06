package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.TeamRef
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.data.api.TournamentTeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FestTeamsTest {

    private val ifa = TournamentTeam(
        teamId = 12, name = "IFA", clubName = "Intercontinental Football Academy",
        ageGroups = listOf(AgeGroupDto(3, "U15")), league = "Homegrown",
    )

    @Test
    fun `query needs two trimmed characters`() {
        assertNull(FestTeams.query(""))
        assertNull(FestTeams.query(" i "))
        assertEquals("if", FestTeams.query(" if "))
    }

    @Test
    fun `subtitle names club, ages and league`() {
        assertEquals("Intercontinental Football Academy · U15 · Homegrown", FestTeams.subtitle(ifa))
    }

    @Test
    fun `unknown league is not claimed and same-name club is not repeated`() {
        val t = ifa.copy(clubName = "IFA", league = null, leagueKnown = false)
        assertEquals("U15", FestTeams.subtitle(t))
        assertEquals("U15", FestTeams.subtitle(ifa.copy(clubName = "IFA", league = "Academy", leagueKnown = false)))
    }

    @Test
    fun `chip label adds ages unless the name has them`() {
        assertEquals("IFA · U15", FestTeams.chipLabel(ifa))
        assertEquals("IFA U15", FestTeams.chipLabel(ifa.copy(name = "IFA U15")))
        assertEquals("IFA", FestTeams.chipLabel(ifa.copy(ageGroups = emptyList())))
    }

    // ── HG / AD (SB-2056) ────────────────────────────────────────────────────
    // NEFC brings three U19 teams to Fest: NEFC (Homegrown), NEFC Academy and
    // NEFC South (both Academy). The default team knows no side: most don't.

    private val u19 = AgeGroupDto(7, "U19")
    private val nefc = TournamentTeam(teamId = 22, name = "NEFC", clubId = 5, ageGroups = listOf(u19), league = null)

    private fun match(home: Int, away: Int, homeLeague: String? = null, awayLeague: String? = null) = TournamentMatch(
        id = home * 100 + away, ageGroup = u19,
        homeTeam = TeamRef(home), awayTeam = TeamRef(away),
        homeTeamLeague = homeLeague, awayTeamLeague = awayLeague,
    )

    @Test
    fun `side badge is HG or AD, else nothing`() {
        assertEquals("HG", FestTeams.sideBadge("Homegrown"))
        assertEquals("AD", FestTeams.sideBadge("Academy"))
        assertNull(FestTeams.sideBadge(null))
        assertNull(FestTeams.sideBadge("Pro Player Pathway"))
        assertNull(FestTeams.sideBadge(""))
    }

    @Test
    fun `side comes from the search result first`() {
        assertEquals("HG", FestTeams.side(nefc.copy(league = "Homegrown")))
        // The search result wins over a match that says otherwise.
        assertEquals("AD", FestTeams.side(nefc.copy(league = "Academy"), listOf(match(22, 9, homeLeague = "Homegrown"))))
    }

    @Test
    fun `side falls back to the team's own side of its matches`() {
        assertEquals("HG", FestTeams.side(nefc, listOf(match(22, 9, homeLeague = "Homegrown", awayLeague = "Academy"))))
        assertEquals("AD", FestTeams.side(nefc, listOf(match(9, 22, homeLeague = "Homegrown", awayLeague = "Academy"))))
        // A match whose side is unknown is skipped for one that knows it.
        assertEquals("AD", FestTeams.side(nefc, listOf(match(22, 9), match(9, 22, awayLeague = "Academy"))))
    }

    @Test
    fun `an opponent's side is never the team's`() {
        assertNull(FestTeams.side(nefc, listOf(match(9, 22, homeLeague = "Homegrown"))))
        assertNull(FestTeams.side(nefc, listOf(match(9, 8, homeLeague = "Homegrown", awayLeague = "Academy"))))
    }

    @Test
    fun `unknown side shows nothing, whatever the name says`() {
        assertNull(FestTeams.side(nefc))
        assertNull(FestTeams.side(nefc.copy(name = "NEFC Academy"), listOf(match(22, 9))))
    }

    @Test
    fun `a failed lookup claims no side`() {
        assertNull(FestTeams.side(nefc.copy(league = null, leagueKnown = false)))
        assertNull(FestTeams.side(nefc.copy(league = "Academy", leagueKnown = false)))
        // …but the team's matches may still know it.
        assertEquals("HG", FestTeams.side(nefc.copy(leagueKnown = false), listOf(match(22, 9, homeLeague = "Homegrown"))))
    }

    @Test
    fun `chip reads team, side, age and splits off the name`() {
        assertEquals("NEFC · HG · U19", FestTeams.chipLabel(nefc, "HG"))
        assertEquals("NEFC · U19", FestTeams.chipLabel(nefc, null))
        assertEquals("NEFC South" to " · AD · U19", FestTeams.chipParts(nefc.copy(name = "NEFC South"), "AD"))
        assertEquals("NEFC U19" to " · AD", FestTeams.chipParts(nefc.copy(name = "NEFC U19"), "AD"))
    }

    @Test
    fun `a match side badge reads the right side`() {
        val m = match(22, 9, homeLeague = "Homegrown", awayLeague = "Academy")
        assertEquals("HG", FestTeams.sideBadge(m, home = true))
        assertEquals("AD", FestTeams.sideBadge(m, home = false))
        assertNull(FestTeams.sideBadge(match(22, 9), home = true))
    }

    @Test
    fun `age options merge search and match ages, youngest first`() {
        val club = ifa.copy(ageGroups = listOf(AgeGroupDto(5, "U17"), AgeGroupDto(3, "U15"), AgeGroupDto(7, "U19")))
        val m = TournamentMatch(id = 1, ageGroup = AgeGroupDto(4, "U16"))
        assertEquals(listOf("U15", "U16", "U17", "U19"), FestTeams.ageOptions(club, listOf(m)).map { it.name })
        assertEquals(1, FestTeams.ageOptions(ifa, listOf(m.copy(ageGroup = AgeGroupDto(3, "U15")))).size)
    }
}
