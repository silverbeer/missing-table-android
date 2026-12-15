package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.ConferenceLine
import com.missingtable.scorer.data.api.FormEntry
import com.missingtable.scorer.data.api.Matchup
import com.missingtable.scorer.data.api.MatchupSide
import com.missingtable.scorer.data.api.TournamentMotd
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale

/**
 * Tournament Match of the Day on the Fest screen (SB-1950), the android half
 * of the web's tournamentMotd.js + festMotd.js (SB-1750, SB-1927, SB-1929,
 * SB-1943).
 *
 * A pick is one per (tournament, day, age group, stage). The banner follows
 * what is being viewed — the day, the age group, the Stage filter — and never
 * shows another day's, age group's or stage's pick. No pick is no banner:
 * absent renders as absent.
 */
object FestMotd {

    enum class State { LIVE, FINAL, UPCOMING }

    /** A pick's stage key; '' for a match with no round. */
    fun pickStage(pick: TournamentMotd): String = pick.stage ?: ""

    /** A pick's age group id; picks from before SB-1750 carry only their match's. */
    fun pickAgeGroupId(pick: TournamentMotd): Int? = pick.ageGroupId ?: pick.match.ageGroupId

    /**
     * The picks to show, in API order. [ageGroupId] null is every age group;
     * [stage] null is every stage (one banner per stage picked). No [day] is
     * nothing: the banner never guesses which day it is.
     */
    fun picksForView(
        picks: List<TournamentMotd>,
        day: String?,
        ageGroupId: Int? = null,
        stage: String? = null,
    ): List<TournamentMotd> {
        if (day.isNullOrBlank()) return emptyList()
        return picks.filter { p ->
            (p.matchDate ?: p.match.matchDate).take(10) == day &&
                (ageGroupId == null || pickAgeGroupId(p) == ageGroupId) &&
                (stage == null || pickStage(p) == stage)
        }
    }

    /** The web counts `in_progress` as live too. */
    fun state(status: String?): State = when (status) {
        "live", "in_progress" -> State.LIVE
        "completed", "forfeit" -> State.FINAL
        else -> State.UPCOMING
    }

    /**
     * A real result to show. Asks the status, not just the numbers: an
     * unplayed match is "vs", never 0–0.
     */
    fun hasScore(status: String?, home: Int?, away: Int?): Boolean =
        state(status) != State.UPCOMING && home != null && away != null

    /** Closed-strip copy: says there is a pick without giving the fixture away. */
    fun teaser(state: State): String = when (state) {
        State.LIVE -> "Live — see it"
        State.FINAL -> "See the result"
        State.UPCOMING -> "See the pick"
    }

    /** Reason texts, whether the server sent `{text, kind}` objects or bare strings. */
    fun reasonTexts(reasons: List<JsonElement>?): List<String> =
        reasons.orEmpty().mapNotNull { r ->
            when (r) {
                is JsonPrimitive -> r.contentOrNull
                is JsonObject -> (r["text"] as? JsonPrimitive)?.contentOrNull
                else -> null
            }?.trim()?.takeIf { it.isNotEmpty() }
        }

    /**
     * Drop the "(Pro Player Pathway)" tails and a "<Stage> MOTD: " prefix:
     * the banner's header already names the stage.
     */
    fun tidyCopy(text: String?, stageLabel: String = ""): String {
        var s = (text ?: "").replace(Regex("""\s*\(Pro Player Pathway\)"""), "")
        if (stageLabel.isNotEmpty()) {
            s = s.replace(Regex("^" + Regex.escape(stageLabel) + """\s+MOTD:\s*""", RegexOption.IGNORE_CASE), "")
        }
        return s.replace(Regex("""^MOTD:\s*""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private val POSITION_LINE = Regex(""":\s*\d+(?:st|nd|rd|th) of \d+ in """, RegexOption.IGNORE_CASE)
    private val FORM_LINE = Regex("""'s last \d+ results:""", RegexOption.IGNORE_CASE)

    /**
     * The reasons worth a line: tidied, minus one that only names the slot
     * ("U17 Pro Player Pathway"), and — when the stats panel is drawn — minus
     * table-place and last-N lines it already shows.
     */
    fun bannerReasons(
        reasons: List<JsonElement>?,
        ageGroup: String = "",
        stageLabel: String = "",
        tapeShown: Boolean = false,
    ): List<String> {
        val slot = "$ageGroup $stageLabel".trim().lowercase()
        val stage = stageLabel.lowercase()
        return reasonTexts(reasons)
            .map { tidyCopy(it, stageLabel) }
            .filter { it.isNotEmpty() }
            .filter { it.lowercase() != slot && it.lowercase() != stage }
            .filter { !tapeShown || !(POSITION_LINE.containsMatchIn(it) || FORM_LINE.containsMatchIn(it)) }
    }

    // ── The stats panel (web SB-1943) ───────────────────────────────────────

    /** One team in the panel. Absent is null, never 0; no form is empty. */
    data class TapeSide(
        val conference: String?,
        val position: Int?,
        val tableSize: Int?,
        val record: String?,
        val ppg: String?,
        /** Newest first, as the API sends it. */
        val form: List<FormEntry>,
    )

    data class Tape(val home: TapeSide, val away: TapeSide)

    /** "Homegrown Southeast (Pro Player Pathway)" → "Southeast". */
    fun shortConference(name: String?): String? =
        (name ?: "")
            .replace(Regex("""\s*\([^)]*\)\s*$"""), "")
            .replace(Regex("""^(Homegrown|Academy)\s+"""), "")
            .trim()
            .takeIf { it.isNotEmpty() }

    /**
     * The table a side is judged in: for a Pro Player Pathway pick the pathway
     * table, else the league table — whichever has results, so a pro
     * academy's empty league row never hides its pathway record.
     */
    private fun conferenceFor(lines: List<ConferenceLine>?, stage: String?): ConferenceLine? {
        val withResults = lines.orEmpty().filter { !it.noResults && (it.kind == "league" || it.kind == "pathway") }
        val order = if (stage == "pro_player_pathway") listOf("pathway", "league") else listOf("league", "pathway")
        return order.firstNotNullOfOrNull { kind -> withResults.firstOrNull { it.kind == kind } }
    }

    fun tapeSide(side: MatchupSide?, stage: String?): TapeSide {
        val dossier = side?.dossier?.takeIf { it.error == null }
        val conf = conferenceFor(dossier?.conferences, stage)
        val record = if (conf?.wins != null && conf.draws != null && conf.losses != null) {
            "${conf.wins}-${conf.draws}-${conf.losses}"
        } else null
        return TapeSide(
            conference = conf?.let { shortConference(it.division.name) },
            position = conf?.position,
            tableSize = conf?.tableSize,
            record = record,
            ppg = conf?.ppg?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f", it) },
            form = dossier?.form.orEmpty().filter { it.result in setOf("W", "D", "L") }.take(5),
        )
    }

    /** Both sides, or null when neither has anything to draw. */
    fun tape(matchup: Matchup?, stage: String?): Tape? {
        if (matchup == null) return null
        val home = tapeSide(matchup.home, stage)
        val away = tapeSide(matchup.away, stage)
        fun TapeSide.empty() = conference == null && form.isEmpty()
        return if (home.empty() && away.empty()) null else Tape(home, away)
    }

    /**
     * Why the pair stands out, from the tables alone. Null when either place
     * is unknown or outside the top three — never a guess.
     */
    fun tapeHeadline(tape: Tape?): String? {
        val a = tape?.home?.position ?: return null
        val b = tape.away.position ?: return null
        return when {
            a == 1 && b == 1 -> "Both lead their conference"
            a <= 3 && b <= 3 -> "Both top 3 in their conference"
            else -> null
        }
    }

    /**
     * The cross-conference leaders link (web SB-1933): the pick's age group
     * on the teams' own league when they agree, else Homegrown — the league
     * the boards are built for. Null when the age has no board, so the link
     * never opens on a chip that isn't there.
     */
    fun rankingPreset(pick: TournamentMotd): Rankings.Preset? {
        val age = (pick.ageGroup ?: pick.match.ageGroupName)?.trim()
        if (age.isNullOrEmpty() || age !in Rankings.AGE_GROUPS) return null
        val home = pick.match.homeTeamLeagueName?.takeIf { it.isNotBlank() }
        val away = pick.match.awayTeamLeagueName?.takeIf { it.isNotBlank() }
        val league = when {
            home != null && away != null -> if (home == away) home else Rankings.LEAGUE
            else -> home ?: away ?: Rankings.LEAGUE
        }
        return Rankings.Preset(age, league.takeIf { it in Rankings.LEAGUES } ?: Rankings.LEAGUE)
    }

    /** "9th of 20 · Northeast"; "9th · Northeast" with no table size. */
    fun rankLine(side: TapeSide): String? {
        val pos = side.position ?: return null
        val of = side.tableSize?.let { " of $it" } ?: ""
        val conf = side.conference?.let { " · $it" } ?: ""
        return "${Scouting.ordinal(pos)}$of$conf"
    }

    /** "4-1-2 · 1.86 pts/match"; either half may be missing. */
    fun statsLine(side: TapeSide): String? =
        listOfNotNull(side.record, side.ppg?.let { "$it pts/match" })
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }
}
