package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.LeaderRow
import com.missingtable.scorer.data.api.LeaderTeam
import com.missingtable.scorer.data.api.LeaderboardsCoverage
import com.missingtable.scorer.data.api.LeaderboardsResult
import com.missingtable.scorer.data.api.StatBoard
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RankingsTest {

    private fun row(rank: Int?, value: Double? = null, id: Int = rank ?: 0) =
        LeaderRow(rank = rank, team = LeaderTeam(id, "Team $id"), value = value, gp = 8, w = 6, d = 2, l = 0)

    @Test
    fun `boards in the web's order, unknown dropped`() {
        val r = LeaderboardsResult(boards = listOf(StatBoard("gf_pg"), StatBoard("total_gf"), StatBoard("ppg")))
        assertEquals(listOf("ppg", "gf_pg"), Rankings.boards(r).map { it.key })
        assertEquals("ppg", Rankings.resolveBoard(Rankings.boards(r), "nope")?.key)
        assertEquals("gf_pg", Rankings.resolveBoard(Rankings.boards(r), "gf_pg")?.key)
        assertNull(Rankings.resolveBoard(emptyList(), "ppg"))
    }

    @Test
    fun `empty with a reason, or with no rows anywhere`() {
        assertTrue(Rankings.isEmpty(LeaderboardsResult(reason = "No U19 results yet")))
        assertTrue(Rankings.isEmpty(LeaderboardsResult(boards = listOf(StatBoard("ppg")))))
        assertFalse(Rankings.isEmpty(LeaderboardsResult(boards = listOf(StatBoard("ppg")), unranked = listOf(row(null)))))
        assertFalse(Rankings.isEmpty(LeaderboardsResult(boards = listOf(StatBoard("ppg", rows = listOf(row(1)))))))
        assertFalse(Rankings.isEmpty(null))
    }

    @Test
    fun `coverage line`() {
        val r = LeaderboardsResult(league = "Homegrown", ageGroup = AgeGroupDto(3, "U15"), coverage = LeaderboardsCoverage(84, 8, 6))
        assertEquals("84 U15 Homegrown teams · 8 conferences · min 6 matches", Rankings.coverageLine(r, "U16"))
        val one = r.copy(ageGroup = null, coverage = LeaderboardsCoverage(1, 1, 6))
        assertEquals("1 U16 Homegrown team · 1 conference · min 6 matches", Rankings.coverageLine(one, "U16"))
        assertNull(Rankings.coverageLine(LeaderboardsResult(), "U15"))
    }

    @Test
    fun `ties read T`() {
        val rows = listOf(row(1, id = 1), row(1, id = 2), row(3, id = 3), row(null, id = 4))
        assertEquals(listOf("T1", "T1", "3", "—"), rows.indices.map { Rankings.rankLabel(rows, it) })
    }

    @Test
    fun `values per board`() {
        val perGame = StatBoard("ppg", variant = "per_game")
        assertEquals("2.14", Rankings.formatValue(perGame, row(1, 2.1428)))
        assertEquals("—", Rankings.formatValue(perGame, row(1, null)))
        val gd = StatBoard("gd_pg", variant = "per_game")
        assertEquals("+1.20", Rankings.formatValue(gd, row(1, 1.2)))
        assertEquals("-0.50", Rankings.formatValue(gd, row(1, -0.5)))
        assertEquals("0.00", Rankings.formatValue(gd, row(1, 0.0)))
        assertEquals("6-2-0", Rankings.formatValue(StatBoard("unbeaten"), row(1)))
        assertEquals("—", Rankings.formatValue(StatBoard("unbeaten"), row(1).copy(w = null)))
        assertEquals("2 of 3", Rankings.formatValue(StatBoard("pro_wins"), row(1, 2.0).copy(proGames = 3)))
        assertEquals("—", Rankings.formatValue(StatBoard("pro_wins"), row(1, 2.0)))
        assertEquals("12", Rankings.formatValue(StatBoard("total_gf", variant = "total"), row(1, 12.0)))
    }

    @Test
    fun `subline parts`() {
        val r = row(1).copy(team = LeaderTeam(1, "IFA", "Intercontinental FA"), conference = "Northeast")
        assertEquals("Intercontinental FA", Rankings.clubPrefix(r))
        assertNull(Rankings.clubPrefix(r.copy(team = LeaderTeam(1, "IFA", "IFA"))))
        assertEquals("Northeast", Rankings.conference(r))
        assertNull(Rankings.conference(r.copy(noConference = true)))
        assertEquals("—", Rankings.conference(r.copy(conference = null)))
        assertEquals("8 MP", Rankings.matchesPlayed(r))
    }

    @Test
    fun `unranked texts`() {
        assertEquals("Too few matches (under 6) — not ranked · 14 teams", Rankings.unrankedTitle(6, 14))
        assertEquals("+4 more", Rankings.unrankedMore(14, 10))
        assertNull(Rankings.unrankedMore(10, 10))
    }

    @Test
    fun `parses what the backend sends`() {
        val json = """
            {"league":"Homegrown","age_group":{"id":3,"name":"U15"},"season":{"id":7,"name":"2026-2027"},
             "boards":[{"key":"ppg","title":"Points per match","variant":"per_game","better":"higher",
               "rows":[{"rank":1,"team":{"id":12,"name":"IFA","club_name":"IFA"},"club_id":4,"club_logo_url":"x",
                 "conference":"Northeast","no_conference":false,"gp":9,"w":7,"d":1,"l":1,"value":2.44,"pro_games":null}]}],
             "unranked":[],"unranked_count":0,
             "coverage":{"teams":84,"matches":300,"conferences":8,"min_gp":6,"competitions_present":["League"],
               "competitions_absent":[],"teams_without_conference":2,"note":"n"},
             "reason":null,"error":null}
        """.trimIndent()
        val r = Json { ignoreUnknownKeys = true; explicitNulls = false }.decodeFromString(LeaderboardsResult.serializer(), json)
        assertEquals("2.44", Rankings.formatValue(r.boards!![0], r.boards!![0].rows[0]))
        assertEquals(7, r.season?.id)
    }
}
