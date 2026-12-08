package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TeamRef
import com.missingtable.scorer.data.api.TournamentBracket
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.domain.Bracket.Round
import com.missingtable.scorer.ui.tournaments.FestTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-2090: the Fest Bracket tab, placed as the web's bracketLayout.js places it. */
class BracketTest {

    private fun m(
        id: Int,
        round: String,
        home: Int?,
        away: Int?,
        order: Int? = null,
        status: String? = "scheduled",
        hs: Int? = null,
        aws: Int? = null,
        hp: Int? = null,
        ap: Int? = null,
    ) = TournamentMatch(
        id = id,
        tournamentRound = round,
        tournamentRoundOrder = order,
        homeTeam = home?.let { TeamRef(it, "T$it") },
        awayTeam = away?.let { TeamRef(it, "T$it") },
        matchStatus = status,
        homeScore = hs,
        awayScore = aws,
        homePenaltyScore = hp,
        awayPenaltyScore = ap,
    )

    /** A 16-team bracket's Round of 16: slot k is teams 2k+1 v 2k+2. */
    private val r16 = (0 until 8).map { k -> m(100 + k, "round_of_16", 2 * k + 1, 2 * k + 2, order = k) }

    // ── Placement ────────────────────────────────────────────────────────────

    @Test
    fun `explicit order places each match`() {
        val placed = Bracket.place(r16.reversed())
        assertEquals(r16.map { it.id }, placed.getValue(Round.ROUND_OF_16).map { it?.id })
    }

    @Test
    fun `later rounds follow their feeders`() {
        // Winners of R16 slots 6 and 7 (teams 13, 15) meet in QF slot 3;
        // slots 0 and 1 (teams 1, 4) in QF slot 0. Inserted out of order.
        val qf = listOf(m(201, "quarterfinal", 13, 15), m(202, "quarterfinal", 1, 4))
        val placed = Bracket.place(r16 + qf).getValue(Round.QUARTERFINAL)
        assertEquals(listOf(202, null, null, 201), placed.map { it?.id })
    }

    @Test
    fun `a team that is not in the feeder round falls back to id order`() {
        val qf = listOf(m(205, "quarterfinal", 90, 91), m(204, "quarterfinal", 1, 3))
        val placed = Bracket.place(r16 + qf).getValue(Round.QUARTERFINAL)
        // 204 by feeder (slots 0/1 → 0); 205 into the first free slot.
        assertEquals(listOf(204, 205, null, null), placed.map { it?.id })
    }

    @Test
    fun `a clashing explicit order falls through`() {
        val a = m(1, "semifinal", 1, 2, order = 0)
        val b = m(2, "semifinal", 3, 4, order = 0)
        assertEquals(listOf(1, 2), Bracket.place(listOf(a, b)).getValue(Round.SEMIFINAL).map { it?.id })
    }

    @Test
    fun `third place is not drawn`() {
        val placed = Bracket.place(listOf(m(1, "third_place", 1, 2)))
        assertTrue(placed.values.all { cells -> cells.all { it == null } })
    }

    @Test
    fun `columns start at the first round with a match`() {
        val cols = Bracket.columns(r16)
        assertEquals(listOf(Round.ROUND_OF_16, Round.QUARTERFINAL, Round.SEMIFINAL, Round.FINAL), cols.map { it.round })
        assertEquals(listOf(8, 4, 2, 1), cols.map { it.cells.size })
        // Rounds not drawn yet are all TBD.
        assertTrue(cols[1].cells.all { it == null })
    }

    @Test
    fun `no bracket rounds means no columns`() {
        assertTrue(Bracket.columns(listOf(m(1, "group_stage", 1, 2))).isEmpty())
    }

    // ── Which bracket opens ──────────────────────────────────────────────────

    private val brackets = listOf(
        TournamentBracket(ageGroupId = 3, group = "GA Cup Qualifier Bracket A", teamIds = listOf(1, 2)),
        TournamentBracket(ageGroupId = 3, group = "GA Cup Qualifier Bracket B", teamIds = listOf(7, 8)),
        TournamentBracket(ageGroupId = 5, group = "GA Cup", teamIds = listOf(9)),
    )

    @Test
    fun `my team's age and bracket open first`() {
        assertEquals(3, Bracket.pickAge(brackets, listOf(5, 3), initialAgeId = 5, teamId = 8))
        assertEquals("GA Cup Qualifier Bracket B", Bracket.pick(brackets.filter { it.ageGroupId == 3 }, 8)?.group)
    }

    @Test
    fun `else the list's age when it has a bracket, else the first in age order`() {
        assertEquals(5, Bracket.pickAge(brackets, listOf(3, 5), initialAgeId = 5, teamId = null))
        assertEquals(5, Bracket.pickAge(brackets, listOf(5, 3), initialAgeId = 99, teamId = null))
        assertEquals(3, Bracket.pickAge(brackets, emptyList(), initialAgeId = null, teamId = null))
        assertNull(Bracket.pickAge(emptyList(), listOf(3), 3, null))
    }

    @Test
    fun `else the age's first bracket`() {
        assertEquals("GA Cup Qualifier Bracket A", Bracket.pick(brackets.filter { it.ageGroupId == 3 }, null)?.group)
        assertNull(Bracket.pick(emptyList(), 1))
    }

    // ── A cell ───────────────────────────────────────────────────────────────

    @Test
    fun `winner on goals`() {
        val x = m(1, "final", 1, 2, status = "completed", hs = 2, aws = 1)
        assertTrue(Bracket.isWinner(x, home = true))
        assertFalse(Bracket.isWinner(x, home = false))
        assertEquals("2", Bracket.score(x, home = true))
    }

    @Test
    fun `winner on a shootout`() {
        val x = m(1, "final", 1, 2, status = "completed", hs = 1, aws = 1, hp = 3, ap = 4)
        assertFalse(Bracket.isWinner(x, home = true))
        assertTrue(Bracket.isWinner(x, home = false))
        assertEquals("1 (4)", Bracket.score(x, home = false))
    }

    @Test
    fun `no winner until completed`() {
        val live = m(1, "final", 1, 2, status = "in_progress", hs = 1, aws = 0)
        assertFalse(Bracket.isWinner(live, home = true))
        assertEquals("1", Bracket.score(live, home = true))
        assertEquals("Live", Bracket.status(live))
    }

    @Test
    fun `a stored 0-0 before kickoff is not a score`() {
        val x = m(1, "final", 1, 2, status = "scheduled", hs = 0, aws = 0)
        assertEquals("", Bracket.score(x, home = true))
        assertNull(Bracket.status(x))
    }

    // ── The tab ──────────────────────────────────────────────────────────────

    @Test
    fun `bracket tab only when the tournament has a bracket`() {
        assertEquals(listOf(FestTab.MATCHES, FestTab.CONFERENCES), FestTab.shown(hasBrackets = false))
        assertEquals(listOf(FestTab.MATCHES, FestTab.BRACKET, FestTab.CONFERENCES), FestTab.shown(hasBrackets = true))
        assertEquals(FestTab.MATCHES, FestTab.of(conferences = false, bracket = false))
        assertEquals(FestTab.BRACKET, FestTab.of(conferences = false, bracket = true))
    }

    // ── The share card (SB-2089) ─────────────────────────────────────────────

    @Test
    fun `card is drawn from the first bracket-round match`() {
        val list = listOf(m(1, "third_place", 1, 2), m(2, "semifinal", 3, 4), m(3, "final", 5, 6))
        assertEquals(2, Bracket.cardMatch(list)?.id)
        assertNull(Bracket.cardMatch(listOf(m(1, "group_stage", 1, 2))))
    }

    @Test
    fun `subject and file name`() {
        assertEquals("U16 · GA Cup Qualifier Bracket C", Bracket.subject("U16", "GA Cup Qualifier Bracket C"))
        assertEquals("GA Cup", Bracket.subject("Unknown", "GA Cup"))
        assertEquals("GA Cup", Bracket.subject(null, "GA Cup"))
        assertEquals("u16-ga-cup-qualifier-bracket-c.png", Bracket.fileName("U16 · GA Cup Qualifier Bracket C"))
        assertEquals("bracket.png", Bracket.fileName("·"))
    }
}
