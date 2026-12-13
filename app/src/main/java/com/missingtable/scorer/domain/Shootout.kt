package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.LiveMatchState
import com.missingtable.scorer.data.api.MatchEvent

/**
 * A live penalty shootout (SB-2128, backend SB-2127).
 *
 * Pure: the rules here mirror `shootout_winner` in the backend's
 * `dao/live_shootout.py` and `frontend/src/utils/shootout.js` — change all
 * three together. The server refuses END MATCH until the shootout is decided
 * by the same rule, so a disagreement would stall the sync queue.
 */
object Shootout {

    /** Kicks each before sudden death when none was chosen. */
    const val DEFAULT_BEST_OF = 5
    const val MIN_BEST_OF = 1
    const val MAX_BEST_OF = 10

    enum class Side { HOME, AWAY }

    /** One kick: [playerName] null when nobody recorded who took it. */
    data class Kick(val id: Int, val scored: Boolean, val playerName: String?)

    data class Rows(val home: List<Kick>, val away: List<Kick>) {
        val homeScore: Int get() = home.count { it.scored }
        val awayScore: Int get() = away.count { it.scored }
        val total: Int get() = home.size + away.size
    }

    /** Each side's kicks in order, from penalty_kick events oldest first. */
    fun rows(kicks: List<MatchEvent>, homeTeamId: Int?, awayTeamId: Int?): Rows {
        val home = mutableListOf<Kick>()
        val away = mutableListOf<Kick>()
        kicks.filter { it.eventType == PENALTY_KICK }.forEach { e ->
            val kick = Kick(e.id, e.penaltyScored == true, e.playerName)
            when (e.teamId) {
                null -> Unit
                homeTeamId -> home += kick
                awayTeamId -> away += kick
            }
        }
        return Rows(home, away)
    }

    /**
     * The winner once the shootout is decided, else null. Within the first
     * [bestOf] kicks each, decided as soon as one side cannot catch up (best
     * of 3: 3-1 after five kicks). After that, sudden death: decided when both
     * have taken the same number of kicks and the score is not level.
     */
    fun winner(rows: Rows, bestOf: Int?): Side? {
        val n = bestOf ?: DEFAULT_BEST_OF
        val h = rows.homeScore
        val a = rows.awayScore
        val hTaken = rows.home.size
        val aTaken = rows.away.size
        if (hTaken <= n && aTaken <= n) {
            if (h > a + (n - aTaken)) return Side.HOME
            if (a > h + (n - hTaken)) return Side.AWAY
            return null
        }
        if (hTaken == aTaken && h != a) return if (h > a) Side.HOME else Side.AWAY
        return null
    }

    /** True once either side has kicked past the best-of kicks. */
    fun suddenDeath(rows: Rows, bestOf: Int?): Boolean {
        val n = bestOf ?: DEFAULT_BEST_OF
        return rows.home.size > n || rows.away.size > n
    }

    /**
     * END MATCH on a level match where draws are settled on penalties offers
     * Go to Pens (Flex, a shootout tournament, a knockout). League play never:
     * the server says which via [LiveMatchState.shootoutEligible].
     */
    fun offerPens(state: LiveMatchState): Boolean =
        state.shootoutEligible && (state.homeScore ?: 0) == (state.awayScore ?: 0)

    /** "Best of 3", or "Sudden death" once past it. */
    fun formatLabel(rows: Rows, bestOf: Int?): String =
        if (suddenDeath(rows, bestOf)) "Sudden death" else "Best of ${bestOf ?: DEFAULT_BEST_OF}"

    const val PENALTY_KICK = "penalty_kick"
}
