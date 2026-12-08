package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TournamentBracket
import com.missingtable.scorer.data.api.TournamentMatch

/**
 * A knockout bracket on the Fest screen (SB-2090): which bracket opens, and
 * where each match sits. A port of the web's `utils/tournamentBrackets.js`
 * and `utils/bracketLayout.js` (SB-1986, SB-2088), so the phone places every
 * match exactly where the web does. Pure.
 */
object Bracket {

    /** A bracket's rounds, earliest first, with the slots each has in a 32-team tree. */
    enum class Round(val key: String, val heading: String, val slots: Int) {
        ROUND_OF_32("round_of_32", "Round of 32", 16),
        ROUND_OF_16("round_of_16", "Round of 16", 8),
        QUARTERFINAL("quarterfinal", "Quarterfinals", 4),
        SEMIFINAL("semifinal", "Semifinals", 2),
        FINAL("final", "Final", 1),
    }

    /** One round's column: a match or null (not drawn yet, "TBD") per slot. */
    data class Column(val round: Round, val cells: List<TournamentMatch?>)

    // ── Which bracket opens (tournamentBrackets.js) ─────────────────────────

    /**
     * The age group to open: the viewer's team's bracket age, else [initialAgeId]
     * when it has a bracket, else the first age (in [orderedAgeIds]) with one.
     * Null when there are no brackets.
     */
    fun pickAge(brackets: List<TournamentBracket>, orderedAgeIds: List<Int>, initialAgeId: Int?, teamId: Int?): Int? {
        if (brackets.isEmpty()) return null
        if (teamId != null) {
            orderedAgeIds.firstOrNull { age -> brackets.any { it.ageGroupId == age && teamId in it.teamIds } }
                ?.let { return it }
        }
        if (initialAgeId != null && brackets.any { it.ageGroupId == initialAgeId }) return initialAgeId
        return orderedAgeIds.firstOrNull { age -> brackets.any { it.ageGroupId == age } } ?: brackets.first().ageGroupId
    }

    /** Of one age's brackets, the viewer's team's, else the first. */
    fun pick(ageBrackets: List<TournamentBracket>, teamId: Int?): TournamentBracket? {
        if (teamId != null) ageBrackets.firstOrNull { teamId in it.teamIds }?.let { return it }
        return ageBrackets.firstOrNull()
    }

    // ── Where each match sits (bracketLayout.js) ────────────────────────────

    /**
     * Every round's slots, R32 → Final. A match goes at its
     * `tournament_round_order` when it has a free one; else at the slot its
     * teams fed in from (feeder pair 2k, 2k+1 → slot k); else in id order in
     * whatever is left. Matches outside these rounds (third place) are ignored.
     */
    fun place(matches: List<TournamentMatch>): Map<Round, List<TournamentMatch?>> {
        val cells = LinkedHashMap<Round, List<TournamentMatch?>>()
        var feeder: List<TournamentMatch?> = emptyList()
        for (round in Round.entries) {
            val placed = placeByFeeder(matches.filter { it.tournamentRound == round.key }, feeder, round.slots)
            cells[round] = placed
            feeder = placed
        }
        return cells
    }

    /**
     * The columns to draw: from the earliest round with a match through the
     * Final, so a 16-team bracket opens on its Round of 16. Empty when no
     * match is on a bracket round.
     */
    fun columns(matches: List<TournamentMatch>): List<Column> {
        val placed = place(matches)
        val first = Round.entries.indexOfFirst { r -> placed.getValue(r).any { it != null } }
        if (first < 0) return emptyList()
        return Round.entries.drop(first).map { Column(it, placed.getValue(it)) }
    }

    private fun placeByFeeder(matches: List<TournamentMatch>, feeder: List<TournamentMatch?>, slots: Int): List<TournamentMatch?> {
        val placed = arrayOfNulls<TournamentMatch>(slots)
        val unresolved = mutableListOf<TournamentMatch>()
        // Explicit order wins; a collision or an out-of-range slot falls through.
        for (m in matches) {
            val slot = m.tournamentRoundOrder
            if (slot == null || slot < 0 || slot >= slots || placed[slot] != null) unresolved += m else placed[slot] = m
        }
        val feederSlotByTeam = HashMap<Int, Int>()
        feeder.forEachIndexed { slot, m ->
            m?.homeTeam?.id?.let { feederSlotByTeam[it] = slot }
            m?.awayTeam?.id?.let { feederSlotByTeam[it] = slot }
        }
        val stillUnresolved = mutableListOf<TournamentMatch>()
        for (m in unresolved) {
            val feederSlots = listOfNotNull(
                m.homeTeam?.id?.let(feederSlotByTeam::get),
                m.awayTeam?.id?.let(feederSlotByTeam::get),
            )
            if (feederSlots.isEmpty()) {
                stillUnresolved += m
                continue
            }
            val target = feederSlots.min() / 2
            if (target >= slots || placed[target] != null) stillUnresolved += m else placed[target] = m
        }
        var cursor = 0
        for (m in stillUnresolved.sortedBy { it.id }) {
            while (cursor < slots && placed[cursor] != null) cursor++
            if (cursor >= slots) break
            placed[cursor] = m
        }
        return placed.toList()
    }

    // ── One match's cell ────────────────────────────────────────────────────

    /** Whether [home] (else away) won: a completed match, on goals or a shootout. */
    fun isWinner(m: TournamentMatch, home: Boolean): Boolean {
        if (m.matchStatus != "completed") return false
        val h = m.homeScore ?: return false
        val a = m.awayScore ?: return false
        if (h == a) {
            val hp = m.homePenaltyScore ?: return false
            val ap = m.awayPenaltyScore ?: return false
            return if (home) hp > ap else ap > hp
        }
        return if (home) h > a else a > h
    }

    private val SCORED = setOf("completed", "in_progress", "forfeit")

    /**
     * One side's score: "2", "1 (4)" after a shootout, or "" before a result.
     * A match not yet under way can carry a stored 0:0, so only a scored
     * status shows one (as the web does; it prints "TBD" where this is blank).
     */
    fun score(m: TournamentMatch, home: Boolean): String {
        if (m.matchStatus !in SCORED) return ""
        val h = m.homeScore ?: return ""
        val a = m.awayScore ?: return ""
        val base = if (home) h else a
        val hp = m.homePenaltyScore
        val ap = m.awayPenaltyScore
        return if (hp != null && ap != null) "$base (${if (home) hp else ap})" else "$base"
    }

    /** "Final", "Live", "Cancelled", or null for a match still to play. */
    fun status(m: TournamentMatch): String? = when (m.matchStatus) {
        "completed", "forfeit" -> "Final"
        "live", "in_progress" -> "Live"
        "cancelled" -> "Cancelled"
        else -> null
    }

    // ── The share card (SB-2089, web SB-2088) ───────────────────────────────

    /** The server's bracket card, 9:16. Drawn from any match of the bracket. */
    const val CARD_TEMPLATE = "bracket-story"

    /** A match to draw the card from: the first on a bracket round, as the server picks. */
    fun cardMatch(matches: List<TournamentMatch>): TournamentMatch? {
        val rounds = Round.entries.map { it.key }.toSet()
        return matches.firstOrNull { it.tournamentRound in rounds }
    }

    /** "U16 · GA Cup Qualifier Bracket C", as the server names it. */
    fun subject(ageGroup: String?, group: String): String =
        if (!ageGroup.isNullOrBlank() && ageGroup != "Unknown") "$ageGroup · $group" else group

    /** "u16-ga-cup-qualifier-bracket-c.png" */
    fun fileName(subject: String): String =
        subject.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "bracket" } + ".png"
}
