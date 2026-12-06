package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.data.api.TournamentTeam

/** Team search inside a large tournament (SB-1886), mirroring the web's TournamentTeamSearch. */
object FestTeams {

    /** The server answers `[]` under two characters; don't ask. */
    const val MIN_QUERY = 2

    const val LIMIT = 20

    /** Wait this long after the last keystroke before searching. */
    const val DEBOUNCE_MS = 300L

    /** The query to send, or null when it is too short to search. */
    fun query(text: String): String? = text.trim().takeIf { it.length >= MIN_QUERY }

    /** "Intercontinental Football Academy · U15, U16 · Homegrown". */
    fun subtitle(t: TournamentTeam): String = listOfNotNull(
        t.clubName?.takeIf { it.isNotBlank() && it != t.name },
        t.ageGroups.joinToString(", ") { it.name }.ifBlank { null },
        t.league.takeIf { t.leagueKnown },
    ).joinToString(" · ")

    /**
     * The badge for a Fest side (SB-2056, web SB-2054): "HG" or "AD", else
     * null. Never guessed from a team name — "Academy" in a name says nothing.
     */
    fun sideBadge(league: String?): String? = when (league) {
        FestFilters.HOMEGROWN -> "HG"
        FestFilters.ACADEMY -> "AD"
        else -> null
    }

    /** One side's badge on a match, from `home_team_league` / `away_team_league`. */
    fun sideBadge(m: TournamentMatch, home: Boolean): String? =
        sideBadge(if (home) m.homeTeamLeague else m.awayTeamLeague)

    /**
     * A picked team's side: the search result's `league`, else the team's own
     * side of its matches (a club can bring "NEFC", "NEFC Academy" and "NEFC
     * South" to one age). Null when neither knows: show nothing.
     */
    fun side(t: TournamentTeam, matches: List<TournamentMatch> = emptyList()): String? =
        sideBadge(t.league.takeIf { t.leagueKnown })
            ?: matches.firstNotNullOfOrNull { m ->
                when (t.teamId) {
                    m.homeTeam?.id -> sideBadge(m, home = true)
                    m.awayTeam?.id -> sideBadge(m, home = false)
                    else -> null
                }
            }

    /**
     * The team-mode chip, "NEFC · HG · U19", split so the name alone can be
     * cut short on a small phone: (name, " · HG · U19"). Ages already in the
     * name are not repeated.
     */
    fun chipParts(t: TournamentTeam, side: String?): Pair<String, String> {
        val ages = t.ageGroups.joinToString("/") { it.name }.takeIf { it.isNotEmpty() && !t.name.contains(it) }
        return t.name to listOfNotNull(side, ages).joinToString("") { " · $it" }
    }

    /** The team-mode chip as one string: "NEFC · HG · U19". */
    fun chipLabel(t: TournamentTeam, side: String? = null): String =
        chipParts(t, side).let { (name, rest) -> name + rest }

    /**
     * The ages a picked team's schedule can be narrowed to (SB-1895): the
     * ages search said it plays, plus any seen on its loaded matches, youngest
     * first. Fewer than two means there is nothing to choose: no chips.
     */
    fun ageOptions(t: TournamentTeam, matches: List<TournamentMatch> = emptyList()): List<AgeGroupDto> =
        (t.ageGroups + matches.mapNotNull { it.ageGroup })
            .filter { it.name.isNotBlank() }
            .distinctBy { it.id }
            .sortedWith(compareBy({ ageNumber(it.name) ?: Int.MAX_VALUE }, { it.name }))

    private fun ageNumber(name: String): Int? = Regex("""\d+""").find(name)?.value?.toIntOrNull()
}
