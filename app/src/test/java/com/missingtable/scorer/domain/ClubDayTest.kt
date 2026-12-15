package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TeamClub
import com.missingtable.scorer.data.api.TournamentMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SB-1983: the android port of web clubDay.spec.js. */
class ClubDayTest {
    private val IFA = 7

    private fun m(
        id: Int,
        home: Int?,
        away: Int?,
        kickoff: String? = null,
        stageKey: String? = null,
        stageLabel: String? = null,
        hs: Int? = null,
        aws: Int? = null,
        status: String? = "scheduled",
    ) = TournamentMatch(
        id = id,
        homeTeamClub = home?.let { TeamClub(id = it) },
        awayTeamClub = away?.let { TeamClub(id = it) },
        scheduledKickoff = kickoff,
        stageKey = stageKey,
        stageLabel = stageLabel,
        homeScore = hs,
        awayScore = aws,
        matchStatus = status,
    )

    private val finalOrNot: (TournamentMatch) -> FestSchedule.State =
        { if (it.matchStatus == "completed") FestSchedule.State.FINAL else FestSchedule.State.SCHEDULED }

    @Test fun `side names the club's end, both for an internal match`() {
        assertEquals(ClubDay.Side.HOME, ClubDay.side(m(1, IFA, 2), IFA))
        assertEquals(ClubDay.Side.AWAY, ClubDay.side(m(1, 2, IFA), IFA))
        assertEquals(ClubDay.Side.BOTH, ClubDay.side(m(1, IFA, IFA), IFA))
        assertNull(ClubDay.side(m(1, 2, 3), IFA))
        assertNull(ClubDay.side(m(1, null, null), IFA))
    }

    @Test fun `matches keep the club's, kickoff order, no kickoff last`() {
        val out = ClubDay.matches(
            listOf(
                m(1, IFA, 2, kickoff = null),
                m(2, 3, IFA, kickoff = "2026-12-03T15:00:00Z"),
                m(3, 4, 5, kickoff = "2026-12-03T08:00:00Z"),
                m(4, IFA, 6, kickoff = "2026-12-03T09:00:00Z"),
            ),
            IFA,
        )
        assertEquals(listOf(4, 2, 1), out.map { it.id })
    }

    @Test fun `sections only when the day has more than one stage`() {
        val one = ClubDay.sections(listOf(m(1, IFA, 2, stageKey = "showcase", stageLabel = "Showcase")))
        assertEquals(1, one.size)
        assertNull(one[0].label)
        val two = ClubDay.sections(
            listOf(
                m(1, IFA, 2, stageKey = "ad_cup", stageLabel = "AD Cup"),
                m(2, IFA, 3, stageKey = "showcase", stageLabel = "Showcase"),
                m(3, IFA, 4, stageKey = "ad_cup", stageLabel = "AD Cup"),
                m(4, IFA, 5),
            ),
        )
        assertEquals(listOf("AD Cup", "Showcase", "Stage not set"), two.map { it.label })
        assertEquals(listOf(1, 3), two[0].matches.map { it.id })
    }

    @Test fun `record counts only finals and leaves internal matches out`() {
        val ms = listOf(
            m(1, IFA, 2, hs = 2, aws = 1, status = "completed"), // W
            m(2, 3, IFA, hs = 2, aws = 1, status = "completed"), // L away
            m(3, IFA, 4, hs = 1, aws = 1, status = "completed"), // D
            m(4, IFA, IFA, hs = 3, aws = 0, status = "completed"), // internal: out
            m(5, IFA, 6, hs = 0, aws = 0, status = "scheduled"), // not final: out
        )
        val r = ClubDay.record(ms, IFA, finalOrNot)
        assertEquals("1-1-1", r.toString())
    }

    @Test fun `headline by phase`() {
        val sched = listOf(m(1, IFA, 2), m(2, IFA, 3))
        assertEquals("Match day · 2 matches", ClubDay.headline(sched, ClubDay.Record(0, 0, 0), finalOrNot))
        assertEquals("Match day · 1 match", ClubDay.headline(sched.take(1), ClubDay.Record(0, 0, 0), finalOrNot))
        val mid = listOf(m(1, IFA, 2, hs = 1, aws = 0, status = "completed"), m(2, IFA, 3))
        assertEquals("Day so far · 1 of 2 · 1-0-0", ClubDay.headline(mid, ClubDay.Record(1, 0, 0), finalOrNot))
        val done = mid.map { it.copy(matchStatus = "completed", homeScore = 1, awayScore = 0) }
        assertEquals("Day results · 2-0-0", ClubDay.headline(done, ClubDay.Record(2, 0, 0), finalOrNot))
        assertEquals("", ClubDay.headline(emptyList(), ClubDay.Record(0, 0, 0), finalOrNot))
    }
}
