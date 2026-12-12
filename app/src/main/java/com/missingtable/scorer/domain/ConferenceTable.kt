package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.ConferenceCoverage
import com.missingtable.scorer.data.api.ConferenceStandingRow
import java.util.Locale

/**
 * Conference vs conference on the Fest screen (SB-1981), the android half of
 * web `utils/conferenceStandings.js` (SB-1971). Pure: the server does the
 * counting; this is only what the table says about it.
 */
object ConferenceTable {

    data class League(val value: String, val label: String, val short: String)

    /** The `league` values the endpoint takes, in toggle order. */
    val LEAGUES = listOf(
        League("homegrown", "Homegrown", "HG"),
        League("academy", "Academy", "Academy"),
        League("ppp", "Pro Player Pathway", "PPP"),
    )

    /** The Fest filter's league ("Homegrown" | "Academy" | null) → this view's. */
    fun initialLeague(listLeague: String?): String =
        if (listLeague.equals("Academy", ignoreCase = true)) "academy" else "homegrown"

    /** "Northeast (Pro Player Pathway)" reads as "Northeast" inside the PPP table. */
    fun displayName(name: String, league: String): String {
        if (league != "ppp" || name.isBlank()) return name
        return name.replace(Regex("""\s*\(Pro Player Pathway\)\s*$""", RegexOption.IGNORE_CASE), "").ifBlank { name }
    }

    /** No counted match is no rate: an em dash, never 0.00. */
    fun ppg(row: ConferenceStandingRow): String =
        row.ppg?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) } ?: "—"

    fun gd(row: ConferenceStandingRow): String = if (row.gd > 0) "+${row.gd}" else "${row.gd}"

    /**
     * The table's columns, as on the web (SB-1971). The ranking column is
     * points per match, "PPM" (SB-2112). With shootout scoring on (MLS NEXT
     * Fest, SB-2122) PKW / PKL follow L: shootouts won and lost, each also a
     * draw in D (SB-2125).
     */
    fun headers(shootouts: Boolean): List<String> =
        if (shootouts) listOf("MP", "W", "D", "L", "PKW", "PKL", "GD", "PPM")
        else listOf("MP", "W", "D", "L", "GD", "PPM")

    /** One conference's cells, in [headers] order. */
    fun cells(row: ConferenceStandingRow, shootouts: Boolean): List<String> =
        if (shootouts) listOf("${row.mp}", "${row.w}", "${row.d}", "${row.l}", "${row.sw}", "${row.sl}", gd(row), ppg(row))
        else listOf("${row.mp}", "${row.w}", "${row.d}", "${row.l}", gd(row), ppg(row))

    /** The web's note under the table when shootouts score (SB-2122). */
    const val SHOOTOUT_NOTE =
        "A match level after regulation goes to penalties: shootout winner 2 pts, " +
            "loser 1. Counted as a draw in D; PKW / PKL say which way it went."

    /** A rank only for a conference that has played: no matches, no place. */
    fun rank(row: ConferenceStandingRow, index: Int): String = if (row.mp > 0) "${index + 1}" else ""

    private fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

    /** The table's denominator, in words: what is counted and what is not. */
    fun coverageSentence(coverage: ConferenceCoverage?, label: String): String {
        val c = coverage ?: return ""
        val parts = mutableListOf<String>()
        if (c.total == 0) {
            parts += "No finished $label matches between conferences yet."
        } else {
            parts += "From ${c.counted} of ${plural(c.total, "finished match", "finished matches")} involving $label teams."
            val left = buildList {
                if (c.otherLeague > 0) add("${c.otherLeague} against another league")
                if (c.unplaced > 0) add("${c.unplaced} against a team in no conference")
                if (c.sameConference > 0) add("${c.sameConference} within one conference")
                if (c.qualifier > 0) add("${c.qualifier} in the GA Cup qualifier")
            }
            if (left.isNotEmpty()) parts += "Left out: ${left.joinToString(", ")}."
        }
        if (c.toPlay > 0) parts += "${plural(c.toPlay, "match", "matches")} still to play."
        return parts.joinToString(" ")
    }
}
