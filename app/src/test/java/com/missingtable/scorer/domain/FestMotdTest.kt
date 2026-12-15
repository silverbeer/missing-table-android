package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.ConferenceLine
import com.missingtable.scorer.data.api.DivisionRef
import com.missingtable.scorer.data.api.FormEntry
import com.missingtable.scorer.data.api.MatchSummary
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.MatchupSide
import com.missingtable.scorer.data.api.TeamDossier
import com.missingtable.scorer.data.api.ToolError
import com.missingtable.scorer.data.api.TournamentMotd
import com.missingtable.scorer.data.api.TournamentMotdResponse
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-1950: the android port of web tournamentMotd.spec.js / festMotd*.spec.js. */
class FestMotdTest {

    private fun match(id: Int, date: String = "2026-12-03", age: Int? = 5) =
        MatchSummary(id = id, matchDate = date, homeTeamId = 1, awayTeamId = 2, ageGroupId = age)

    private fun pick(id: Int, date: String = "2026-12-03", age: Int? = 5, stage: String? = "ad_cup") =
        TournamentMotd(matchDate = date, ageGroupId = age, stage = stage, match = match(id, date, age))

    // ── picksForView ────────────────────────────────────────────────────────

    @Test fun `only the viewed day's picks`() {
        val picks = listOf(pick(1, "2026-12-02"), pick(2, "2026-12-03"))
        assertEquals(listOf(2), FestMotd.picksForView(picks, "2026-12-03").map { it.match.id })
    }

    @Test fun `no day is no banner`() {
        assertTrue(FestMotd.picksForView(listOf(pick(1)), null).isEmpty())
    }

    @Test fun `age group narrows, never another age's pick`() {
        val picks = listOf(pick(1, age = 5), pick(2, age = 6))
        assertEquals(listOf(2), FestMotd.picksForView(picks, "2026-12-03", ageGroupId = 6).map { it.match.id })
        assertEquals(2, FestMotd.picksForView(picks, "2026-12-03").size)
    }

    @Test fun `stage narrows, null stage is one banner per stage`() {
        val picks = listOf(pick(1, stage = "ad_cup"), pick(2, stage = "showcase"))
        assertEquals(listOf(2), FestMotd.picksForView(picks, "2026-12-03", stage = "showcase").map { it.match.id })
        assertEquals(2, FestMotd.picksForView(picks, "2026-12-03", stage = null).size)
    }

    @Test fun `pre-SB-1750 pick takes its match's age group`() {
        val p = TournamentMotd(matchDate = "2026-12-03", ageGroupId = null, stage = "", match = match(1, age = 7))
        assertEquals(1, FestMotd.picksForView(listOf(p), "2026-12-03", ageGroupId = 7).size)
    }

    @Test fun `pick without a stage is the no-round slot`() {
        val p = pick(1, stage = null)
        assertEquals("", FestMotd.pickStage(p))
        assertTrue(FestMotd.picksForView(listOf(p), "2026-12-03", stage = "ad_cup").isEmpty())
    }

    // ── state / score ───────────────────────────────────────────────────────

    @Test fun `in_progress is live and an unplayed match has no score`() {
        assertEquals(FestMotd.State.LIVE, FestMotd.state("in_progress"))
        assertEquals(FestMotd.State.FINAL, FestMotd.state("forfeit"))
        assertFalse(FestMotd.hasScore("scheduled", 0, 0))
        assertFalse(FestMotd.hasScore("completed", 1, null))
        assertTrue(FestMotd.hasScore("completed", 2, 1))
    }

    // ── copy ────────────────────────────────────────────────────────────────

    @Test fun `tidyCopy drops stage prefix and pathway tails`() {
        assertEquals(
            "IFA hosts NEFC",
            FestMotd.tidyCopy("AD Cup MOTD:  IFA (Pro Player Pathway) hosts NEFC", "AD Cup"),
        )
        assertEquals("Big one", FestMotd.tidyCopy("MOTD: Big one"))
    }

    @Test fun `reasons accept objects and strings, drop blanks`() {
        val reasons = listOf(
            buildJsonObject { put("text", "Unbeaten in 9"); put("kind", "form") },
            JsonPrimitive("Rivals"),
            buildJsonObject { put("text", "  ") },
        )
        assertEquals(listOf("Unbeaten in 9", "Rivals"), FestMotd.reasonTexts(reasons))
        assertTrue(FestMotd.reasonTexts(null).isEmpty())
    }

    @Test fun `banner reasons drop the slot-only line and, with the panel, table lines`() {
        val reasons = listOf(
            JsonPrimitive("U17 AD Cup"),
            JsonPrimitive("IFA: 1st of 12 in Northeast"),
            JsonPrimitive("NEFC's last 5 results: WWWDW"),
            JsonPrimitive("Rematch of last year's final"),
        )
        assertEquals(
            listOf("Rematch of last year's final"),
            FestMotd.bannerReasons(reasons, ageGroup = "U17", stageLabel = "AD Cup", tapeShown = true),
        )
        assertEquals(3, FestMotd.bannerReasons(reasons, ageGroup = "U17", stageLabel = "AD Cup", tapeShown = false).size)
    }

    @Test fun `shortConference strips league word and tail`() {
        assertEquals("Southeast", FestMotd.shortConference("Homegrown Southeast (Pro Player Pathway)"))
        assertNull(FestMotd.shortConference(" "))
    }

    // ── stats panel ─────────────────────────────────────────────────────────

    private fun line(kind: String, pos: Int?, noResults: Boolean = false) = ConferenceLine(
        kind = kind,
        division = DivisionRef(1, "Homegrown Northeast"),
        position = pos, tableSize = 12, wins = 7, draws = 2, losses = 1, ppg = 2.3, noResults = noResults,
    )

    private fun side(vararg lines: ConferenceLine, form: List<String> = emptyList()) = MatchupSide(
        dossier = TeamDossier(
            conferences = lines.toList(),
            form = form.mapIndexed { i, r -> FormEntry(matchId = i, result = r) },
        ),
    )

    @Test fun `tape side reads the league table, absent stays null`() {
        val s = FestMotd.tapeSide(side(line("league", 2), form = listOf("W", "X", "L", "D", "W", "W", "L")), "ad_cup")
        assertEquals("Northeast", s.conference)
        assertEquals(2, s.position)
        assertEquals("7-2-1", s.record)
        assertEquals("2.30", s.ppg)
        assertEquals(listOf("W", "L", "D", "W", "W"), s.form.map { it.result })
        assertEquals("2nd of 12 · Northeast", FestMotd.rankLine(s))
        assertEquals("7-2-1 · 2.30 pts/match", FestMotd.statsLine(s))

        val none = FestMotd.tapeSide(null, null)
        assertNull(none.position)
        assertNull(FestMotd.rankLine(none))
        assertNull(FestMotd.statsLine(none))
    }

    @Test fun `pathway pick prefers the pathway table, empty tables are skipped`() {
        val s = FestMotd.tapeSide(side(line("league", 4), line("pathway", 1)), "pro_player_pathway")
        assertEquals(1, s.position)
        val t = FestMotd.tapeSide(side(line("league", 4, noResults = true), line("pathway", 3)), "ad_cup")
        assertEquals(3, t.position)
    }

    @Test fun `failed dossier draws nothing`() {
        val failed = MatchupSide(dossier = TeamDossier(error = ToolError("x")))
        assertNull(FestMotd.tape(Matchup(failed, failed), "ad_cup"))
        assertNull(FestMotd.tape(null, "ad_cup"))
    }

    @Test fun `headline only from known top-three places`() {
        fun t(a: Int?, b: Int?) = FestMotd.Tape(
            FestMotd.TapeSide("N", a, 12, null, null, emptyList()),
            FestMotd.TapeSide("S", b, 12, null, null, emptyList()),
        )
        assertEquals("Both lead their conference", FestMotd.tapeHeadline(t(1, 1)))
        assertEquals("Both top 3 in their conference", FestMotd.tapeHeadline(t(1, 3)))
        assertNull(FestMotd.tapeHeadline(t(1, 4)))
        assertNull(FestMotd.tapeHeadline(t(1, null)))
    }

    // ── ranking link (SB-2003) ─────────────────────────────────────────────

    private fun leaguePick(age: String?, home: String?, away: String?) = TournamentMotd(
        matchDate = "2026-12-03",
        ageGroup = age,
        match = match(1).copy(homeTeamLeagueName = home, awayTeamLeagueName = away),
    )

    @Test fun `ranking link uses the teams' league when they agree, else Homegrown`() {
        assertEquals(Rankings.Preset("U17", "Academy"), FestMotd.rankingPreset(leaguePick("U17", "Academy", "Academy")))
        assertEquals(Rankings.Preset("U17", "Homegrown"), FestMotd.rankingPreset(leaguePick("U17", "Academy", "Homegrown")))
        assertEquals(Rankings.Preset("U16", "Academy"), FestMotd.rankingPreset(leaguePick("U16", "Academy", null)))
        assertEquals(Rankings.Preset("U15", "Homegrown"), FestMotd.rankingPreset(leaguePick("U15", null, null)))
    }

    @Test fun `no ranking link without a board for the age, unknown league falls back`() {
        assertNull(FestMotd.rankingPreset(leaguePick("U13", "Homegrown", "Homegrown")))
        assertNull(FestMotd.rankingPreset(leaguePick(null, "Homegrown", "Homegrown")))
        assertEquals(Rankings.Preset("U19", "Homegrown"), FestMotd.rankingPreset(leaguePick("U19", "Flex", "Flex")))
    }

    // ── decode ──────────────────────────────────────────────────────────────

    @Test fun `decodes the endpoint's shape, null reasons and extra fields`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        val body = """{"tournament_id":9,"match_date":"2026-12-03","motd":null,"picks":[
            {"tournament_id":9,"match_date":"2026-12-03","age_group_id":5,"age_group":"U16","stage":"ad_cup",
             "stage_label":"AD Cup","blurb":"Top of the table","reasons":[{"text":"Unbeaten","kind":"form"}],
             "selected_by":null,"selected_by_service":"motd-agent",
             "match":{"id":42,"match_date":"2026-12-03","home_team_id":1,"away_team_id":2,
               "home_team_name":"IFA","away_team_name":"NEFC","match_status":"scheduled","tournament_name":"2026 MLS NEXT Fest"}},
            {"match_date":"2026-12-03","stage":"","reasons":null,
             "match":{"id":43,"match_date":"2026-12-03","home_team_id":3,"away_team_id":4}}]}"""
        val r = json.decodeFromString<TournamentMotdResponse>(body)
        assertEquals(2, r.picks.size)
        assertEquals("AD Cup", r.picks[0].stageLabel)
        assertEquals(listOf("Unbeaten"), FestMotd.reasonTexts(r.picks[0].reasons))
        assertNull(r.picks[1].reasons)
        assertTrue(json.decodeFromString<TournamentMotdResponse>("""{"tournament_id":9,"picks":[]}""").picks.isEmpty())
    }
}
