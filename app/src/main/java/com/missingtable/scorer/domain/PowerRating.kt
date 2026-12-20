package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.PowerRatingMove
import com.missingtable.scorer.data.api.PowerRatingResult
import com.missingtable.scorer.data.api.PowerRatingRow
import com.missingtable.scorer.data.api.PowerRatingSchedule
import com.missingtable.scorer.data.api.PowerRatingTeam
import com.missingtable.scorer.data.api.PowerRatingTier
import com.missingtable.scorer.data.api.PowerRatingUnranked
import com.missingtable.scorer.data.api.PowerRatingUnrated
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * How the MT Power Rating reads (SB-1903), as on the web's `powerRating.js`
 * and the iOS app's MTKit `PowerRating` (SB-2260). Absent is left out, never 0.
 */
object PowerRating {
    const val LEAGUE = "Homegrown"
    val AGE_GROUPS = listOf("U15", "U16", "U17", "U19")

    /** Pro academies have a list of their own here only (SB-2139). */
    val PRO_LIST_AGE_GROUPS = listOf("U16", "U17", "U19")

    const val HOMEGROWN = "homegrown"
    const val PRO_ACADEMY = "pro_academy"
    const val NATIONAL = "national"
    const val CONFERENCE = "conference"

    fun listingTitle(listing: String) = if (listing == PRO_ACADEMY) "Pro academies" else "Homegrown"
    fun viewTitle(view: String) = if (view == NATIONAL) "National" else "By conference"

    /** The choice is kept at U15, where there is no pro academy list, but Homegrown is shown. */
    fun listing(wanted: String, ageGroup: String): String =
        if (ageGroup in PRO_LIST_AGE_GROUPS) wanted else HOMEGROWN

    // ---- The result ------------------------------------------------------

    fun isEmpty(r: PowerRatingResult) = r.teams.isNullOrEmpty() && r.unranked.isNullOrEmpty()

    /** The view to draw; a run with no view is read by conference. */
    fun servedView(r: PowerRatingResult): String = if (r.view == NATIONAL) NATIONAL else CONFERENCE

    fun minMatches(r: PowerRatingResult): Int = r.coverage?.minMatches ?: 6

    /** [wanted] while the run still has it, else the first conference. */
    fun conference(r: PowerRatingResult, wanted: String?): String? =
        r.conferences.firstOrNull { it == wanted } ?: r.conferences.firstOrNull()

    /** The API orders these by conference, then place. */
    fun rows(r: PowerRatingResult, conference: String?): List<PowerRatingRow> =
        r.teams.orEmpty().filter { conference == null || it.conference == conference }

    /** Every unranked team in the national view, one conference's otherwise. */
    fun unrankedRows(r: PowerRatingResult, conference: String?): List<PowerRatingUnranked> {
        val rows = r.unranked.orEmpty()
        if (servedView(r) != CONFERENCE || conference == null) return rows
        return rows.filter { it.conference == conference }
    }

    // ---- Numbers ---------------------------------------------------------

    enum class Direction { Up, Down, Flat, New }

    private const val MINUS = "−"

    /** 1642 → "1,642". */
    fun number(n: Int): String = String.format(Locale.US, "%,d", n)

    /** Halves round up, as JavaScript's `Math.round` does, so every app shows the same number. */
    fun whole(value: Double): Int = floor(value + 0.5).toInt()

    fun percent(share: Double) = "${whole(share * 100)}%"

    /** 1 → "1st", 12 → "12th", 22 → "22nd". */
    fun ordinal(n: Int): String {
        if (n % 100 in 11..13) return "${n}th"
        return when (n % 10) {
            1 -> "${n}st"
            2 -> "${n}nd"
            3 -> "${n}rd"
            else -> "${n}th"
        }
    }

    /** 24.4 → "+24", -57 → "−57", 0.3 → "±0". */
    fun signed(delta: Double): String {
        val n = whole(delta)
        return when {
            n > 0 -> "+${number(n)}"
            n < 0 -> "$MINUS${number(-n)}"
            else -> "±0"
        }
    }

    fun direction(delta: Double) = when {
        delta > 0 -> Direction.Up
        delta < 0 -> Direction.Down
        else -> Direction.Flat
    }

    data class Change(val text: String, val direction: Direction, val spoken: String)

    /**
     * Places and points over 7 days: "▲2 · +12", "▼1 · −8". With no run a week
     * earlier there is nothing to show, never "▲0"; a team that was not in
     * that run reads "New".
     */
    fun movement(rankChange: Int?, ratingChange: Int?, hasEarlierRun: Boolean): Change? {
        if (rankChange == null && ratingChange == null) {
            return if (hasEarlierRun) Change("New", Direction.New, "new to the list") else null
        }
        val parts = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        if (rankChange != null && rankChange != 0) {
            val n = abs(rankChange)
            parts += "${if (rankChange > 0) "▲" else "▼"}$n"
            spoken += "${if (rankChange > 0) "up" else "down"} $n ${if (n == 1) "place" else "places"}"
        }
        if (ratingChange != null) {
            parts += signed(ratingChange.toDouble())
            spoken += if (ratingChange == 0) "rating unchanged"
            else "rating ${if (ratingChange > 0) "up" else "down"} ${abs(ratingChange)}"
        }
        // Places lead; with no place change the points decide the colour.
        val lead = rankChange?.takeIf { it != 0 } ?: ratingChange ?: 0
        return Change(parts.joinToString(" · "), direction(lead.toDouble()), spoken.joinToString(", ") + " this week")
    }

    private val updatedFormat = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val dayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    private fun instant(timestamp: String?): Instant? =
        timestamp?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    /** "2026-12-15T10:00:04Z" → "Dec 15, 2026", on the reader's own calendar. */
    fun updated(computedAt: String?, zone: ZoneId = ZoneId.systemDefault()): String? =
        instant(computedAt)?.atZone(zone)?.format(updatedFormat)

    /** "2026-12-14" → "Dec 14"; a timestamp reads as its day on the reader's calendar. */
    fun matchDay(day: String?, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (day == null) return null
        instant(day)?.let { return it.atZone(zone).format(dayFormat) }
        return runCatching { LocalDate.parse(day.take(10)).format(dayFormat) }.getOrNull()
    }

    // ---- The list --------------------------------------------------------

    data class Group(val id: String, val label: String, val hint: String?, val rows: List<PowerRatingRow>)

    /**
     * The national list under its tiers. Ranked teams below the lowest go
     * under "Others"; teams that can't be compared nationally go last, apart,
     * never mixed into the order.
     */
    fun groups(teams: List<PowerRatingRow>, tiers: List<PowerRatingTier>): List<Group> {
        val byTier = tiers.associate { it.key to mutableListOf<PowerRatingRow>() }
        val others = mutableListOf<PowerRatingRow>()
        val apart = mutableListOf<PowerRatingRow>()
        for (row in teams) {
            when {
                !row.comparableNationally || row.rank == null -> apart += row
                row.tier != null && row.tier in byTier -> byTier.getValue(row.tier) += row
                else -> others += row
            }
        }
        return (
            tiers.map { Group(it.key, it.label, "${number(it.min)}+", byTier.getValue(it.key)) } +
                Group("others", "Others", tiers.minOfOrNull { it.min }?.let { "below ${number(it)}" }, others) +
                Group("not_comparable", "Not yet comparable nationally", "shown with their conference", apart)
            ).filter { it.rows.isNotEmpty() }
    }

    /**
     * The conference, or the division of a team with no League match yet,
     * marked so it is never read as a place (SB-2148).
     */
    fun conferenceLabel(conference: String?, registered: String?): String = when {
        !conference.isNullOrEmpty() -> conference
        !registered.isNullOrEmpty() -> "$registered · no League match yet"
        else -> "No conference"
    }

    /** "Northeast · 8th · P 14 · 7-2-5". */
    fun rowLine(row: PowerRatingRow): String = listOfNotNull(
        conferenceLabel(row.conference, row.registeredDivision),
        row.conferenceRank?.let(::ordinal),
        "P ${row.mp}",
        "${row.w}-${row.d}-${row.l}",
    ).joinToString(" · ")

    /** "Northeast · 4 of 6 matches": a team not ranked yet, never rank 0. */
    fun unrankedLine(row: PowerRatingUnranked, minMatches: Int): String =
        conferenceLabel(row.conference, row.registeredDivision) + " · ${row.mp} of ${row.needed ?: minMatches} matches"

    data class Badge(val key: String, val label: String, val explanation: String)

    /** The badges the app knows; any other is dropped. */
    fun badges(keys: List<String>): List<Badge> = keys.mapNotNull { key ->
        when (key) {
            "provisional" -> Badge(
                key, "Provisional",
                "Provisional: fewer than 8 matches rated, so the rating still moves quickly.",
            )
            "low_cross_conference" -> Badge(
                key, "Low cross-conf.",
                "Low cross-conference data: fewer than 3 matches against teams outside its conference, " +
                    "so its place against other conferences is less certain.",
            )
            else -> null
        }
    }

    // ---- A team's details --------------------------------------------------

    /** "37th nationally · 8th in Northeast"; pro academies are placed on their own list. */
    fun places(team: PowerRatingTeam): String? {
        val national = team.rank?.let {
            if (team.listing == PRO_ACADEMY) "${ordinal(it)} of the pro academies" else "${ordinal(it)} nationally"
        }
        val conference = team.conferenceRank?.let { place -> team.conference?.let { "${ordinal(place)} in $it" } }
        return listOfNotNull(national, conference).joinToString(" · ").ifEmpty { null }
    }

    /** "P 14 · 7-2-5"; null while any part is missing. */
    fun record(team: PowerRatingTeam): String? {
        val mp = team.mp ?: return null
        val w = team.w ?: return null
        val d = team.d ?: return null
        val l = team.l ?: return null
        return "P $mp · $w-$d-$l"
    }

    /** One match: the result over its details, with the change and the rating after it. */
    data class Line(
        val result: String? = null,
        val title: String,
        val detail: String,
        val delta: String? = null,
        val direction: Direction = Direction.Flat,
        val after: String? = null,
    )

    private fun score(goalsFor: Int?, goalsAgainst: Int?): String? =
        if (goalsFor == null || goalsAgainst == null) null else "$goalsFor–$goalsAgainst"

    private fun pens(goalsFor: Int?, goalsAgainst: Int?): String? =
        if (goalsFor == null || goalsAgainst == null || goalsFor == goalsAgainst) null
        else "($goalsFor–$goalsAgainst pens)"

    private fun join(parts: List<String?>, separator: String) =
        parts.filterNotNull().filter { it.isNotEmpty() }.joinToString(separator)

    /** One of the matches that moved the rating most: "Beat NEFC 3–0", "+24". */
    fun mover(m: PowerRatingMove): Line {
        val verb = mapOf("W" to "Beat", "D" to "Drew with", "L" to "Lost to")[m.result] ?: "Played"
        val pf = m.penaltiesFor
        val pa = m.penaltiesAgainst
        val shootout = if (pf != null && pa != null && pf != pa) {
            "${if (pf > pa) "Won" else "Lost"} $pf–$pa on penalties, rated as a draw"
        } else {
            null
        }
        return Line(
            title = join(listOf("$verb ${m.opponent}", score(m.goalsFor, m.goalsAgainst)), " "),
            detail = join(
                listOf(matchDay(m.matchDate), shootout, m.expected?.let { "expected to take ${percent(it)} of the points" }),
                " · ",
            ),
            delta = signed(m.delta),
            direction = direction(m.delta),
        )
    }

    /** One row of "Every match" (SB-2145). */
    fun ledgerRow(m: PowerRatingMove) = Line(
        result = m.result,
        title = join(listOf(score(m.goalsFor, m.goalsAgainst), "v", m.opponent, pens(m.penaltiesFor, m.penaltiesAgainst)), " "),
        detail = join(
            listOf(
                matchDay(m.matchDate),
                m.competition,
                if (m.doubled) "×2" else null,
                m.opponentRating?.let { "opponent ${number(it)}" },
                m.expected?.let { "expected ${percent(it)}" },
            ),
            " · ",
        ),
        delta = signed(m.delta),
        direction = direction(m.delta),
        after = m.ratingAfter?.let(::number),
    )

    /** A match that moved nothing, with why. No change is shown, never "±0". */
    fun unratedRow(m: PowerRatingUnrated) = Line(
        result = m.result,
        title = join(listOf(score(m.goalsFor, m.goalsAgainst), "v", m.opponent, pens(m.penaltiesFor, m.penaltiesAgainst)), " "),
        detail = join(listOf(matchDay(m.matchDate), m.competition, m.reasonText), " · "),
    )

    /** The note over "Every match"; ×2 is explained only when a match has it. */
    fun ledgerNote(moves: List<PowerRatingMove>): String =
        "Oldest first. Each match moves the rating by how far the result beat or missed what was expected." +
            if (moves.any { it.doubled }) " ×2 marks a team's first matches, which count double." else ""

    data class Totals(val start: String, val count: Int, val change: String, val direction: Direction, val rating: String)

    /** Start + every change = the rating now; null without a start or a rating. */
    fun totals(team: PowerRatingTeam): Totals? {
        val start = team.startRating ?: return null
        val rating = team.rating ?: return null
        val change = (rating - start).toDouble()
        return Totals(number(start), team.deltas.orEmpty().size, signed(change), direction(change), number(rating))
    }

    /** "Average opponent 1,481 — 81st toughest of 119". A conference's rank names the conference. */
    fun schedule(sos: PowerRatingSchedule?, conference: String?): String? {
        val rating = sos?.rating ?: return null
        val average = "Average opponent ${number(rating)}"
        val rank = sos.rank ?: return average
        val of = sos.of ?: return average
        val place = if (sos.scope == CONFERENCE) conference?.let { " in $it" }.orEmpty() else ""
        return "$average — ${ordinal(rank)} toughest of $of$place"
    }

    /** TalkBack's version of the rating over time. */
    fun historyLabel(history: List<com.missingtable.scorer.data.api.PowerRatingPoint>): String {
        fun point(p: com.missingtable.scorer.data.api.PowerRatingPoint) =
            join(listOf(number(p.rating), matchDay(p.computedAt)), " on ")
        val first = history.firstOrNull() ?: return ""
        val last = history.last()
        if (history.size == 1) return "Rating ${point(first)}, one week rated"
        return "Rating over ${history.size} weeks, from ${point(first)} to ${point(last)}"
    }

    fun matches(n: Int) = if (n == 1) "match" else "matches"
}

/**
 * The update after one match, for the How it works screen's worked examples.
 * The backend's run is the rating of record; these constants mirror its
 * `mt_tools/power_rating.py`.
 */
object PowerRatingModel {
    const val START = 1500.0
    const val HOME_EDGE = 50.0
    const val K = 30.0
    const val K_PROVISIONAL = 60.0
    const val PROVISIONAL_MATCHES = 8

    /** Pro academy squads start this far above [START] (SB-2144), in age order. */
    val PRO_START = listOf("U16" to 50.0, "U17" to 125.0, "U19" to 200.0)

    /** Share of a team's distance from [START] kept into next season (SB-2188). */
    const val ROLLOVER_CARRY = 0.3

    fun carriedOver(rating: Double) = START + ROLLOVER_CARRY * (rating - START)

    /** Share of the points a team is expected to take; a draw counts half. */
    fun expected(team: Double, opponent: Double, home: Double = 0.0) =
        1 / (1 + 10.0.pow(-(team - opponent + home) / 400))

    /** 1 for a draw or a 1-goal margin, 1.5 for 2 goals, 1.75 for 3 or more. */
    fun marginFactor(goalDifference: Int) = when (abs(goalDifference)) {
        0, 1 -> 1.0
        2 -> 1.5
        else -> 1.75
    }

    fun change(rating: Double, opponent: Double, home: Double = 0.0, goalsFor: Int, goalsAgainst: Int): Double {
        val difference = goalsFor - goalsAgainst
        val result = if (difference > 0) 1.0 else if (difference < 0) 0.0 else 0.5
        return K * marginFactor(difference) * (result - expected(rating, opponent, home))
    }
}
