package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.MatchSummary
import com.missingtable.scorer.data.api.TournamentMotd
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Instagram share cards (SB-2009): the web's cards, drawn by the server
 * (SB-2008) and shared from here as a PNG. Which cards a match gets follows
 * the web's share modal (IgShareModal.vue `availableTemplates`), less the
 * ones that need something picked by hand (a photo, a MOTW blurb).
 */
object ShareCards {

    enum class Shape { SQUARE, PORTRAIT, STORY }

    data class Template(
        val value: String,
        val label: String,
        val shape: Shape,
        /** About one team rather than the match: asks which side. */
        val teamCard: Boolean = false,
    )

    val FEST = Template("fest", "Fest Story", Shape.STORY)
    val FEST_POST = Template("fest-post", "Fest Post", Shape.SQUARE)
    val FEST_SCHEDULE = Template("fest-schedule", "Schedule Post", Shape.PORTRAIT, teamCard = true)
    val FEST_SCHEDULE_STORY = Template("fest-schedule-story", "Schedule Story", Shape.STORY, teamCard = true)
    val FEST_MOTD = Template("fest-motd", "Match of the Day", Shape.STORY)
    val STADIUM = Template("stadium", "Stadium", Shape.SQUARE)
    val TOURNAMENT_ROUND = Template("tournament-round", "Tournament Round", Shape.SQUARE)
    val TEAM_PATH = Template("team-path", "Team's Path", Shape.PORTRAIT, teamCard = true)
    val TEAM_PATH_STORY = Template("team-path-story", "Path Story", Shape.STORY, teamCard = true)

    private val FEST_NAME = Regex("mls next fest", RegexOption.IGNORE_CASE)

    /** An MLS NEXT Fest match: the web's own test (festCard.js). */
    fun isFest(m: MatchSummary): Boolean = FEST_NAME.containsMatchIn(m.tournamentName.orEmpty())

    /** This match is the day's Match of the Day pick. */
    fun isMotdPick(picks: List<TournamentMotd>, matchId: Int): Boolean = picks.any { it.match.id == matchId }

    /**
     * The cards offered, in the web's order. A Fest match gets only the Fest
     * family; the Match of the Day card only for the pick. Elsewhere the
     * Stadium card, plus the round cards for a knockout round.
     */
    fun offered(m: MatchSummary, motdPick: Boolean = false): List<Template> =
        if (isFest(m)) {
            listOfNotNull(FEST, FEST_POST, FEST_SCHEDULE, FEST_SCHEDULE_STORY, FEST_MOTD.takeIf { motdPick })
        } else {
            val round = !m.tournamentRound.isNullOrBlank()
            listOfNotNull(
                TOURNAMENT_ROUND.takeIf { round },
                TEAM_PATH.takeIf { round },
                TEAM_PATH_STORY.takeIf { round },
                STADIUM,
            )
        }

    const val PREVIEW = "preview"
    const val RESULT = "result"

    /**
     * The Fest Story card shows the matchup (preview) or the score (result).
     * As on the web, the choice is offered once the match is completed.
     */
    fun canPickMode(m: MatchSummary): Boolean = m.matchStatus == "completed"

    /** The mode the sheet opens on: the result once completed, else the preview. */
    fun initialMode(m: MatchSummary): String = if (canPickMode(m)) RESULT else PREVIEW

    /** The card the sheet opens on: the pick's own, else the first offered. */
    fun initial(offered: List<Template>): Template = offered.firstOrNull { it == FEST_MOTD } ?: offered.first()

    /** The server's `detail` from an error body, when it sent one as a string. */
    fun reason(errorBody: String?): String? = runCatching {
        val detail = Json.parseToJsonElement(errorBody ?: return null).jsonObject["detail"]
        (detail as? JsonPrimitive)?.takeIf { it.isString }?.content
    }.getOrNull()

    /**
     * What to tell the user when the card can't be had. [reason] is the
     * server's 422 detail, the page's own words for why.
     */
    fun failure(code: Int?, reason: String?): String = when {
        code == 422 && reason == "team-card" -> "No matches found for this team yet."
        code == 422 && reason == "template-unavailable" -> "This card isn't offered for this match."
        code == 422 -> "This card can't be drawn for this match."
        code == 404 -> "This match is gone."
        code == 504 -> "The card took too long to draw. Try again."
        code == 503 -> "Share cards are unavailable right now. Try again in a minute."
        code == 401 || code == 403 -> "Sign in again to share cards."
        else -> "Couldn't load the card. Check your connection and try again."
    }

    /** "mt-501-fest-post-away.png" */
    fun fileName(matchId: Int, template: Template, side: String): String =
        "mt-$matchId-${template.value}" + (if (template.teamCard) "-$side" else "") + ".png"
}
