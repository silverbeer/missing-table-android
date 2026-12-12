package com.missingtable.scorer.domain

/**
 * Marking a match postponed from the live screen (SB-2119). The web does it
 * by setting the status to Postponed in the match edit form, a PATCH of
 * `match_status`; the app sends the same PATCH, online only like the
 * half-length correction.
 *
 * Offered before kickoff only: a match that kicked off and stopped was not
 * postponed, and its clock and events would contradict the status.
 */
object Postpone {

    const val STATUS = "postponed"

    /** Statuses a match is never postponed from: it is over, or already off. */
    private val SETTLED = setOf("completed", "forfeit", "cancelled", STATUS)

    fun offered(stage: ClockStage, matchStatus: String?): Boolean =
        stage == ClockStage.NOT_STARTED && matchStatus !in SETTLED

    const val TITLE = "Mark postponed?"

    fun confirmText(home: String, away: String): String =
        "$home v $away will show as Postponed for everyone. Lineups are kept, and if it is " +
            "played after all, START MATCH still works."

    const val DONE = "Match marked postponed"

    const val FAILED = "Couldn't mark postponed — needs a connection"
}
