package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.InstagramDayRequest
import com.missingtable.scorer.data.api.InstagramDayResult
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Posting a club's or team's Fest day to @getmissingtable Stories by hand
 * (SB-2023, backend SB-2019). The server draws and posts the cards; the app
 * only asks, confirms and shows what happened.
 */
object InstagramDay {

    /** What is being posted: one club's day, or one team at one age group. */
    sealed interface Subject {
        /** A club's day: [date] is YYYY-MM-DD, the day the Club Day view shows. */
        data class Club(val clubId: Int, val date: String) : Subject

        /** A team's Fest schedule, then its conference table, at [ageGroupId]. */
        data class Team(val teamId: Int, val ageGroupId: Int?) : Subject
    }

    fun request(subject: Subject): InstagramDayRequest = when (subject) {
        is Subject.Club -> InstagramDayRequest(clubId = subject.clubId, date = subject.date)
        is Subject.Team -> InstagramDayRequest(teamId = subject.teamId, ageGroupId = subject.ageGroupId)
    }

    const val CONFIRM_LEAD = "Posts publicly to @getmissingtable Stories:"

    private val CLOCK = DateTimeFormatter.ofPattern("h:mm")

    /** "9:41" in [zone], or null when [iso] can't be read. */
    fun clock(iso: String?, zone: ZoneId): String? = iso?.let {
        runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone).format(CLOCK) }.getOrNull()
    }

    fun lastPosted(iso: String?, zone: ZoneId): String? = clock(iso, zone)?.let { "Last posted $it" }

    /** What to say after a POST that answered 2xx. */
    fun success(result: InstagramDayResult, at: Instant, zone: ZoneId): String {
        if (result.incomplete) {
            val n = result.posted.size
            return "Posted $n ${if (n == 1) "Story" else "Stories"}; the rest did not post."
        }
        return "Posted at ${at.atZone(zone).format(CLOCK)}"
    }

    /** The server's own words when it sent any; it writes them to be shown. */
    fun failure(detail: String?): String =
        detail?.takeIf { it.isNotBlank() } ?: "Couldn't post to Instagram. Try again."

    /** No answer in time: the server may still have posted. */
    const val TIMED_OUT = "No answer from MissingTable. Check Instagram before trying again."

    const val OFFLINE = "Couldn't reach MissingTable. Nothing was posted."
}
