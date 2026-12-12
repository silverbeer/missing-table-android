package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.SuspensionRisk
import com.missingtable.scorer.data.api.SuspensionRiskPlayer

/**
 * Players sent off in their team's previous match (SB-2117). What a red costs
 * differs by competition, so MT never benches anyone itself: the scorer is
 * asked, once per player per match, whether each may play.
 */
object Suspensions {

    /**
     * The flagged players to ask about: those in the squad ([squad] — the XI
     * and everyone available for it) not already [answered]. In flag order.
     */
    fun toAsk(risk: SuspensionRisk?, squad: Set<Int>, answered: Set<Int>): List<SuspensionRiskPlayer> =
        risk?.players.orEmpty()
            .filter { it.playerId in squad && it.playerId !in answered }
            .distinctBy { it.playerId }

    /**
     * "#32 Declan M was sent off last match (vs NEFC, 2026-12-11). Rules
     * differ by competition. Is he eligible to play?" — any missing part is
     * left out rather than shown as "?". [fallbackName] is the roster's name,
     * for when the flag carries none.
     */
    fun question(player: SuspensionRiskPlayer, risk: SuspensionRisk, fallbackName: String? = null): String {
        val who = listOfNotNull(
            player.jerseyNumber?.let { "#$it" },
            player.playerName?.takeIf { it.isNotBlank() } ?: fallbackName,
        ).joinToString(" ").ifBlank { "A player" }
        val prev = risk.previousMatch
        val context = listOfNotNull(prev?.opponent?.let { "vs $it" }, prev?.matchDate?.take(10))
            .joinToString(", ")
        val last = if (context.isEmpty()) "last match" else "last match ($context)"
        return "$who was sent off $last. Rules differ by competition. Is he eligible to play?"
    }
}

/**
 * The scorer's answers, held for the app session (SB-2117): asked once per
 * player per match, and "not eligible" keeps him out of that match's squad on
 * every screen. Not persisted — a restart asks again, which is harmless.
 */
class SuspensionAnswers {
    private val answers = mutableMapOf<Pair<Int, Int>, Boolean>()

    @Synchronized
    fun record(matchId: Int, playerId: Int, eligible: Boolean) {
        answers[matchId to playerId] = eligible
    }

    @Synchronized
    fun answered(matchId: Int): Set<Int> =
        answers.keys.filter { it.first == matchId }.mapTo(mutableSetOf()) { it.second }

    @Synchronized
    fun ineligible(matchId: Int): Set<Int> =
        answers.filter { (k, eligible) -> k.first == matchId && !eligible }.keys.mapTo(mutableSetOf()) { it.second }
}
