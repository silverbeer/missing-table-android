package com.missingtable.scorer.domain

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
}
