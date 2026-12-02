package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.ConferenceLine
import com.missingtable.scorer.data.api.DivisionRef
import com.missingtable.scorer.data.api.DossierContext
import com.missingtable.scorer.data.api.DossierTotals
import com.missingtable.scorer.data.api.FormEntry
import com.missingtable.scorer.data.api.KeyWin
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.MatchupSide
import com.missingtable.scorer.data.api.ScoutingBadge
import com.missingtable.scorer.data.api.TeamDossier
import com.missingtable.scorer.data.api.TeamRef
import com.missingtable.scorer.data.api.ToolError
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoutingTest {

    private val line = ConferenceLine(
        kind = "league", competition = "League", division = DivisionRef(1, "Northeast", "Homegrown"),
        league = "Homegrown", position = 3, tableSize = 12, wins = 7, draws = 2, losses = 1,
        gfPerGame = 2.25, gaPerGame = 0.8,
    )

    @Test
    fun `offered only for a tournament match not refused`() {
        assertTrue(Scouting.offered(1, 9, refused = false))
        assertFalse(Scouting.offered(1, null, refused = false))
        assertFalse(Scouting.offered(null, 9, refused = false))
        assertFalse(Scouting.offered(1, 9, refused = true))
    }

    @Test
    fun `empty only when both sides were checked and have no totals`() {
        val none = MatchupSide(TeamDossier())
        val some = MatchupSide(TeamDossier(totals = DossierTotals(4)))
        val failed = MatchupSide(TeamDossier(error = ToolError("unavailable", "x")))
        assertTrue(Scouting.isEmpty(Matchup(none, none)))
        assertFalse(Scouting.isEmpty(Matchup(none, some)))
        assertFalse(Scouting.isEmpty(Matchup(none, failed)))
        assertFalse(Scouting.isEmpty(null))
        assertNull(Scouting.usable(failed))
    }

    @Test
    fun `labels name playing up, older and small sample`() {
        val d = TeamDossier(
            context = DossierContext(AgeGroupDto(2, "U14")),
            flags = listOf("playing_up", "playing_up_inferred", "low_sample"),
        )
        assertEquals(listOf("Playing up from U14 (inferred)", "Small sample"), Scouting.labels(d))
        assertEquals(listOf("Playing up", "Older age group"), Scouting.labels(TeamDossier(flags = listOf("playing_up", "playing_down"))))
    }

    @Test
    fun `ordinals`() {
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "112th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 112).map(Scouting::ordinal))
    }

    @Test
    fun `standing line, absent reads as a dash`() {
        assertEquals("Homegrown", Scouting.kindLabel(line))
        assertEquals("Flex", Scouting.kindLabel(line.copy(kind = "flex")))
        assertEquals("Pro Player Pathway", Scouting.kindLabel(line.copy(kind = "pathway")))
        assertEquals("3rd of 12", Scouting.position(line))
        assertEquals("—", Scouting.position(line.copy(position = null)))
        assertEquals("7-2-1", Scouting.record(line))
        assertEquals("—-—-—", Scouting.record(line.copy(wins = null, draws = null, losses = null)))
        assertEquals("GF 2.3 · GA 0.8", Scouting.gfGa(line))
        assertEquals("GF — · GA —", Scouting.gfGa(line.copy(gfPerGame = null, gaPerGame = null)))
    }

    @Test
    fun `key win context`() {
        val w = KeyWin(1, TeamRef(5, "Albion"), "Southwest", 2, 14, "3-1")
        assertEquals("(2nd of 14 in Southwest)", Scouting.keyWinContext(w))
        assertNull(Scouting.keyWinContext(w.copy(opponentPosition = null)))
        // SB-1963: age and league go, so the opponent's name keeps its room.
        assertEquals(
            "(6th of 19 in Northeast)",
            Scouting.keyWinContext(w.copy(opponentPosition = 6, opponentTableSize = 19, opponentConference = "U17 Homegrown Northeast")),
        )
        assertEquals("(6th of 19)", Scouting.keyWinContext(w.copy(opponentPosition = 6, opponentTableSize = 19, opponentConference = " ")))
    }

    @Test
    fun `form reads oldest to newest`() {
        val d = TeamDossier(form = listOf(FormEntry(3, result = "W"), FormEntry(2, result = "D"), FormEntry(1, result = "L")))
        val f = Scouting.formOldestFirst(d)
        assertEquals(listOf(1, 2, 3), f.map { it.matchId })
        assertEquals("Last 3 results, oldest to newest: Loss, Draw, Win", Scouting.formLabel(f))
        assertNull(Scouting.formLabel(emptyList()))
    }

    @Test
    fun `form chip title`() {
        val f = FormEntry(1, "2026-11-21", TeamRef(4, "AC River"), "1-1", "D")
        assertEquals("Draw 1-1 v AC River, Nov 21", Scouting.formChipTitle(f))
        assertEquals("Win (forfeit)", Scouting.formChipTitle(FormEntry(2, result = "W", forfeit = true)))
    }

    @Test
    fun `badge text`() {
        val b = ScoutingBadge("f1", "Goals for per game", "Homegrown", "U15", 2, 134)
        assertEquals("2nd in U15 Homegrown goals for per game, of 134 teams", Scouting.badgeText(b))
        assertEquals("1st in U15 Homegrown clean sheets (GA=0), of 1 team", Scouting.badgeText(b.copy(title = "Clean sheets (GA=0)", rank = 1, of = 1)))
    }

    @Test
    fun `parses a matchup the backend sends`() {
        val json = """
            {"match":{"id":12495,"date":"2026-12-10","age_group":{"id":3,"name":"U15"}},
             "scouting_relevant":true,
             "home":{"dossier":{"team":{"id":12,"name":"IFA","club_name":"IFA","logo_url":null,"pro_academy":false},
                "age_group":{"id":3,"name":"U15"},
                "conferences":[{"kind":"league","competition":"League","division":{"id":1,"name":"Northeast","league":"Homegrown"},
                   "league":"Homegrown","position":3,"table_size":12,"played":10,"wins":7,"draws":2,"losses":1,
                   "gf_per_game":2.3,"ga_per_game":0.8,"low_sample":false,"no_results":false,"fact_ids":[]}],
                "totals":{"played":10,"wins":7,"draws":2,"losses":1,"goals_for":23,"goals_against":8,"clean_sheets":4},
                "key_wins":[{"match_id":5,"date":"2026-10-01","competition":"League","opponent":{"id":7,"name":"Albion","club_name":null},
                   "opponent_conference":"Northeast","opponent_position":1,"opponent_table_size":12,"opponent_pro_academy":false,
                   "top_third":true,"score":"2-1","kind":"top_third","fact_id":"x"}],
                "form":[{"match_id":5,"date":"2026-10-01","opponent":{"id":7,"name":"Albion"},"score":"2-1","result":"W","competition":"League","forfeit":false}],
                "flags":[],"facts":[],"coverage":{"results_counted":10,"tables_loaded":1}},
              "badges":[{"board":"gf_pg","title":"Goals for per game","league_id":1,"league":"Homegrown","age_group":"U15","rank":2,"of":134,"value":2.3,"fact_id":"b1","text":"t"}],
              "badges_note":"n"},
             "away":{"dossier":{"error":{"kind":"unavailable","message":"x"},"flags":[]},"badges":null},
             "previous_meetings":[],"error":null}
        """.trimIndent()
        val m = Json { ignoreUnknownKeys = true; explicitNulls = false }.decodeFromString(Matchup.serializer(), json)
        assertEquals("IFA", m.home?.dossier?.team?.name)
        assertEquals(1, m.home?.badges?.size)
        assertNull(Scouting.usable(m.away))
        assertFalse(Scouting.isEmpty(m))
    }
}
