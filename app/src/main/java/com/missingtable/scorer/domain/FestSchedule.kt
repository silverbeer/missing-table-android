package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.FilterAgeGroup
import com.missingtable.scorer.data.api.FilterDay
import com.missingtable.scorer.data.api.TournamentMatch
import java.time.Instant
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The large-tournament (MLS NEXT Fest) schedule rules (SB-1884), ported from
 * the web's `useTournamentMatches.js` / `utils/tournamentDays.js` so the app
 * and the site open on the same day, the same age group and the same slots.
 *
 * Contract: missing-table `docs/features/TOURNAMENTS.md` "Large tournaments".
 */
object FestSchedule {

    /** Over this many matches a tournament is paged (web: LARGE_TOURNAMENT_MATCH_THRESHOLD). */
    const val LARGE_THRESHOLD = 300

    /**
     * Rows per page. MUST equal the backend's DEFAULT_LIMIT (200): only
     * canonical pages are cached server-side, so any other size is a DB read.
     */
    const val PAGE_SIZE = 200

    fun isLarge(matchCount: Int): Boolean = matchCount > LARGE_THRESHOLD

    private val DATE_KEY = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun isDateKey(s: String?): Boolean =
        s != null && DATE_KEY.matches(s) && runCatching { LocalDate.parse(s) }.isSuccess

    /**
     * The age group a large tournament opens on: the [wanted] one when it is
     * listed, else the first playing on the requested day, else the first
     * with any matches (or uncounted), else the first. Null on an empty list.
     */
    fun pickAgeGroup(ageGroups: List<FilterAgeGroup>, wanted: Int? = null): Int? {
        if (ageGroups.isEmpty()) return null
        if (wanted != null && ageGroups.any { it.id == wanted }) return wanted
        return ageGroups.firstOrNull { (it.matchesOnDate ?: 0) > 0 }?.id
            ?: ageGroups.firstOrNull { it.matches == null || it.matches > 0 }?.id
            ?: ageGroups.first().id
    }

    /**
     * The day to show: [wanted] when the tournament plays on it, else [today]
     * when it does, else its first day. Null when there are no days.
     */
    fun pickDefaultDay(days: List<FilterDay>?, today: String?, wanted: String? = null): String? {
        val list = days.orEmpty().map { it.date }.filter(::isDateKey)
        if (list.isEmpty()) return null
        if (wanted != null && wanted in list) return wanted
        if (today != null && today in list) return today
        return list.first()
    }

    /** The day before (step -1) or after (step 1) [current]; null at either end — no wrap. */
    fun adjacentDay(days: List<FilterDay>?, current: String?, step: Int): String? {
        val list = days.orEmpty().map { it.date }
        val i = list.indexOf(current)
        if (i == -1) return null
        return list.getOrNull(i + step)
    }

    data class DayChip(val weekday: String, val day: String, val month: String)

    fun dayChip(key: String): DayChip {
        if (!isDateKey(key)) return DayChip("", "", "")
        val d = LocalDate.parse(key)
        return DayChip(
            weekday = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US),
            day = d.dayOfMonth.toString(),
            month = d.month.getDisplayName(TextStyle.SHORT, Locale.US),
        )
    }

    private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.US)

    /** "Thursday, December 10". */
    fun formatDayLong(key: String?): String =
        if (isDateKey(key)) LocalDate.parse(key).format(LONG_DAY) else ""

    // ── venue time ──────────────────────────────────────────────────────────

    // US states by name and postal code → zone; a state spanning two zones
    // takes the one most of it is in. Mirrors STATE_ZONES on the web.
    private val STATE_ZONES: Map<String, List<String>> = mapOf(
        "America/New_York" to listOf(
            "connecticut", "ct", "delaware", "de", "district of columbia", "dc", "washington, dc",
            "florida", "fl", "georgia", "ga", "maine", "me", "maryland", "md", "massachusetts", "ma",
            "michigan", "mi", "new hampshire", "nh", "new jersey", "nj", "new york", "ny",
            "north carolina", "nc", "ohio", "oh", "pennsylvania", "pa", "rhode island", "ri",
            "south carolina", "sc", "vermont", "vt", "virginia", "va", "west virginia", "wv",
            "indiana", "in", "kentucky", "ky",
        ),
        "America/Chicago" to listOf(
            "alabama", "al", "arkansas", "ar", "illinois", "il", "iowa", "ia", "kansas", "ks",
            "louisiana", "la", "minnesota", "mn", "mississippi", "ms", "missouri", "mo",
            "nebraska", "ne", "north dakota", "nd", "oklahoma", "ok", "south dakota", "sd",
            "tennessee", "tn", "texas", "tx", "wisconsin", "wi",
        ),
        "America/Denver" to listOf(
            "colorado", "co", "idaho", "id", "montana", "mt", "new mexico", "nm", "utah", "ut",
            "wyoming", "wy",
        ),
        "America/Phoenix" to listOf("arizona", "az"),
        "America/Los_Angeles" to listOf("california", "ca", "nevada", "nv", "oregon", "or", "washington", "wa"),
    )

    private val ZONE_BY_STATE: Map<String, String> =
        STATE_ZONES.flatMap { (zone, names) -> names.map { it to zone } }.toMap()

    /**
     * The zone a tournament is played in, read off the state at the end of
     * its `location` ("Mesa, Arizona" → America/Phoenix). Null when it does
     * not say — callers then fall back to the device's zone.
     */
    fun venueZone(location: String?): ZoneId? {
        val loc = location?.trim()?.lowercase().orEmpty()
        if (loc.isEmpty()) return null
        ZONE_BY_STATE[loc]?.let { return ZoneId.of(it) }
        val parts = loc.split(',').map { it.trim() }
        for (i in parts.indices.reversed()) {
            ZONE_BY_STATE[parts[i]]?.let { return ZoneId.of(it) }
        }
        return null
    }

    /** A kickoff as an instant, or null when absent or unreadable. */
    fun kickoffInstant(iso: String?): Instant? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant() }.getOrNull()
            ?: runCatching { Instant.parse(iso) }.getOrNull()
            // A bare local timestamp carries no zone: the backend stores UTC.
            ?: runCatching { LocalDateTime.parse(iso).atZone(ZoneId.of("UTC")).toInstant() }.getOrNull()
    }

    private val KICKOFF = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    /** "8:00 AM" in [zone], or null when the kickoff is unknown. */
    fun formatKickoff(iso: String?, zone: ZoneId): String? =
        kickoffInstant(iso)?.atZone(zone)?.format(KICKOFF)

    /** "MST" for [zone] at [at]. */
    fun zoneAbbreviation(zone: ZoneId, at: Instant = Instant.now()): String =
        DateTimeFormatter.ofPattern("zzz", Locale.US).format(at.atZone(zone))

    data class Slot(val key: String, val label: String?, val matches: List<TournamentMatch>)

    /**
     * Matches under kickoff time-slot headers, in kickoff order. Matches with
     * no kickoff collect last under a null slot ("Time TBD") rather than vanish.
     */
    fun timeSlots(matches: List<TournamentMatch>, zone: ZoneId): List<Slot> {
        val sorted = matches.sortedWith(
            compareBy<TournamentMatch>({ kickoffInstant(it.scheduledKickoff) == null })
                .thenBy { kickoffInstant(it.scheduledKickoff) }
                .thenBy { it.id },
        )
        val slots = LinkedHashMap<String?, MutableList<TournamentMatch>>()
        for (m in sorted) slots.getOrPut(formatKickoff(m.scheduledKickoff, zone)) { mutableListOf() } += m
        return slots.map { (label, ms) -> Slot(label ?: "tbd", label, ms) }
    }

    /** Matches by day (no day strip: an older API or a team's whole schedule). */
    fun byDay(matches: List<TournamentMatch>): List<Pair<String?, List<TournamentMatch>>> =
        matches.groupBy { it.matchDate?.takeIf(::isDateKey) }
            .toList()
            .sortedWith(compareBy({ it.first == null }, { it.first }))

    /**
     * Appends [page] to [loaded], dropping ids already present — a score
     * landing between two requests can shift the server's order by a row.
     */
    fun appendPage(loaded: List<TournamentMatch>, page: List<TournamentMatch>): List<TournamentMatch> {
        val seen = loaded.mapTo(HashSet()) { it.id }
        return loaded + page.filter { seen.add(it.id) }
    }

    /**
     * Whether a list holds more than one age group — a team search across a
     * club's ages (SB-1889). Matches with no age group don't count either way.
     */
    fun mixesAgeGroups(matches: List<TournamentMatch>): Boolean =
        matches.mapNotNullTo(HashSet()) { it.ageGroup?.id }.size > 1

    /** "Showing 200 of 412 matches", or null when everything is shown. */
    fun showingLabel(loaded: Int, total: Int): String? =
        if (loaded < total) "Showing $loaded of $total matches" else null

    // ── a match on a card ───────────────────────────────────────────────────

    private val FINISHED = setOf("completed", "forfeit", "played")

    /**
     * A card's state. SCHEDULED, IN_PROGRESS, AWAITING and NOT_REPORTED are
     * all a stored `scheduled`/`tbd`, read with the kickoff and the score
     * (web `unresolvedPhase`, SB-1958; android SB-1980). The stored status
     * is the scraper's and is often stale mid-tournament.
     */
    enum class State { SCHEDULED, IN_PROGRESS, AWAITING, NOT_REPORTED, LIVE, FINAL, OTHER }

    /** How long after kickoff an unscored match stops reading "In progress". */
    val AWAITING_SCORE_AFTER: Duration = Duration.ofHours(2)

    fun state(m: TournamentMatch, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): State =
        when (m.matchStatus?.lowercase()) {
            "live", "in_progress" -> State.LIVE
            in FINISHED -> State.FINAL
            null, "", "scheduled", "tbd" -> unresolved(m, now, zone)
            else -> State.OTHER
        }

    private fun unresolved(m: TournamentMatch, now: Instant, zone: ZoneId): State {
        // A posted score is the result, whatever the status says.
        if (m.homeScore != null && m.awayScore != null) return State.FINAL
        // The match day is over with no score (SB-889): the calendar day, not
        // kickoff, so a match two hours late never flips mid-day.
        val day = m.matchDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (day != null && day.isBefore(now.atZone(zone).toLocalDate())) return State.NOT_REPORTED
        val kickoff = kickoffInstant(m.scheduledKickoff) ?: return State.SCHEDULED
        return when {
            now.isBefore(kickoff) -> State.SCHEDULED
            now.isBefore(kickoff.plus(AWAITING_SCORE_AFTER)) -> State.IN_PROGRESS
            else -> State.AWAITING
        }
    }

    /** "2–1", "1–1 (4–3 pens)", or null when there is no score pair. */
    fun scoreLine(m: TournamentMatch): String? {
        val h = m.homeScore ?: return null
        val a = m.awayScore ?: return null
        val pens = if (m.homePenaltyScore != null && m.awayPenaltyScore != null) {
            " (${m.homePenaltyScore}–${m.awayPenaltyScore} pens)"
        } else ""
        return "$h–$a$pens"
    }

    /**
     * The stage line under a card: "Showcase · Group 17", "Round of 16".
     * Falls back to the stored group / round when an older API sends no stage.
     */
    fun stageLine(m: TournamentMatch): String? {
        val stage = m.stageLabel?.takeIf { it.isNotBlank() }
            ?: m.tournamentRound?.takeIf { it.isNotBlank() }?.let(::humanize)
        val group = m.stageGroup?.takeIf { it.isNotBlank() }
            ?: m.tournamentGroup?.takeIf { it.isNotBlank() && m.stageLabel == null }
        return listOfNotNull(stage, group).distinct().joinToString(" · ").ifBlank { null }
    }

    /** `round_of_16` → "Round of 16" (backend: key humanized). */
    fun humanize(key: String): String =
        key.trim().split('_').filter { it.isNotEmpty() }.mapIndexed { i, w ->
            if (i == 0) w.replaceFirstChar { it.uppercase() } else if (w in SMALL_WORDS) w else w.replaceFirstChar { it.uppercase() }
        }.joinToString(" ")

    private val SMALL_WORDS = setOf("of", "and", "the", "a", "an", "in", "on")
}
