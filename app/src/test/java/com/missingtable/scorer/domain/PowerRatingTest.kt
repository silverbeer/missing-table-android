package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.PowerRatingMove
import com.missingtable.scorer.data.api.PowerRatingPoint
import com.missingtable.scorer.data.api.PowerRatingResult
import com.missingtable.scorer.data.api.PowerRatingRow
import com.missingtable.scorer.data.api.PowerRatingSchedule
import com.missingtable.scorer.data.api.PowerRatingTeam
import com.missingtable.scorer.data.api.PowerRatingTier
import com.missingtable.scorer.data.api.PowerRatingUnrated
import com.missingtable.scorer.domain.PowerRating.Direction
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * The Power Rating's wording (SB-1903). Expected strings are what the web's
 * `powerRating.js` prints for the same input, as in the iOS app's tests.
 */
class PowerRatingTest {

    // The app's own settings (AppContainer).
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    private fun move(fields: String) =
        json.decodeFromString<PowerRatingMove>("""{"match_id": 1, "opponent": "TSF Academy", $fields}""")

    private fun team(fields: String) = json.decodeFromString<PowerRatingTeam>("{$fields}")

    @Test
    fun `decodes the list`() {
        val r = json.decodeFromString<PowerRatingResult>(
            """
            {"league": "Homegrown", "age_group": "U15", "season": "2026-2027", "listing": "homegrown", "view": "national",
             "conferences": ["Florida", "Northeast"], "run": {"id": 13, "computed_at": "2026-12-20T15:00:00.030237Z"},
             "movement_since": {"run_id": 6, "computed_at": "2026-12-13T10:00:00Z"},
             "publication": {"national": true, "reason": null}, "coverage": {"min_matches": 6, "note": "Note"},
             "tiers": [{"key": "elite", "label": "Elite", "min": 1700}],
             "teams": [{"rank": 1, "team_id": 14, "team": "Cedar Stars", "rating": 1798, "rank_change_7d": 2,
                        "rating_change_7d": -8, "w": 12, "d": 3, "l": 0, "mp": 15, "conference": "Northeast",
                        "conference_rank": 1, "tier": "elite", "badges": ["provisional"], "comparable_nationally": true,
                        "xconf_mp": 4, "club_logo_url": null}],
             "unranked": [{"team_id": 640, "team": "Real Salt Lake", "conference": null,
                           "registered_division": "West", "mp": 4, "needed": 6}]}
            """,
        )
        val row = r.teams!!.first()
        assertEquals(2, row.rankChange)
        assertEquals(-8, row.ratingChange)
        assertEquals("Northeast · 1st · P 15 · 12-3-0", PowerRating.rowLine(row))
        assertEquals("Dec 20, 2026", PowerRating.updated(r.run?.computedAt, ZoneOffset.UTC))
        assertEquals(PowerRating.NATIONAL, PowerRating.servedView(r))
        assertEquals(1, PowerRating.unrankedRows(r, "Northeast").size)
        assertEquals(
            "West · no League match yet · 4 of 6 matches",
            PowerRating.unrankedLine(r.unranked!!.first(), PowerRating.minMatches(r)),
        )

        val none = json.decodeFromString<PowerRatingResult>(
            """{"view": null, "publication": null, "tiers": [], "teams": [], "unranked": [], "reason": "No run"}""",
        )
        assertTrue(PowerRating.isEmpty(none))
        assertEquals(PowerRating.CONFERENCE, PowerRating.servedView(none))
        assertEquals(6, PowerRating.minMatches(none))
    }

    @Test
    fun `the conference view filters, and falls back to the first conference`() {
        val r = json.decodeFromString<PowerRatingResult>(
            """
            {"view": "conference", "conferences": ["Florida", "Northeast"],
             "teams": [{"team_id": 1, "team": "A", "rating": 1500, "w": 1, "d": 0, "l": 0, "mp": 1, "conference": "Florida"},
                       {"team_id": 2, "team": "B", "rating": 1500, "w": 1, "d": 0, "l": 0, "mp": 1, "conference": "Northeast"}],
             "unranked": [{"team_id": 3, "team": "C", "conference": "Florida", "mp": 2}]}
            """,
        )
        assertEquals("Northeast", PowerRating.conference(r, "Northeast"))
        assertEquals("Florida", PowerRating.conference(r, "Gone"))
        assertEquals(listOf(2), PowerRating.rows(r, "Northeast").map { it.teamId })
        assertTrue(PowerRating.unrankedRows(r, "Northeast").isEmpty())
        assertEquals(listOf(3), PowerRating.unrankedRows(r, "Florida").map { it.teamId })
    }

    @Test
    fun `groups by tier and keeps teams not comparable nationally apart`() {
        val tiers = listOf(
            PowerRatingTier("elite", "Elite", 1700),
            PowerRatingTier("contender", "Contender", 1600),
            PowerRatingTier("above_average", "Above average", 1500),
        )
        val groups = PowerRating.groups(
            listOf(
                PowerRatingRow(rank = 1, teamId = 1, tier = "elite"),
                PowerRatingRow(rank = null, teamId = 2, tier = "elite"),
                PowerRatingRow(rank = 3, teamId = 3),
                PowerRatingRow(rank = 4, teamId = 4, comparableNationally = false),
            ),
            tiers,
        )
        assertEquals(listOf("Elite", "Others", "Not yet comparable nationally"), groups.map { it.label })
        assertEquals(listOf("1,700+", "below 1,500", "shown with their conference"), groups.map { it.hint })
        assertEquals(listOf(2, 4), groups.last().rows.map { it.teamId })
    }

    @Test
    fun `movement is absent without a run a week earlier`() {
        fun text(rank: Int?, rating: Int?, earlier: Boolean = true) =
            PowerRating.movement(rank, rating, earlier)?.text
        assertNull(text(null, null, false))
        assertEquals("New", text(null, null))
        assertEquals("▲2 · +12", text(2, 12))
        assertEquals("▼1 · −8", text(-1, -8))
        assertEquals("+5", text(0, 5))
        assertEquals("±0", text(0, 0))
        assertEquals(Direction.Down, PowerRating.movement(0, -5, true)?.direction)
        assertEquals(Direction.Down, PowerRating.movement(-1, 3, true)?.direction)
        assertEquals("up 1 place, rating down 8 this week", PowerRating.movement(1, -8, true)?.spoken)
    }

    @Test
    fun `numbers match the web`() {
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "81st", "112th"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 81, 112).map(PowerRating::ordinal),
        )
        assertEquals(
            listOf("+24", "−57", "±0", "±0", "+1"),
            listOf(24.4, -57.0, 0.3, -0.5, 0.5).map(PowerRating::signed),
        )
        assertEquals("1,642", PowerRating.number(1642))
        assertEquals("West · no League match yet", PowerRating.conferenceLabel(null, "West"))
        assertEquals("No conference", PowerRating.conferenceLabel(null, null))
    }

    @Test
    fun `movers and every match read like the web`() {
        val win = move(
            """"match_date": "2026-10-17", "result": "W", "goals_for": 4, "goals_against": 2, "expected": 0.337,
               "delta": 59.7, "competition": "League", "rating_after": 1491, "opponent_rating": 1498, "doubled": true""",
        )
        assertEquals(
            PowerRating.Line(
                title = "Beat TSF Academy 4–2",
                detail = "Oct 17 · expected to take 34% of the points",
                delta = "+60",
                direction = Direction.Up,
            ),
            PowerRating.mover(win),
        )
        assertEquals(
            PowerRating.Line(
                result = "W",
                title = "4–2 v TSF Academy",
                detail = "Oct 17 · League · ×2 · opponent 1,498 · expected 34%",
                delta = "+60",
                direction = Direction.Up,
                after = "1,491",
            ),
            PowerRating.ledgerRow(win),
        )

        val shootout = move(
            """"result": "D", "goals_for": 1, "goals_against": 1, "penalties_for": 4, "penalties_against": 5, "delta": -3""",
        )
        assertEquals("Lost 4–5 on penalties, rated as a draw", PowerRating.mover(shootout).detail)
        assertEquals("1–1 v TSF Academy (4–5 pens)", PowerRating.ledgerRow(shootout).title)
        // A score the match no longer has is left out, never 0–0.
        assertEquals("Lost to TSF Academy", PowerRating.mover(move(""""result": "L", "delta": -10""")).title)

        assertTrue(PowerRating.ledgerNote(listOf(win)).endsWith("which count double."))
        assertTrue(!PowerRating.ledgerNote(listOf(shootout)).contains("×2"))
    }

    @Test
    fun `a match that did not count says why and shows no change`() {
        val m = json.decodeFromString<PowerRatingUnrated>(
            """
            {"match_id": 1, "match_date": "2026-08-29", "opponent": "Springfield SYC", "result": "L", "goals_for": 0,
             "goals_against": 5, "competition": "Copa Rayados East Coast", "reason": "untracked_tournament",
             "reason_text": "Not a rated tournament"}
            """,
        )
        assertEquals(
            PowerRating.Line(
                result = "L",
                title = "0–5 v Springfield SYC",
                detail = "Aug 29 · Copa Rayados East Coast · Not a rated tournament",
            ),
            PowerRating.unratedRow(m),
        )
    }

    @Test
    fun `a team's summaries`() {
        val t = team(
            """"in_run": true, "rating": 1566, "start_rating": 1500, "rank": 37, "conference": "Northeast",
               "conference_rank": 8, "deltas": [], "listing": "homegrown", "badges": [],
               "mp": 14, "w": 7, "d": 2, "l": 5""",
        )
        assertEquals("37th nationally · 8th in Northeast", PowerRating.places(t))
        assertEquals(PowerRating.Totals("1,500", 0, "+66", Direction.Up, "1,566"), PowerRating.totals(t))
        assertEquals("P 14 · 7-2-5", PowerRating.record(t))
        val pro = team(""""in_run": true, "rank": 2, "listing": "pro_academy"""")
        assertEquals("2nd of the pro academies", PowerRating.places(pro))
        assertNull(PowerRating.totals(pro))
        assertNull(PowerRating.record(pro))
        assertNull(PowerRating.places(team(""""in_run": false, "reason": "No rated match"""")))

        assertEquals(
            "Average opponent 1,481 — 81st toughest of 119",
            PowerRating.schedule(PowerRatingSchedule(1481, 81, 119, "national"), "Northeast"),
        )
        assertEquals(
            "Average opponent 1,481 — 2nd toughest of 19 in Northeast",
            PowerRating.schedule(PowerRatingSchedule(1481, 2, 19, "conference"), "Northeast"),
        )
        assertEquals("Average opponent 1,481", PowerRating.schedule(PowerRatingSchedule(1481), null))
        assertNull(PowerRating.schedule(null, null))
    }

    // Noon UTC is the same day in every zone the app runs in.
    @Test
    fun `history reads aloud`() {
        assertEquals(
            "Rating over 2 weeks, from 1,500 on Dec 6 to 1,566 on Dec 13",
            PowerRating.historyLabel(
                listOf(
                    PowerRatingPoint(1, "2026-12-06T12:00:00Z", 1500),
                    PowerRatingPoint(2, "2026-12-13T12:00:00Z", 1566),
                ),
            ),
        )
        assertEquals("", PowerRating.historyLabel(emptyList()))
    }

    @Test
    fun `the pro academy list only where there is one`() {
        assertEquals(PowerRating.HOMEGROWN, PowerRating.listing(PowerRating.PRO_ACADEMY, "U15"))
        assertEquals(PowerRating.PRO_ACADEMY, PowerRating.listing(PowerRating.PRO_ACADEMY, "U16"))
    }

    @Test
    fun `unknown badges are dropped`() {
        assertEquals(listOf("Low cross-conf."), PowerRating.badges(listOf("low_cross_conference", "later")).map { it.label })
    }

    /** The numbers on the How it works screen, as the web shows them. */
    @Test
    fun `the model matches the web`() {
        fun change(rating: Double, opponent: Double, home: Double, gf: Int, ga: Int) =
            PowerRating.signed(PowerRatingModel.change(rating, opponent, home, gf, ga))
        assertEquals("+13", change(1600.0, 1500.0, 50.0, 2, 0))
        assertEquals("−21", change(1600.0, 1500.0, 50.0, 0, 1))
        assertEquals("+23", change(1500.0, 1700.0, 0.0, 1, 0))
        assertEquals(
            listOf("50%", "57%", "64%", "76%", "85%"),
            listOf(0.0, 50.0, 100.0, 200.0, 300.0).map { PowerRating.percent(PowerRatingModel.expected(1500 + it, 1500.0)) },
        )
        assertEquals(1590.0, PowerRatingModel.carriedOver(1800.0), 1e-9)
        assertEquals(1470.0, PowerRatingModel.carriedOver(1400.0), 1e-9)
        assertEquals(1.75, PowerRatingModel.marginFactor(-5), 0.0)
    }
}
