package com.missingtable.scorer.domain

/**
 * Posting a Fest conference to the @getmissingtable Story (SB-2104, web
 * SB-2102 / SB-2103): its day as a schedule or results, or its
 * cross-conference table. The server draws the cards; this names the
 * choices.
 */
object ConferenceStory {

    const val SCHEDULE = "schedule"
    const val RESULTS = "results"
    val MODES = listOf(SCHEDULE, RESULTS)

    /** The conference day card (backend `fest-conference-day-story`). */
    const val DAY_TEMPLATE = "fest-conference-day-story"

    fun label(mode: String): String = if (mode == RESULTS) "Results" else "Schedule"

    /** The admin's word -> the card's own mode for share-card. */
    fun cardMode(mode: String): String = if (mode == RESULTS) ShareCards.RESULT else ShareCards.PREVIEW

    /** Once there are results, they are what an admin is after. */
    fun initialMode(offered: List<String>): String = if (RESULTS in offered) RESULTS else SCHEDULE

    fun dayConfirm(mode: String): String =
        "Post the ${label(mode).lowercase()} to the MissingTable Instagram Story?"

    /** The page's chosen conference when it is in the table, else the table's first. */
    fun initialConference(ids: List<Int>, preferred: Int?): Int =
        preferred?.takeIf { it in ids } ?: ids.first()

    /** "u15-showcase-northeast-hg-sat-dec-5-schedule.png" from the server's subject. */
    fun fileName(subject: String?, suffix: String): String {
        val base = subject.orEmpty().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "conference" }
        return "$base-$suffix.png"
    }
}
