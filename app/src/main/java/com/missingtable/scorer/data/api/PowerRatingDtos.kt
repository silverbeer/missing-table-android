package com.missingtable.scorer.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The MT Power Rating (SB-1903). Backend: mt_tools/power_rating_read.py
// PowerRatingResult and PowerRatingTeamResult, served by GET /api/rankings and
// /api/rankings/teams/{id}. Absent stays null: never read as 0.

@Serializable
data class PowerRatingResult(
    val league: String? = null,
    @SerialName("age_group") val ageGroup: String? = null,
    val season: String? = null,
    val listing: String? = null,
    /** "national" or "conference": the view served, which may not be the one asked for. */
    val view: String? = null,
    val conferences: List<String> = emptyList(),
    val run: PowerRatingRun? = null,
    /** The run a week earlier that movement is measured from; null when there was none. */
    @SerialName("movement_since") val movementSince: PowerRatingRun? = null,
    val publication: PowerRatingPublication? = null,
    val coverage: PowerRatingCoverage? = null,
    val tiers: List<PowerRatingTier> = emptyList(),
    val teams: List<PowerRatingRow>? = null,
    val unranked: List<PowerRatingUnranked>? = null,
    /** Set when there is no run yet, or no list for this age group. */
    val reason: String? = null,
)

@Serializable
data class PowerRatingRun(@SerialName("computed_at") val computedAt: String? = null)

@Serializable
data class PowerRatingPublication(
    val national: Boolean = false,
    /** Why there is no national list. */
    val reason: String? = null,
)

@Serializable
data class PowerRatingCoverage(
    @SerialName("min_matches") val minMatches: Int? = null,
    val note: String? = null,
)

@Serializable
data class PowerRatingTier(val key: String, val label: String, val min: Int)

@Serializable
data class PowerRatingRow(
    /** National place; null in the conference view and for a team not comparable nationally. */
    val rank: Int? = null,
    @SerialName("team_id") val teamId: Int,
    val team: String = "",
    @SerialName("club_logo_url") val clubLogoUrl: String? = null,
    val rating: Int = 0,
    @SerialName("rank_change_7d") val rankChange: Int? = null,
    @SerialName("rating_change_7d") val ratingChange: Int? = null,
    val w: Int = 0,
    val d: Int = 0,
    val l: Int = 0,
    val mp: Int = 0,
    val conference: String? = null,
    /** The division of a team with no League match yet (SB-2148). Never a place. */
    @SerialName("registered_division") val registeredDivision: String? = null,
    @SerialName("conference_rank") val conferenceRank: Int? = null,
    val tier: String? = null,
    val badges: List<String> = emptyList(),
    @SerialName("comparable_nationally") val comparableNationally: Boolean = true,
)

@Serializable
data class PowerRatingUnranked(
    @SerialName("team_id") val teamId: Int,
    val team: String = "",
    @SerialName("club_logo_url") val clubLogoUrl: String? = null,
    val conference: String? = null,
    @SerialName("registered_division") val registeredDivision: String? = null,
    val mp: Int = 0,
    val needed: Int? = null,
)

/** One team in the latest run: why its rating is what it is. */
@Serializable
data class PowerRatingTeam(
    val team: String? = null,
    @SerialName("club_logo_url") val clubLogoUrl: String? = null,
    /** "homegrown" or "pro_academy": the list its places are in. */
    val listing: String? = null,
    /** False with a [reason] when the team has no rated match. */
    @SerialName("in_run") val inRun: Boolean = false,
    val rating: Int? = null,
    val rank: Int? = null,
    val conference: String? = null,
    @SerialName("registered_division") val registeredDivision: String? = null,
    @SerialName("conference_rank") val conferenceRank: Int? = null,
    val badges: List<String> = emptyList(),
    /** Matches still needed for a place; null once ranked. */
    val needed: Int? = null,
    val mp: Int? = null,
    val w: Int? = null,
    val d: Int? = null,
    val l: Int? = null,
    val sos: PowerRatingSchedule? = null,
    @SerialName("biggest_movers") val biggestMovers: List<PowerRatingMove>? = null,
    /** Every rated match, oldest first. */
    val deltas: List<PowerRatingMove>? = null,
    @SerialName("start_rating") val startRating: Int? = null,
    /** Matches that moved nothing; null when they could not be read. */
    val unrated: List<PowerRatingUnrated>? = null,
    /** One point per week, oldest first. */
    val history: List<PowerRatingPoint>? = null,
    val reason: String? = null,
)

@Serializable
data class PowerRatingSchedule(
    val rating: Int? = null,
    val rank: Int? = null,
    val of: Int? = null,
    /** "national" or "conference". */
    val scope: String? = null,
)

@Serializable
data class PowerRatingMove(
    @SerialName("match_id") val matchId: Int,
    @SerialName("match_date") val matchDate: String? = null,
    val opponent: String = "",
    val result: String = "",
    @SerialName("goals_for") val goalsFor: Int? = null,
    @SerialName("goals_against") val goalsAgainst: Int? = null,
    @SerialName("penalties_for") val penaltiesFor: Int? = null,
    @SerialName("penalties_against") val penaltiesAgainst: Int? = null,
    /** Share of the points the team was expected to take; a draw counts half. */
    val expected: Double? = null,
    val delta: Double = 0.0,
    val competition: String? = null,
    @SerialName("rating_after") val ratingAfter: Int? = null,
    @SerialName("opponent_rating") val opponentRating: Int? = null,
    /** One of the team's first rated matches, worth double. */
    val doubled: Boolean = false,
)

@Serializable
data class PowerRatingUnrated(
    @SerialName("match_id") val matchId: Int,
    @SerialName("match_date") val matchDate: String? = null,
    val opponent: String = "",
    val result: String? = null,
    @SerialName("goals_for") val goalsFor: Int? = null,
    @SerialName("goals_against") val goalsAgainst: Int? = null,
    @SerialName("penalties_for") val penaltiesFor: Int? = null,
    @SerialName("penalties_against") val penaltiesAgainst: Int? = null,
    val competition: String? = null,
    @SerialName("reason_text") val reasonText: String? = null,
)

@Serializable
data class PowerRatingPoint(
    @SerialName("run_id") val runId: Int,
    @SerialName("computed_at") val computedAt: String? = null,
    val rating: Int,
)
