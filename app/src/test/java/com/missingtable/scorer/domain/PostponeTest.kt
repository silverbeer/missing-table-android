package com.missingtable.scorer.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-2119: Mark postponed is a pre-kickoff action. */
class PostponeTest {

    @Test
    fun `offered before kickoff`() {
        assertTrue(Postpone.offered(ClockStage.NOT_STARTED, "scheduled"))
        assertTrue(Postpone.offered(ClockStage.NOT_STARTED, null))
        // The status says live but the clock never started: still not played.
        assertTrue(Postpone.offered(ClockStage.NOT_STARTED, "live"))
    }

    @Test
    fun `not once the match kicked off`() {
        listOf(ClockStage.FIRST_HALF, ClockStage.HALFTIME, ClockStage.SECOND_HALF, ClockStage.ENDED).forEach {
            assertFalse(it.name, Postpone.offered(it, "live"))
        }
    }

    @Test
    fun `not when it is already off or over`() {
        listOf("postponed", "cancelled", "completed", "forfeit").forEach {
            assertFalse(it, Postpone.offered(ClockStage.NOT_STARTED, it))
        }
    }
}
