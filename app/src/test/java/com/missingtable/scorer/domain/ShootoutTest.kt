package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.LiveMatchState
import com.missingtable.scorer.data.api.MatchEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mirrors backend `test_live_shootout.py` winner cases (SB-2127). */
class ShootoutTest {

    private val home = 1
    private val away = 2
    private var nextId = 1

    /** Kicks alternate home, away, home… from a compact string: 'o' scored, 'x' missed. */
    private fun kicks(homeKicks: String, awayKicks: String): List<MatchEvent> {
        val out = mutableListOf<MatchEvent>()
        for (i in 0 until maxOf(homeKicks.length, awayKicks.length)) {
            homeKicks.getOrNull(i)?.let { out += kick(home, it == 'o') }
            awayKicks.getOrNull(i)?.let { out += kick(away, it == 'o') }
        }
        return out
    }

    private fun kick(team: Int, scored: Boolean) =
        MatchEvent(id = nextId++, matchId = 7, eventType = "penalty_kick", teamId = team, penaltyScored = scored)

    private fun winner(h: String, a: String, bestOf: Int?) =
        Shootout.winner(Shootout.rows(kicks(h, a), home, away), bestOf)

    @Test
    fun `rows split kicks by side and ignore other events`() {
        val events = kicks("ox", "oo") + MatchEvent(id = 99, matchId = 7, eventType = "goal", teamId = home)
        val rows = Shootout.rows(events, home, away)
        assertEquals(listOf(true, false), rows.home.map { it.scored })
        assertEquals(2, rows.away.size)
        assertEquals(1, rows.homeScore)
        assertEquals(2, rows.awayScore)
    }

    @Test
    fun `no kicks is undecided`() = assertNull(winner("", "", 5))

    @Test
    fun `best of 3 won 3-1 in five kicks, as at Fest U15`() {
        assertEquals(Shootout.Side.HOME, winner("ooo", "xo", 3))
    }

    @Test
    fun `best of 3 decided early when the other side cannot catch up`() {
        // 2-0 after two each: away has one kick left, cannot reach 2.
        assertEquals(Shootout.Side.HOME, winner("oo", "xx", 3))
    }

    @Test
    fun `best of 5 at 2-0 after two each is still open`() = assertNull(winner("oo", "xx", 5))

    @Test
    fun `best of 5 at 3-0 after three each is decided`() =
        assertEquals(Shootout.Side.HOME, winner("ooo", "xxx", 5))

    @Test
    fun `level after the best of goes to sudden death`() {
        val rows = Shootout.rows(kicks("ooo", "ooo"), home, away)
        assertNull(Shootout.winner(rows, 3))
        assertFalse(Shootout.suddenDeath(rows, 3))
        assertEquals("Best of 3", Shootout.formatLabel(rows, 3))
    }

    @Test
    fun `sudden death needs both sides to have kicked`() {
        val oneKick = Shootout.rows(kicks("oooo", "ooo"), home, away)
        assertNull(Shootout.winner(oneKick, 3))
        assertTrue(Shootout.suddenDeath(oneKick, 3))
        assertEquals("Sudden death", Shootout.formatLabel(oneKick, 3))
        assertEquals(Shootout.Side.HOME, winner("oooo", "ooox", 3))
        assertEquals(Shootout.Side.AWAY, winner("ooox", "oooo", 3))
        assertNull(winner("oooo", "oooo", 3))
    }

    @Test
    fun `no best of falls back to 5`() {
        assertNull(winner("oo", "xx", null))
        assertEquals(Shootout.Side.AWAY, winner("xxx", "ooo", null))
    }

    @Test
    fun `pens offered only on a level, eligible match`() {
        assertTrue(Shootout.offerPens(LiveMatchState(matchId = 7, homeScore = 1, awayScore = 1, shootoutEligible = true)))
        assertTrue(Shootout.offerPens(LiveMatchState(matchId = 7, shootoutEligible = true)))
        assertFalse(Shootout.offerPens(LiveMatchState(matchId = 7, homeScore = 2, awayScore = 1, shootoutEligible = true)))
        // League play: the server says no.
        assertFalse(Shootout.offerPens(LiveMatchState(matchId = 7, homeScore = 1, awayScore = 1)))
    }
}
