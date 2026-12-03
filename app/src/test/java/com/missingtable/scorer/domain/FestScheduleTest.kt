package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.FilterAgeGroup
import com.missingtable.scorer.data.api.FilterDay
import com.missingtable.scorer.data.api.TournamentMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class FestScheduleTest {

    private val phoenix = ZoneId.of("America/Phoenix")
    private val days = listOf(FilterDay("2026-12-10", 150), FilterDay("2026-12-11", 135), FilterDay("2026-12-12", 90))

    @Test
    fun `large means over 300`() {
        assertFalse(FestSchedule.isLarge(300))
        assertTrue(FestSchedule.isLarge(301))
    }

    @Test
    fun `age group opens on the first playing that day`() {
        val ages = listOf(
            FilterAgeGroup(1, "U13", matches = 10, matchesOnDate = 0),
            FilterAgeGroup(2, "U14", matches = 10, matchesOnDate = 4),
        )
        assertEquals(2, FestSchedule.pickAgeGroup(ages))
    }

    @Test
    fun `age group falls back to first with matches, and honours wanted`() {
        val ages = listOf(
            FilterAgeGroup(1, "U13", matches = 0),
            FilterAgeGroup(2, "U14", matches = 7),
            FilterAgeGroup(3, "U15", matches = 7),
        )
        assertEquals(2, FestSchedule.pickAgeGroup(ages))
        assertEquals(3, FestSchedule.pickAgeGroup(ages, wanted = 3))
        assertEquals(2, FestSchedule.pickAgeGroup(ages, wanted = 99))
        assertNull(FestSchedule.pickAgeGroup(emptyList()))
    }

    @Test
    fun `uncounted age groups count as having matches`() {
        val ages = listOf(FilterAgeGroup(1, "U13"), FilterAgeGroup(2, "U14"))
        assertEquals(1, FestSchedule.pickAgeGroup(ages))
    }

    @Test
    fun `default day is wanted, then today, then first`() {
        assertEquals("2026-12-12", FestSchedule.pickDefaultDay(days, today = "2026-12-11", wanted = "2026-12-12"))
        assertEquals("2026-12-11", FestSchedule.pickDefaultDay(days, today = "2026-12-11", wanted = "2027-01-01"))
        assertEquals("2026-12-10", FestSchedule.pickDefaultDay(days, today = "2026-11-29"))
        assertNull(FestSchedule.pickDefaultDay(null, today = "2026-12-10"))
        assertNull(FestSchedule.pickDefaultDay(listOf(FilterDay("garbage")), today = null))
    }

    @Test
    fun `adjacent day stops at the ends`() {
        assertNull(FestSchedule.adjacentDay(days, "2026-12-10", -1))
        assertEquals("2026-12-11", FestSchedule.adjacentDay(days, "2026-12-10", 1))
        assertNull(FestSchedule.adjacentDay(days, "2026-12-12", 1))
        assertNull(FestSchedule.adjacentDay(days, "2030-01-01", 1))
    }

    @Test
    fun `day chip and long form`() {
        assertEquals(FestSchedule.DayChip("Thu", "10", "Dec"), FestSchedule.dayChip("2026-12-10"))
        assertEquals("Thursday, December 10", FestSchedule.formatDayLong("2026-12-10"))
        assertEquals("", FestSchedule.formatDayLong("nope"))
    }

    @Test
    fun `venue zone read off the state`() {
        assertEquals(phoenix, FestSchedule.venueZone("Mesa, Arizona"))
        assertEquals(phoenix, FestSchedule.venueZone("Mesa, AZ"))
        assertEquals(ZoneId.of("America/Los_Angeles"), FestSchedule.venueZone("Oceanside, CA"))
        assertEquals(ZoneId.of("America/New_York"), FestSchedule.venueZone("Florida"))
        assertNull(FestSchedule.venueZone("Somewhere"))
        assertNull(FestSchedule.venueZone(null))
    }

    @Test
    fun `kickoff formats in venue time`() {
        assertEquals("8:00 AM", FestSchedule.formatKickoff("2026-12-10T15:00:00+00:00", phoenix))
        assertEquals("8:00 AM", FestSchedule.formatKickoff("2026-12-10T15:00:00Z", phoenix))
        assertEquals("8:00 AM", FestSchedule.formatKickoff("2026-12-10T15:00:00", phoenix))
        assertNull(FestSchedule.formatKickoff(null, phoenix))
        assertNull(FestSchedule.formatKickoff("soon", phoenix))
    }

    private fun m(id: Int, kickoff: String? = null, date: String? = "2026-12-10") =
        TournamentMatch(id = id, scheduledKickoff = kickoff, matchDate = date)

    @Test
    fun `time slots in kickoff order, TBD last`() {
        val slots = FestSchedule.timeSlots(
            listOf(
                m(3, null),
                m(2, "2026-12-10T17:00:00+00:00"),
                m(1, "2026-12-10T15:00:00+00:00"),
                m(4, "2026-12-10T15:00:00+00:00"),
            ),
            phoenix,
        )
        assertEquals(listOf("8:00 AM", "10:00 AM", null), slots.map { it.label })
        assertEquals(listOf(1, 4), slots[0].matches.map { it.id })
        assertEquals("tbd", slots[2].key)
    }

    @Test
    fun `by day, undated last`() {
        val groups = FestSchedule.byDay(listOf(m(1, date = "2026-12-11"), m(2, date = null), m(3, date = "2026-12-10")))
        assertEquals(listOf("2026-12-10", "2026-12-11", null), groups.map { it.first })
    }

    @Test
    fun `append page drops duplicate ids`() {
        val out = FestSchedule.appendPage(listOf(m(1), m(2)), listOf(m(2), m(3)))
        assertEquals(listOf(1, 2, 3), out.map { it.id })
    }

    @Test
    fun `mixed age groups only when two or more ages are listed`() {
        val u15 = AgeGroupDto(3, "U15")
        val u16 = AgeGroupDto(4, "U16")
        assertFalse(FestSchedule.mixesAgeGroups(emptyList()))
        assertFalse(FestSchedule.mixesAgeGroups(listOf(TournamentMatch(id = 1, ageGroup = u15), TournamentMatch(id = 2, ageGroup = u15))))
        assertFalse(FestSchedule.mixesAgeGroups(listOf(TournamentMatch(id = 1, ageGroup = u15), TournamentMatch(id = 2))))
        assertTrue(FestSchedule.mixesAgeGroups(listOf(TournamentMatch(id = 1, ageGroup = u15), TournamentMatch(id = 2, ageGroup = u16))))
    }

    @Test
    fun `showing label only when more remain`() {
        assertEquals("Showing 200 of 412 matches", FestSchedule.showingLabel(200, 412))
        assertNull(FestSchedule.showingLabel(412, 412))
    }

    @Test
    fun `score line with pens`() {
        assertNull(FestSchedule.scoreLine(TournamentMatch(id = 1, homeScore = 1)))
        assertEquals("2–1", FestSchedule.scoreLine(TournamentMatch(id = 1, homeScore = 2, awayScore = 1)))
        assertEquals(
            "1–1 (4–3 pens)",
            FestSchedule.scoreLine(
                TournamentMatch(id = 1, homeScore = 1, awayScore = 1, homePenaltyScore = 4, awayPenaltyScore = 3),
            ),
        )
    }

    @Test
    fun `stage line prefers backend stage then falls back`() {
        assertEquals(
            "Showcase · Group 17",
            FestSchedule.stageLine(TournamentMatch(id = 1, stageLabel = "Showcase", stageGroup = "Group 17")),
        )
        assertEquals(
            "Round of 16",
            FestSchedule.stageLine(TournamentMatch(id = 1, tournamentRound = "round_of_16")),
        )
        assertEquals(
            "Group Stage · HD · A",
            FestSchedule.stageLine(TournamentMatch(id = 1, tournamentRound = "group_stage", tournamentGroup = "HD · A")),
        )
        assertNull(FestSchedule.stageLine(TournamentMatch(id = 1)))
    }

    @Test
    fun `state from status`() {
        assertEquals(FestSchedule.State.LIVE, FestSchedule.state(TournamentMatch(id = 1, matchStatus = "live")))
        assertEquals(FestSchedule.State.FINAL, FestSchedule.state(TournamentMatch(id = 1, matchStatus = "completed")))
        assertEquals(FestSchedule.State.SCHEDULED, FestSchedule.state(TournamentMatch(id = 1)))
        assertEquals(FestSchedule.State.OTHER, FestSchedule.state(TournamentMatch(id = 1, matchStatus = "postponed")))
    }

    // ── SB-1980: a stored scheduled/tbd read with kickoff and score ────────

    private val venue = java.time.ZoneId.of("America/Phoenix")
    private val ko = "2026-12-03T09:00:00-07:00"
    private fun at(iso: String) = java.time.OffsetDateTime.parse(iso).toInstant()
    private fun fest(status: String? = "scheduled", home: Int? = null, away: Int? = null, date: String? = "2026-12-03", kickoff: String? = ko) =
        TournamentMatch(id = 1, matchStatus = status, homeScore = home, awayScore = away, matchDate = date, scheduledKickoff = kickoff)

    @Test
    fun `before kickoff is scheduled`() {
        assertEquals(FestSchedule.State.SCHEDULED, FestSchedule.state(fest(), at("2026-12-03T08:59:00-07:00"), venue))
    }

    @Test
    fun `kicked off under two hours with no score is in progress`() {
        assertEquals(FestSchedule.State.IN_PROGRESS, FestSchedule.state(fest(), at("2026-12-03T09:00:00-07:00"), venue))
        assertEquals(FestSchedule.State.IN_PROGRESS, FestSchedule.state(fest("tbd"), at("2026-12-03T10:59:00-07:00"), venue))
    }

    @Test
    fun `two hours on with no score is awaiting score`() {
        assertEquals(FestSchedule.State.AWAITING, FestSchedule.state(fest(), at("2026-12-03T11:00:00-07:00"), venue))
        assertEquals(FestSchedule.State.AWAITING, FestSchedule.state(fest(), at("2026-12-03T23:59:00-07:00"), venue))
    }

    @Test
    fun `a posted score is final whatever the status`() {
        assertEquals(FestSchedule.State.FINAL, FestSchedule.state(fest(home = 2, away = 1), at("2026-12-03T08:00:00-07:00"), venue))
        assertEquals(FestSchedule.State.IN_PROGRESS, FestSchedule.state(fest(home = 2), at("2026-12-03T09:30:00-07:00"), venue))
    }

    @Test
    fun `the match day over with no score is not reported, by the venue calendar`() {
        assertEquals(FestSchedule.State.NOT_REPORTED, FestSchedule.state(fest(), at("2026-12-04T00:01:00-07:00"), venue))
        // 01:00 UTC on Dec 4 is still Dec 3 in Phoenix.
        assertEquals(FestSchedule.State.AWAITING, FestSchedule.state(fest(), at("2026-12-04T01:00:00Z"), venue))
    }

    @Test
    fun `no kickoff time stays scheduled, other statuses keep their own`() {
        assertEquals(FestSchedule.State.SCHEDULED, FestSchedule.state(fest(kickoff = null), at("2026-12-03T12:00:00-07:00"), venue))
        assertEquals(FestSchedule.State.LIVE, FestSchedule.state(fest("live"), at("2026-12-03T12:00:00-07:00"), venue))
        assertEquals(FestSchedule.State.OTHER, FestSchedule.state(fest("postponed"), at("2026-12-04T12:00:00-07:00"), venue))
    }
}
