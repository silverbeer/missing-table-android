package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.InstagramDayAnchor
import com.missingtable.scorer.data.api.InstagramDayInfo
import com.missingtable.scorer.data.api.InstagramDayRequest
import com.missingtable.scorer.data.api.TournamentMatch
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Posting a club's or team's Fest day to @getmissingtable Stories by hand
 * (SB-2023, backend SB-2019). The server draws and posts the cards; the app
 * previews them, confirms and shows what happened (SB-2027).
 */
object InstagramDay {

    /** What is being posted: one club's day, or one team at one age group. */
    sealed interface Subject {
        /** A club's day: [date] is YYYY-MM-DD, the day the Club Day view shows. */
        data class Club(val clubId: Int, val date: String) : Subject

        /** A team's Fest schedule, then its conference table, at [ageGroupId]. */
        data class Team(val teamId: Int, val ageGroupId: Int?) : Subject
    }

    /** The GET's query, or the POST's body with [templates] (null posts all). */
    fun request(subject: Subject, templates: List<String>? = null): InstagramDayRequest = when (subject) {
        is Subject.Club -> InstagramDayRequest(clubId = subject.clubId, date = subject.date, templates = templates)
        is Subject.Team -> InstagramDayRequest(teamId = subject.teamId, ageGroupId = subject.ageGroupId, templates = templates)
    }

    const val ACCOUNT = "@getmissingtable"
    /** Opens in the Instagram app when installed, else the browser. */
    const val STORIES_URL = "https://www.instagram.com/stories/getmissingtable/"

    private val CLOCK = DateTimeFormatter.ofPattern("h:mm")

    /** "9:41" in [zone], or null when [iso] can't be read. */
    fun clock(iso: String?, zone: ZoneId): String? = iso?.let {
        runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone).format(CLOCK) }
            .recoverCatching { _ -> Instant.parse(it).atZone(zone).format(CLOCK) }
            .getOrNull()
    }

    fun clock(at: Instant, zone: ZoneId): String = at.atZone(zone).format(CLOCK)

    /** The button: says when the day last posted, so a second post is deliberate. */
    fun buttonLabel(lastPostedAt: String?, zone: ZoneId): String =
        clock(lastPostedAt, zone)?.let { "Posted $it · Post again" } ?: "Post to Instagram"

    fun stories(n: Int): String = if (n == 1) "1 Story" else "$n Stories"

    /** "Post 2 Stories publicly" */
    fun postLabel(n: Int): String = "Post ${stories(n)} publicly"

    fun postingLabel(n: Int): String = "Posting ${stories(n)} to $ACCOUNT…"

    /** The headline once Instagram took every Story. */
    fun postedTitle(at: Instant, zone: ZoneId): String = "Posted to $ACCOUNT at ${clock(at, zone)}"

    fun incompleteTitle(posted: Int): String = "Posted ${stories(posted)}; the rest did not post."

    /** The server's own words when it sent any; it writes them to be shown. */
    fun failure(detail: String?): String =
        detail?.takeIf { it.isNotBlank() } ?: "Couldn't post to Instagram. Try again."

    /** No answer in time: the server may still have posted. */
    const val TIMED_OUT = "No answer from MissingTable. Check Instagram before trying again."

    const val OFFLINE = "Couldn't reach MissingTable. Nothing was posted."

    /**
     * The match and side the cards are drawn from: the server's (SB-2026),
     * else picked here the server's way from the [matches] on screen. Any
     * match of the day draws the same card; the side is the subject's.
     */
    fun anchor(info: InstagramDayInfo?, subject: Subject, matches: List<TournamentMatch>): InstagramDayAnchor? =
        info?.anchor ?: localAnchor(subject, matches)

    fun localAnchor(subject: Subject, matches: List<TournamentMatch>): InstagramDayAnchor? {
        for (m in matches) {
            when (subject) {
                is Subject.Club -> {
                    val day = m.matchDate?.take(10)
                    if (day != null && day != subject.date) continue
                    if (m.homeTeamClub?.id == subject.clubId) return InstagramDayAnchor(m.id, "home")
                    if (m.awayTeamClub?.id == subject.clubId) return InstagramDayAnchor(m.id, "away")
                }
                is Subject.Team -> {
                    if (subject.ageGroupId != null && m.ageGroup?.id != subject.ageGroupId) continue
                    if (m.homeTeam?.id == subject.teamId) return InstagramDayAnchor(m.id, "home")
                    if (m.awayTeam?.id == subject.teamId) return InstagramDayAnchor(m.id, "away")
                }
            }
        }
        return null
    }
}
