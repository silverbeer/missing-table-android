package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.SuspensionPreviousMatch
import com.missingtable.scorer.data.api.SuspensionRisk
import com.missingtable.scorer.data.api.SuspensionRiskPlayer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SuspensionsTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private val risk = SuspensionRisk(
        previousMatch = SuspensionPreviousMatch(id = 501, matchDate = "2026-12-11", opponent = "NEFC", opponentId = 8),
        players = listOf(
            SuspensionRiskPlayer(32, "Declan M", 32),
            SuspensionRiskPlayer(40, "Not Here", 4),
        ),
    )

    @Test
    fun `decodes the suspension-risk response`() {
        val r = json.decodeFromString<SuspensionRisk>(
            """
            {"previous_match": {"id": 501, "match_date": "2026-12-11", "opponent": "NEFC", "opponent_id": 8},
             "players": [{"player_id": 32, "player_name": "Declan M", "jersey_number": 32},
                         {"player_id": 33, "player_name": null, "jersey_number": null}]}
            """.trimIndent()
        )
        assertEquals(risk.previousMatch, r.previousMatch)
        assertEquals(SuspensionRiskPlayer(32, "Declan M", 32), r.players.first())
        assertNull(r.players[1].playerName)
    }

    @Test
    fun `no earlier match decodes to nobody to ask about`() {
        val r = json.decodeFromString<SuspensionRisk>("""{"previous_match": null, "players": []}""")
        assertNull(r.previousMatch)
        assertEquals(emptyList<SuspensionRiskPlayer>(), Suspensions.toAsk(r, setOf(32), emptySet()))
    }

    @Test
    fun `asks only about flagged players in the squad, once`() {
        assertEquals(listOf(32), Suspensions.toAsk(risk, setOf(1, 32), emptySet()).map { it.playerId })
        assertEquals(emptyList<Int>(), Suspensions.toAsk(risk, setOf(1, 32), setOf(32)).map { it.playerId })
        assertEquals(emptyList<Int>(), Suspensions.toAsk(null, setOf(32), emptySet()).map { it.playerId })
    }

    @Test
    fun `the question names the player, opponent and date`() {
        assertEquals(
            "#32 Declan M was sent off last match (vs NEFC, 2026-12-11). Rules differ by competition. Is he eligible to play?",
            Suspensions.question(risk.players.first(), risk),
        )
    }

    @Test
    fun `missing parts are left out, the roster name fills in`() {
        val bare = SuspensionRisk(previousMatch = SuspensionPreviousMatch(id = 1), players = emptyList())
        assertEquals(
            "Sam was sent off last match. Rules differ by competition. Is he eligible to play?",
            Suspensions.question(SuspensionRiskPlayer(7), bare, fallbackName = "Sam"),
        )
    }

    @Test
    fun `answers are per match and remember who is not eligible`() {
        val answers = SuspensionAnswers()
        answers.record(10, 32, eligible = false)
        answers.record(10, 40, eligible = true)
        answers.record(11, 50, eligible = false)
        assertEquals(setOf(32, 40), answers.answered(10))
        assertEquals(setOf(32), answers.ineligible(10))
        assertEquals(setOf(50), answers.ineligible(11))
    }
}
