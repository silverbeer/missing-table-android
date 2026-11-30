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

    /** The team-mode chip: "IFA U15". */
    fun chipLabel(t: TournamentTeam): String {
        val ages = t.ageGroups.joinToString("/") { it.name }
        return if (ages.isEmpty() || t.name.contains(ages)) t.name else "${t.name} $ages"
    }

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
