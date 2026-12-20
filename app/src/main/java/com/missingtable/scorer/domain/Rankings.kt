package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.LeaderRow
import com.missingtable.scorer.data.api.LeaderboardsResult
import com.missingtable.scorer.data.api.StatBoard
import java.util.Locale

/**
 * The Ranking tab's cross-conference stat boards (SB-1902), ported from the
 * web's LeaderboardsPanel / LeaderboardCard / UnrankedList (SB-1785, SB-1795,
 * SB-1796, SB-1817). Absent is "—", never 0.
 */
object Rankings {

    /** Leaderboards cover a top-level league's conferences; Flex has none of its own. */
    val AGE_GROUPS = listOf("U15", "U16", "U17", "U19")
    const val LEAGUE = "Homegrown"

    /** The leagues the boards are built for (SB-2003): Homegrown first, the default. */
    val LEAGUES = listOf("Homegrown", "Academy")

    /** Where a link into the Ranking tab opens it: an age group's board in a league. */
    data class Preset(val ageGroup: String, val league: String)
    const val LIMIT = 20

    /** Per-match boards and the two records; totals are left to the CLI. */
    val BOARD_ORDER = listOf("ppg", "gf_pg", "ga_pg", "gd_pg", "unbeaten", "pro_wins")

    /** The web's line (SB-2152); the full note is one tap away. */
    const val COUNTED = "League and Flex only. Fest not counted."

    /** The boards shown, in the web's order; unknown keys are dropped. */
    fun boards(r: LeaderboardsResult?): List<StatBoard> {
        val byKey = r?.boards.orEmpty().associateBy { it.key }
        return BOARD_ORDER.mapNotNull { byKey[it] }
    }

    /** [wanted] if it is still offered, else the first board. */
    fun resolveBoard(boards: List<StatBoard>, wanted: String?): StatBoard? =
        boards.firstOrNull { it.key == wanted } ?: boards.firstOrNull()

    fun isEmpty(r: LeaderboardsResult?): Boolean {
        if (r == null) return false
        if (r.reason != null) return true
        return boards(r).none { it.rows.isNotEmpty() } && r.unranked.isNullOrEmpty()
    }

    private fun plural(n: Int, word: String) = if (n == 1) word else "${word}s"

    /** "84 U15 Homegrown teams · 8 conferences · min 6 matches". */
    fun coverageLine(r: LeaderboardsResult, selectedAge: String): String? {
        val c = r.coverage ?: return null
        val age = r.ageGroup?.name?.takeIf { it.isNotBlank() } ?: selectedAge
        val league = r.league.ifBlank { LEAGUE }
        val teams = listOf(c.teams.toString(), age, league, plural(c.teams, "team")).joinToString(" ")
        return "$teams · ${c.conferences} ${plural(c.conferences, "conference")} · min ${c.minGp} matches"
    }

    /** The API ranks; ties share a rank (1, 1, 3) and read "T1". */
    fun rankLabel(rows: List<LeaderRow>, i: Int): String {
        val rank = rows[i].rank ?: return "—"
        val tied = (i > 0 && rows[i - 1].rank == rank) || (i < rows.lastIndex && rows[i + 1].rank == rank)
        return if (tied) "T$rank" else rank.toString()
    }

    private fun two(v: Double) = String.format(Locale.US, "%.2f", v)

    /** The board's number for a row: "2.14", "+1.20", "9-3-0", "2 of 3". */
    fun formatValue(board: StatBoard, row: LeaderRow): String {
        val v = row.value
        return when (board.key) {
            "unbeaten" -> if (row.w == null) "—" else "${row.w}-${row.d ?: "—"}-${row.l ?: "—"}"
            "pro_wins" -> if (v == null || row.proGames == null) "—" else "${v.toInt()} of ${row.proGames}"
            "gd_pg" -> when {
                v == null -> "—"
                v > 0 -> "+${two(v)}"
                else -> two(v)
            }
            else -> when {
                v == null -> "—"
                board.variant == "per_game" -> two(v)
                v == Math.floor(v) -> v.toLong().toString()
                else -> v.toString()
            }
        }
    }

    /** Club (when it differs from the team) — the subline's lead. */
    fun clubPrefix(row: LeaderRow): String? =
        row.team.clubName?.takeIf { it.isNotBlank() && it != row.team.name }

    /** "Northeast · P 9"; "No Homegrown conference" is a chip, so [conference] is null then. */
    fun conference(row: LeaderRow): String? = if (row.noConference) null else row.conference?.takeIf { it.isNotBlank() } ?: "—"

    fun matchesPlayed(row: LeaderRow): String = "P ${row.gp?.toString() ?: "—"}"

    fun unrankedTitle(minGp: Int, count: Int): String =
        "Too few matches (under $minGp) — not ranked · $count ${plural(count, "team")}"

    /** "+12 more" when the list was cut short. */
    fun unrankedMore(count: Int, shown: Int): String? = if (count > shown) "+${count - shown} more" else null
}
