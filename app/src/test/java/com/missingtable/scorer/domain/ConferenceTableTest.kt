package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.ConferenceCoverage
import com.missingtable.scorer.data.api.ConferenceStandingRow
import com.missingtable.scorer.data.api.ConferenceStandings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SB-1981: the android port of web conferenceStandings.spec / TournamentConferenceStandings.spec. */
class ConferenceTableTest {

    @Test fun `initial league follows the Fest filter, Homegrown otherwise`() {
        assertEquals("academy", ConferenceTable.initialLeague("Academy"))
        assertEquals("homegrown", ConferenceTable.initialLeague("Homegrown"))
        assertEquals("homegrown", ConferenceTable.initialLeague(null))
    }

    @Test fun `PPP names drop their tail only inside the PPP table`() {
        assertEquals("Northeast", ConferenceTable.displayName("Northeast (Pro Player Pathway)", "ppp"))
        assertEquals("Northeast (Pro Player Pathway)", ConferenceTable.displayName("Northeast (Pro Player Pathway)", "homegrown"))
    }

    @Test fun `no counted match is a dash, never zero, and has no rank`() {
        val none = ConferenceStandingRow(id = 1, mp = 0, ppg = null)
        assertEquals("—", ConferenceTable.ppg(none))
        assertEquals("", ConferenceTable.rank(none, 3))
        val some = ConferenceStandingRow(id = 2, mp = 4, gd = 3, ppg = 1.6875)
        assertEquals("1.69", ConferenceTable.ppg(some))
        assertEquals("4", ConferenceTable.rank(some, 3))
        assertEquals("+3", ConferenceTable.gd(some))
        assertEquals("-2", ConferenceTable.gd(some.copy(gd = -2)))
        assertEquals("0", ConferenceTable.gd(some.copy(gd = 0)))
    }

    @Test fun `coverage sentence states the denominator`() {
        val c = ConferenceCoverage(counted = 55, total = 62, otherLeague = 6, unplaced = 1, toPlay = 107)
        assertEquals(
            "From 55 of 62 finished matches involving Homegrown teams. " +
                "Left out: 6 against another league, 1 against a team in no conference. 107 matches still to play.",
            ConferenceTable.coverageSentence(c, "Homegrown"),
        )
        assertEquals(
            "From 1 of 1 finished match involving Academy teams. 1 match still to play.",
            ConferenceTable.coverageSentence(ConferenceCoverage(counted = 1, total = 1, toPlay = 1), "Academy"),
        )
        assertEquals(
            "No finished Pro Player Pathway matches between conferences yet.",
            ConferenceTable.coverageSentence(ConferenceCoverage(), "Pro Player Pathway"),
        )
        assertEquals(
            "From 3 of 5 finished matches involving Homegrown teams. Left out: 1 within one conference, 1 in the GA Cup qualifier.",
            ConferenceTable.coverageSentence(ConferenceCoverage(counted = 3, total = 5, sameConference = 1, qualifier = 1), "Homegrown"),
        )
        assertEquals("", ConferenceTable.coverageSentence(null, "Homegrown"))
    }

    @Test fun `decodes the endpoint's documented shape`() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
        val r = json.decodeFromString<ConferenceStandings>(
            """{"league":"homegrown","label":"Homegrown",
            "conferences":[{"id":1,"name":"Northeast","mp":16,"w":8,"d":3,"l":5,"gf":25,"ga":20,"gd":5,"pts":27,"ppg":1.69},
                           {"id":2,"name":"Florida","mp":0,"w":0,"d":0,"l":0,"gf":0,"ga":0,"gd":0,"pts":0,"ppg":null}],
            "coverage":{"counted":55,"total":62,"same_conference":0,"other_league":6,"unplaced":1,"qualifier":0,"to_play":107},
            "team_conference_id":1}""",
        )
        assertEquals(2, r.conferences.size)
        assertEquals(1.69, r.conferences[0].ppg!!, 0.0)
        assertNull(r.conferences[1].ppg)
        assertEquals(6, r.coverage!!.otherLeague)
        assertEquals(1, r.teamConferenceId)
    }

    // SB-2125: Fest scores shootouts 2/1 (SB-2122); the table says so, as on the web.
    @Test fun `the ranking column is PPM`() {
        assertEquals("PPM", ConferenceTable.headers(false).last())
        assertEquals("PPM", ConferenceTable.headers(true).last())
    }

    @Test fun `shootout scoring adds PKW and PKL after L`() {
        assertEquals(listOf("MP", "W", "D", "L", "GD", "PPM"), ConferenceTable.headers(false))
        assertEquals(listOf("MP", "W", "D", "L", "PKW", "PKL", "GD", "PPM"), ConferenceTable.headers(true))
        val row = ConferenceStandingRow(id = 1, mp = 5, w = 2, d = 2, l = 1, sw = 1, sl = 1, gd = 3, ppg = 1.8)
        assertEquals(listOf("5", "2", "2", "1", "1", "1", "+3", "1.80"), ConferenceTable.cells(row, true))
        assertEquals(listOf("5", "2", "2", "1", "+3", "1.80"), ConferenceTable.cells(row, false))
        assertEquals(ConferenceTable.headers(true).size, ConferenceTable.cells(row, true).size)
    }

    @Test fun `the payload's shootout flag and counts decode, and default off`() {
        val json = Json { ignoreUnknownKeys = true }
        val on = json.decodeFromString<ConferenceStandings>(
            """{"shootout_points": true, "conferences": [{"id": 1, "mp": 3, "w": 1, "d": 2, "l": 0, "sw": 2, "sl": 0, "ppg": 2.33}]}""",
        )
        assertEquals(true, on.shootoutPoints)
        assertEquals(2, on.conferences[0].sw)
        assertEquals(0, on.conferences[0].sl)
        val older = json.decodeFromString<ConferenceStandings>("""{"conferences": [{"id": 1}]}""")
        assertEquals(false, older.shootoutPoints)
        assertEquals(0, older.conferences[0].sw)
    }
}
