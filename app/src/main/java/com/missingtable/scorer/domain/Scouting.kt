package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.ConferenceLine
import com.missingtable.scorer.data.api.FormEntry
import com.missingtable.scorer.data.api.KeyWin
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.MatchupSide
import com.missingtable.scorer.data.api.ScoutingBadge
import com.missingtable.scorer.data.api.TeamDossier
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The Scouting tab of a tournament match's preview (SB-1897), ported from the
 * web's ScoutingDossierColumn.vue / MatchPreview.vue (SB-1782, SB-1869,
 * SB-1887). Fest teams come from different conferences, so nothing here
 * compares the two sides: each standing names its own table. Absent is "—",
 * never 0 — a team nobody measured has no value.
 */
object Scouting {

    /** Scouting shows for a tournament match the API has not refused. */
    fun offered(matchId: Int?, tournamentId: Int?, refused: Boolean): Boolean =
        matchId != null && tournamentId != null && !refused

    /** A side MT checked and found no counted result for. */
    fun sideHasNoData(side: MatchupSide?): Boolean {
        val d = side?.dossier ?: return false
        return d.error == null && d.totals == null
    }

    /** Neither team has a tracked result: one empty state, not two blank columns. */
    fun isEmpty(m: Matchup?): Boolean = sideHasNoData(m?.home) && sideHasNoData(m?.away)

    /** The side's dossier, or null when it is missing or failed. */
    fun usable(side: MatchupSide?): TeamDossier? = side?.dossier?.takeIf { it.error == null }

    fun noResults(d: TeamDossier): Boolean = "no_results" in d.flags

    fun noConference(d: TeamDossier): Boolean = "no_conference" in d.flags

    fun ageName(d: TeamDossier): String = d.ageGroup?.name?.takeIf { it.isNotBlank() } ?: "this age"

    /** "Playing up from U14 (inferred)", "Older age group", "Small sample". */
    fun labels(d: TeamDossier): List<String> = buildList {
        if ("playing_up" in d.flags) {
            val from = d.context?.seasonAgeGroup?.name?.takeIf { it.isNotBlank() }
            var label = if (from != null) "Playing up from $from" else "Playing up"
            if ("playing_up_inferred" in d.flags) label += " (inferred)"
            add(label)
        }
        if ("playing_down" in d.flags) add("Older age group")
        if ("low_sample" in d.flags) add("Small sample")
    }

    fun ordinal(n: Int): String {
        val mod100 = n % 100
        val suffix = if (mod100 in 11..13) "th" else when (n % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$n$suffix"
    }

    fun fmt(v: Int?): String = v?.toString() ?: "—"

    fun perGame(v: Double?): String = v?.let { String.format(Locale.US, "%.1f", it) } ?: "—"

    /** "Flex", "Pro Player Pathway", else the table's league ("Homegrown"). */
    fun kindLabel(line: ConferenceLine): String = when (line.kind) {
        "flex" -> "Flex"
        "pathway" -> "Pro Player Pathway"
        else -> line.league?.takeIf { it.isNotBlank() }
            ?: line.competition?.takeIf { it.isNotBlank() }
            ?: "League"
    }

    /** "3rd of 12"; "—" when the table has no position for the team. */
    fun position(line: ConferenceLine): String =
        line.position?.let { "${ordinal(it)} of ${fmt(line.tableSize)}" } ?: "—"

    /** "4-1-2". */
    fun record(line: ConferenceLine): String = "${fmt(line.wins)}-${fmt(line.draws)}-${fmt(line.losses)}"

    /** "GF 2.3 · GA 0.8", the tail of the one-line stats row (SB-1963). */
    fun gfGa(line: ConferenceLine): String = "GF ${perGame(line.gfPerGame)} · GA ${perGame(line.gaPerGame)}"

    /**
     * "U17 Homegrown Northeast (Pro Player Pathway)" → "Northeast": the age
     * and league are the viewer's own, so the key win's parenthetical names
     * only the conference and leaves the opponent's name room (SB-1963).
     */
    fun shortConference(name: String?): String? =
        FestMotd.shortConference((name ?: "").replace(Regex("""^U\d+\s+"""), ""))

    /** Up to three key wins, as the web shows them. */
    const val KEY_WINS_SHOWN = 3

    /** "(2nd of 12 in Northeast)", or null when the opponent's place is unknown. */
    fun keyWinContext(w: KeyWin): String? {
        val pos = w.opponentPosition ?: return null
        val where = shortConference(w.opponentConference)?.let { " in $it" } ?: ""
        return "(${ordinal(pos)} of ${fmt(w.opponentTableSize)}$where)"
    }

    /** The API sends form newest first; every strip reads oldest to newest (SB-1869). */
    fun formOldestFirst(d: TeamDossier): List<FormEntry> = d.form.orEmpty().reversed()

    private fun resultWord(r: String): String = when (r) {
        "W" -> "Win"
        "D" -> "Draw"
        "L" -> "Loss"
        else -> r
    }

    /** Screen-reader label: "Last 3 results, oldest to newest: Win, Draw, Loss". */
    fun formLabel(form: List<FormEntry>): String? =
        if (form.isEmpty()) null
        else "Last ${form.size} results, oldest to newest: ${form.joinToString(", ") { resultWord(it.result) }}"

    private val SHORT = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    /** "Draw 1-1 v AC River, Nov 21"; missing parts skipped, a forfeit says so. */
    fun formChipTitle(f: FormEntry): String {
        var out = resultWord(f.result)
        f.score?.takeIf { it.isNotBlank() }?.let { out += " $it" }
        f.opponent?.name?.takeIf { it.isNotBlank() }?.let { out += " v $it" }
        val day = f.date?.take(10)?.let { runCatching { LocalDate.parse(it).format(SHORT) }.getOrNull() }
        if (day != null) out += ", $day"
        if (f.forfeit) out += " (forfeit)"
        return out
    }

    /** "2nd in U15 Homegrown goals for per game, of 134 teams": a stat board, not a ranking. */
    fun badgeText(b: ScoutingBadge): String {
        val title = b.title.replaceFirstChar { it.lowercase() }
        val teams = if (b.of == 1) "team" else "teams"
        return "${ordinal(b.rank)} in ${b.ageGroup} ${b.league} $title, of ${b.of} $teams"
    }
}
