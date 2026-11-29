package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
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
        assertEquals("IFA U15", FestTeams.chipLabel(ifa))
        assertEquals("IFA U15", FestTeams.chipLabel(ifa.copy(name = "IFA U15")))
        assertEquals("IFA", FestTeams.chipLabel(ifa.copy(ageGroups = emptyList())))
    }
}
