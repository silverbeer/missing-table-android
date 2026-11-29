package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.FilterConference
import com.missingtable.scorer.data.api.FilterGroup
import com.missingtable.scorer.data.api.FilterLeague
import com.missingtable.scorer.data.api.FilterStage
import com.missingtable.scorer.data.api.FilterUnplaced
import com.missingtable.scorer.domain.FestFilters.Selection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FestFiltersTest {

    private val hdA = FilterGroup("HD · A", division = "HD", label = "A", stage = "group_stage", round = "group_stage", matches = 6)
    private val adA = FilterGroup("AD · A", division = "AD", label = "A", stage = "group_stage", round = "group_stage", matches = 6)
    private val show17 = FilterGroup("Showcase · Group 17", division = "Showcase", label = "Group 17", stage = "showcase", round = "group_stage", matches = 3)
    private val gaBracket = FilterGroup("GA Cup Qualifier Bracket A", label = "Bracket A", stage = "ga_cup_qualifier", round = null, matches = 4)
    private val groups = listOf(hdA, adA, show17, gaBracket)

    private val neHg = FilterConference(1, "Northeast", "Homegrown", 17)
    private val neAc = FilterConference(420, "Northeast", "Academy", 5)
    private val fl = FilterConference(7, "Florida", "Homegrown", 9)
    private val confs = listOf(neAc, neHg, fl)

    @Test
    fun `league narrows groups to its side and keeps sideless ones`() {
        assertEquals(listOf(hdA, show17, gaBracket), FestFilters.groupsForLeague(groups, "Homegrown"))
        assertEquals(listOf(adA, show17, gaBracket), FestFilters.groupsForLeague(groups, "Academy"))
        assertEquals(groups, FestFilters.groupsForLeague(groups, null))
        assertNull(FestFilters.groupsForLeague(null, "Academy"))
    }

    @Test
    fun `league leaves groups alone when none carry that side`() {
        val unsided = listOf(show17, gaBracket)
        assertEquals(unsided, FestFilters.groupsForLeague(unsided, "Homegrown"))
    }

    @Test
    fun `side read off the key when division is missing`() {
        val g = FilterGroup("HD · B")
        assertEquals(listOf(g), FestFilters.groupsForLeague(listOf(g, FilterGroup("AD · B")), "Homegrown"))
        assertEquals("AD", FestFilters.divisionOf("AD · Cup Bracket A"))
        assertNull(FestFilters.divisionOf("Showcase · Group 17"))
    }

    @Test
    fun `stage keeps its own groups`() {
        assertEquals(listOf(show17), FestFilters.groupsForStage(groups, "showcase"))
        assertEquals(listOf(hdA, adA), FestFilters.groupsForStage(groups, "group_stage"))
        assertEquals(emptyList<FilterGroup>(), FestFilters.groupsForStage(groups, "final"))
    }

    @Test
    fun `older api unstaged groups exist only under group stage`() {
        val old = listOf(FilterGroup("HD · A"), FilterGroup("AD · A"))
        assertEquals(old, FestFilters.groupsForStage(old, "group_stage"))
        assertTrue(FestFilters.groupsForStage(old, "showcase")!!.isEmpty())
    }

    @Test
    fun `conference beats league for the side`() {
        val offered = FestFilters.offeredGroups(groups, confs, Selection(league = "Homegrown", conferenceId = 420, stage = "group_stage"))
        assertEquals(listOf(adA), offered)
    }

    @Test
    fun `group round comes from its option`() {
        assertEquals("group_stage", FestFilters.groupRound(groups, Selection(group = "HD · A")))
        assertNull(FestFilters.groupRound(groups, Selection(group = "GA Cup Qualifier Bracket A", groupStage = "ga_cup_qualifier")))
        assertEquals("group_stage", FestFilters.groupRound(groups, Selection(group = "unknown")))
        assertNull(FestFilters.groupRound(groups, Selection()))
    }

    @Test
    fun `group label is short inside its own stage`() {
        assertEquals("Group 17", FestFilters.groupLabel(show17, "showcase"))
        assertEquals("Showcase · Group 17", FestFilters.groupLabel(show17, null))
        assertEquals("HD · A", FestFilters.groupLabel(hdA, "group_stage"))
    }

    @Test
    fun `conference names carry league only when shared`() {
        assertEquals("Northeast (Academy)", FestFilters.conferenceName(neAc, confs))
        assertEquals("Florida", FestFilters.conferenceName(fl, confs))
    }

    @Test
    fun `conferences for a league, Homegrown first`() {
        assertEquals(listOf(neHg, fl, neAc), FestFilters.conferencesFor(confs, null))
        assertEquals(listOf(neAc), FestFilters.conferencesFor(confs, "Academy"))
        assertNull(FestFilters.conferencesFor(null, "Academy"))
    }

    @Test
    fun `switching league drops the other league's conference and an unoffered group`() {
        val s = Selection(conferenceId = 1, group = "HD · A", groupStage = "group_stage")
        val out = FestFilters.withLeague(s, "Academy", groups, confs)
        assertEquals(Selection(league = "Academy"), out)
        val keep = FestFilters.withLeague(Selection(conferenceId = 1), "Homegrown", groups, confs)
        assertEquals(1, keep.conferenceId)
    }

    @Test
    fun `changing stage clears a group not in it`() {
        val s = FestFilters.withGroup(Selection(), show17)
        assertEquals("showcase", s.groupStage)
        val out = FestFilters.withStage(s, "group_stage", groups, confs)
        assertNull(out.group)
        val kept = FestFilters.withStage(s, "showcase", groups, confs)
        assertEquals("Showcase · Group 17", kept.group)
        assertNull(kept.groupStage)
    }

    @Test
    fun `labels and notes`() {
        assertEquals("Homegrown (189)", FestFilters.leagueLabel(FilterLeague("Homegrown", 189, 111)))
        assertEquals("Academy", FestFilters.leagueLabel(FilterLeague("Academy", null, null)))
        assertEquals("Round of 16 (8)", FestFilters.stageLabel(FilterStage("round_of_16", null, 8)))
        assertEquals("GA Cup Qualifier", FestFilters.stageLabel(FilterStage("ga_cup_qualifier", "GA Cup Qualifier", null)))
        assertEquals("72 matches don't have a stage yet", FestFilters.unstagedNote(72))
        assertNull(FestFilters.unstagedNote(0))
        assertNull(FestFilters.unstagedNote(null))
    }

    @Test
    fun `unplaced note only under a conference or league`() {
        val u = FilterUnplaced(26, 298)
        assertNull(FestFilters.unplacedNote(u, Selection()))
        assertEquals(
            "26 of 298 teams have no known conference; they appear under All.",
            FestFilters.unplacedNote(u, Selection(conferenceId = 1)),
        )
        assertNull(FestFilters.unplacedNote(FilterUnplaced(0, 298), Selection(league = "Academy")))
        assertNull(FestFilters.unplacedNote(null, Selection(league = "Academy")))
    }

    @Test
    fun `selection survives a save and restore as json`() {
        // rememberSaveable keeps it through a trip to the match screen (SB-1890).
        val s = Selection(league = "Academy", conferenceId = 420, stage = "showcase", group = "Showcase · Group 17", groupStage = "showcase")
        val json = kotlinx.serialization.json.Json.encodeToString(Selection.serializer(), s)
        assertEquals(s, kotlinx.serialization.json.Json.decodeFromString(Selection.serializer(), json))
    }

    @Test
    fun `empty text names the selection`() {
        assertEquals(
            "No U15 Northeast (Academy) matches on Tuesday, December 8.",
            FestFilters.emptyText("U15", "2026-12-08", Selection(conferenceId = 420), confs, null),
        )
        assertEquals(
            "No U15 Academy Showcase matches on Tuesday, December 8.",
            FestFilters.emptyText("U15", "2026-12-08", Selection(league = "Academy", stage = "showcase"), confs, listOf(FilterStage("showcase", "Showcase", 3))),
        )
    }
}
