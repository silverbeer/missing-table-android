package com.missingtable.scorer.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class RefreshRequest(@SerialName("refresh_token") val refreshToken: String)

@Serializable
data class AuthResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_at") val expiresAt: Long? = null,
)

@Serializable
data class MeResponse(val user: MeUser? = null)

@Serializable
data class MeUser(
    val id: String? = null,
    val email: String? = null,
    val profile: MeProfile? = null,
)

@Serializable
data class MeProfile(
    val username: String? = null,
    // Backend roles: admin, club_manager, team-manager (legacy team_manager),
    // team-player, team-fan, club_fan.
    val role: String? = null,
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("club_id") val clubId: Int? = null,
    @SerialName("display_name") val displayName: String? = null,
    /** Remembered filters per view, shared with web and iOS (SB-1717); absent for most accounts. */
    @SerialName("filter_memory") val filterMemory: JsonObject? = null,
)

@Serializable
data class MatchSummary(
    val id: Int,
    @SerialName("match_date") val matchDate: String,
    @SerialName("scheduled_kickoff") val scheduledKickoff: String? = null,
    @SerialName("home_team_id") val homeTeamId: Int,
    @SerialName("away_team_id") val awayTeamId: Int,
    @SerialName("home_team_name") val homeTeamName: String = "Home",
    @SerialName("away_team_name") val awayTeamName: String = "Away",
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("season_id") val seasonId: Int? = null,
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    @SerialName("age_group_name") val ageGroupName: String? = null,
    // A side that played up/down fielded its own age group; null = same as
    // the match (SB-1444). The age chip matches on any of the three (SB-1446).
    @SerialName("home_age_group_id") val homeAgeGroupId: Int? = null,
    @SerialName("away_age_group_id") val awayAgeGroupId: Int? = null,
    @SerialName("match_type_name") val matchTypeName: String? = null,
    // The competition filter keys on the id, not the name: the name is what a
    // chip says, the id is what it selects (SB-1107).
    @SerialName("match_type_id") val matchTypeId: Int? = null,
    // Shown on the row so a League fixture's competition is visible when
    // several leagues/divisions are in the same list (SB-681).
    @SerialName("home_team_club") val homeTeamClub: TeamClub? = null,
    @SerialName("away_team_club") val awayTeamClub: TeamClub? = null,
    @SerialName("league_name") val leagueName: String? = null,
    @SerialName("division_name") val divisionName: String? = null,
    // The conference filter keys on the id: two conferences can share a name
    // across competitions (Florida under League and under Flex), so the name
    // does not identify one (SB-1110).
    @SerialName("division_id") val divisionId: Int? = null,
    // May this viewer score or edit this match (SB-1454)? The server decides:
    // a club manager manages only their club's matches, a fan none. Absent
    // (older backend) means no.
    @SerialName("can_manage") val canManage: Boolean = false,
    @SerialName("match_status") val matchStatus: String? = null,
    // Set for a tournament match: its preview leads with Scouting (SB-1897).
    @SerialName("tournament_id") val tournamentId: Int? = null,
    // Which share cards are offered (SB-2009): the Fest family for the Fest,
    // the round cards for a knockout round.
    @SerialName("tournament_name") val tournamentName: String? = null,
    @SerialName("tournament_round") val tournamentRound: String? = null,
    // Each team's own league; the MOTD ranking link picks its board from them (SB-2003).
    @SerialName("home_team_league_name") val homeTeamLeagueName: String? = null,
    @SerialName("away_team_league_name") val awayTeamLeagueName: String? = null,
)

/** Club branding carried on a match row (SB-651). */
@Serializable
data class TeamClub(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("primary_color") val primaryColor: String? = null,
    @SerialName("secondary_color") val secondaryColor: String? = null,
)

@Serializable
data class MatchEvent(
    val id: Int,
    @SerialName("match_id") val matchId: Int,
    @SerialName("event_type") val eventType: String,
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_out_id") val playerOutId: Int? = null,
    // Where the player moved to, on position_change events (SB-1352).
    val position: String? = null,
    @SerialName("assist_player_id") val assistPlayerId: Int? = null,
    @SerialName("assist_player_name") val assistPlayerName: String? = null,
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    val message: String = "",
    // Author of a chat message (SB-1294); set on every event, used for chat rows.
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_by_username") val createdByUsername: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    // A penalty shootout kick (SB-2128, backend SB-2127): true scored, false
    // missed. Null on every other event type.
    @SerialName("penalty_scored") val penaltyScored: Boolean? = null,
)

@Serializable
data class LiveMatchState(
    @SerialName("match_id") val matchId: Int? = null,
    @SerialName("match_status") val matchStatus: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("kickoff_time") val kickoffTime: String? = null,
    @SerialName("halftime_start") val halftimeStart: String? = null,
    @SerialName("second_half_start") val secondHalfStart: String? = null,
    @SerialName("match_end_time") val matchEndTime: String? = null,
    @SerialName("half_duration") val halfDuration: Int = 45,
    @SerialName("home_team_id") val homeTeamId: Int? = null,
    @SerialName("home_team_name") val homeTeamName: String = "Home",
    @SerialName("away_team_id") val awayTeamId: Int? = null,
    @SerialName("away_team_name") val awayTeamName: String = "Away",
    // Drives the default half length offered at kickoff (SB-645).
    @SerialName("age_group_name") val ageGroupName: String? = null,
    // Club crests on the scoreboard (SB-651). The endpoint already returned
    // these; the DTO simply never parsed them.
    @SerialName("home_team_logo") val homeTeamLogo: String? = null,
    @SerialName("away_team_logo") val awayTeamLogo: String? = null,
    @SerialName("recent_events") val recentEvents: List<MatchEvent> = emptyList(),
    // Every substitution and position change, oldest first (SB-1369/1370):
    // recentEvents is the last 50 including chat, so early subs fall out of it.
    // Null when the backend predates it or couldn't read them.
    @SerialName("pitch_events") val pitchEvents: List<MatchEvent>? = null,
    // Live Instagram Stories switch (SB-2022, backend SB-2021). Null on an
    // older backend: treat that as not available.
    @SerialName("instagram_stories") val instagramStories: InstagramStoriesState? = null,
    // The final-score post's preview (SB-2119, backend SB-2038). Null on an
    // older backend: treat that as not available.
    @SerialName("instagram_final") val instagramFinal: InstagramFinalState? = null,
    // Penalty shootout (SB-2128, backend SB-2127). The result lives in the
    // penalty score pair; the kicks are every penalty_kick event, oldest first.
    @SerialName("home_penalty_score") val homePenaltyScore: Int? = null,
    @SerialName("away_penalty_score") val awayPenaltyScore: Int? = null,
    @SerialName("shootout_start") val shootoutStart: String? = null,
    // Kicks each before sudden death: best of 3 at U15, 5 at U16 at Fest.
    @SerialName("shootout_best_of") val shootoutBestOf: Int? = null,
    // Whether a level match here may go to pens (Flex, a shootout tournament,
    // a knockout). Decided by the server; false on an older backend.
    @SerialName("shootout_eligible") val shootoutEligible: Boolean = false,
    @SerialName("shootout_kicks") val shootoutKicks: List<MatchEvent> = emptyList(),
)

/**
 * The final-score Instagram post on the live screen (SB-2038). [available]
 * only for the account allowed to post; [posted] once it went out.
 */
@Serializable
data class InstagramFinalState(
    val available: Boolean = false,
    val posted: Boolean = false,
)

/**
 * What the final-score post would say (GET .../live/instagram-final). [caption]
 * is without tags; [hashtags] the server's suggestion, edited before posting;
 * [mentions] only while they are switched on. [templates] is the order the
 * card is tried in, so the preview draws the card that will post.
 */
@Serializable
data class InstagramFinalDraft(
    @SerialName("match_id") val matchId: Int? = null,
    val caption: String? = null,
    val hashtags: List<String> = emptyList(),
    val mentions: List<String> = emptyList(),
    @SerialName("mentions_enabled") val mentionsEnabled: Boolean = false,
    @SerialName("max_hashtags") val maxHashtags: Int = 30,
    val templates: List<String> = emptyList(),
    val posted: Boolean = false,
)

@Serializable
data class InstagramFinalRequest(val hashtags: List<String>)

@Serializable
data class InstagramFinalResult(
    val posted: Boolean = false,
    @SerialName("media_id") val mediaId: String? = null,
)

/**
 * Per-match Live Instagram Stories switch (SB-2021). [available] is true only
 * for the account allowed to post; every match starts with [enabled] false.
 */
@Serializable
data class InstagramStoriesState(
    val available: Boolean = false,
    val enabled: Boolean = false,
)

@Serializable
data class InstagramStoriesRequest(val enabled: Boolean)

/**
 * Whether this viewer may post a club's or team's Fest day to Instagram
 * Stories, and what would post (SB-2023, backend SB-2019).
 */
@Serializable
data class InstagramDayInfo(
    val available: Boolean = false,
    val stories: List<InstagramDayStory> = emptyList(),
    @SerialName("last_posted_at") val lastPostedAt: String? = null,
    // The match and side the server draws the cards from (SB-2026), so a
    // preview is the Story that posts. Null on a backend that predates it.
    val anchor: InstagramDayAnchor? = null,
    // Who the Stories are for, e.g. "IFA U19 · HG" or "IFA · Sat Dec 5"
    // (SB-2031). Null on a backend that predates it.
    val subject: String? = null,
)

@Serializable
data class InstagramDayAnchor(
    @SerialName("match_id") val matchId: Int,
    val side: String = "home",
)

@Serializable
data class InstagramDayStory(
    val template: String = "",
    val label: String = "",
)

/** Exactly one of a club's day (club + date) or a team (team + age group). */
@Serializable
data class InstagramDayRequest(
    @SerialName("club_id") val clubId: Int? = null,
    val date: String? = null,
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    // Which of the GET's stories[].template to post (SB-2031); null posts all.
    val templates: List<String>? = null,
)

@Serializable
data class InstagramDayResult(
    val posted: List<InstagramDayPosted> = emptyList(),
    val incomplete: Boolean = false,
)

@Serializable
data class InstagramDayPosted(
    val template: String = "",
    @SerialName("media_id") val mediaId: String? = null,
)

/**
 * The Match of the Day Story (SB-2083, backend SB-2082). [postedAt] null:
 * never posted; any other value, even blank, means it has posted.
 */
@Serializable
data class InstagramMotdInfo(
    val available: Boolean = false,
    @SerialName("posted_at") val postedAt: String? = null,
)

@Serializable
data class InstagramMotdResult(
    @SerialName("media_id") val mediaId: String? = null,
    @SerialName("posted_at") val postedAt: String? = null,
)

/** A Fest match's Story card in one mode, preview or result (SB-2100, backend SB-2099). */
@Serializable
data class InstagramMatchStoryRequest(val mode: String)

/**
 * A Fest conference's day as a Story (SB-2104, backend SB-2102): one age
 * group, stage and conference on one day, as the schedule or the results.
 */
@Serializable
data class InstagramConferenceDayInfo(
    val available: Boolean = false,
    val subject: String? = null,
    @SerialName("last_posted_at") val lastPostedAt: String? = null,
    val anchor: InstagramDayAnchor? = null,
)

@Serializable
data class InstagramConferenceDayRequest(
    @SerialName("age_group_id") val ageGroupId: Int,
    val stage: String,
    @SerialName("conference_id") val conferenceId: Int,
    val date: String,
    /** "schedule" or "results". */
    val mode: String,
)

/**
 * A conference's cross-conference table as a Story (SB-2104, backend
 * SB-2103). [template] is the card that posts: one age group, or all ages.
 */
@Serializable
data class InstagramConferenceTableInfo(
    val available: Boolean = false,
    val subject: String? = null,
    val template: String? = null,
    @SerialName("last_posted_at") val lastPostedAt: String? = null,
    val anchor: InstagramDayAnchor? = null,
)

@Serializable
data class InstagramConferenceTableRequest(
    @SerialName("conference_id") val conferenceId: Int,
    /** Null: every age group. */
    @SerialName("age_group_id") val ageGroupId: Int? = null,
)

/** A bracket's Story (SB-2089, backend SB-2088). */
@Serializable
data class InstagramBracketInfo(
    val available: Boolean = false,
    /** "U16 · GA Cup Qualifier Bracket C" */
    val subject: String? = null,
    @SerialName("last_posted_at") val lastPostedAt: String? = null,
    /** A bracket match the card is drawn from; any one draws the same card. */
    val anchor: InstagramDayAnchor? = null,
)

/** Which bracket: the GET's query, the POST's body. */
@Serializable
data class InstagramBracketRequest(
    @SerialName("age_group_id") val ageGroupId: Int,
    val group: String,
)

@Serializable
data class RosterResponse(
    val roster: List<RosterPlayer> = emptyList(),
)

@Serializable
data class RosterPlayer(
    val id: Int,
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    // Ordered player position codes; first = primary (SB-284 taxonomy). The
    // backend roster endpoint returns players.positions (text[]).
    val positions: List<String> = emptyList(),
) {
    val label: String
        get() = displayName ?: listOfNotNull(firstName, lastName).joinToString(" ").ifBlank { "#$jerseyNumber" }

    /** Name without the jersey-number fallback; null when only a number is known. */
    val nameOnly: String?
        get() = (displayName ?: listOfNotNull(firstName, lastName).joinToString(" ")).ifBlank { null }
}

@Serializable
data class GoalRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("assist_player_id") val assistPlayerId: Int? = null,
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

/** Live chat message (SB-1294). Server caps the text at 500 characters. */
@Serializable
data class MessageRequest(
    val message: String,
    @SerialName("client_event_id") val clientEventId: String,
) {
    companion object {
        const val MAX_LENGTH = 500
    }
}

@Serializable
data class CardRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("card_type") val cardType: String,
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

@Serializable
data class SubstitutionRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_in_id") val playerInId: Int,
    @SerialName("player_out_id") val playerOutId: Int,
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

/** A player moving position mid-match (SB-1352): [playerId] now plays [position]. */
@Serializable
data class PositionChangeRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_id") val playerId: Int,
    val position: String,
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

@Serializable
data class BulkRosterPlayer(@SerialName("jersey_number") val jerseyNumber: Int)

@Serializable
data class BulkRosterRequest(
    @SerialName("season_id") val seasonId: Int,
    val players: List<BulkRosterPlayer>,
    // Jersey numbers are unique per (team, season, age group): without it the
    // backend's duplicate check looks at the wrong squad (SB-1504).
    @SerialName("age_group_id") val ageGroupId: Int? = null,
)

@Serializable
data class BulkRosterResponse(
    val created: List<RosterPlayer> = emptyList(),
)

@Serializable
data class LineupPosition(
    @SerialName("player_id") val playerId: Int,
    val position: String,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
    @SerialName("display_name") val displayName: String? = null,
)

@Serializable
data class LineupSaveRequest(
    @SerialName("formation_name") val formationName: String,
    val positions: List<LineupPosition>,
)

@Serializable
data class LineupResponse(
    @SerialName("match_id") val matchId: Int? = null,
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("formation_name") val formationName: String = "",
    val positions: List<LineupPosition> = emptyList(),
)

/**
 * Who was sent off in a team's previous match at this age group (SB-2117,
 * backend SB-2116). The lineup screen asks the scorer about each: whether a
 * red costs the next match depends on the competition, so MT doesn't decide.
 * An empty [players] is the normal case.
 */
@Serializable
data class SuspensionRisk(
    @SerialName("previous_match") val previousMatch: SuspensionPreviousMatch? = null,
    val players: List<SuspensionRiskPlayer> = emptyList(),
)

@Serializable
data class SuspensionPreviousMatch(
    val id: Int,
    @SerialName("match_date") val matchDate: String? = null,
    val opponent: String? = null,
    @SerialName("opponent_id") val opponentId: Int? = null,
)

@Serializable
data class SuspensionRiskPlayer(
    @SerialName("player_id") val playerId: Int,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
)

@Serializable
data class TableResponse(
    val standings: List<StandingRow> = emptyList(),
    val coverage: TableCoverage? = null,
)

/** What the table counted (SB-1043, SB-1027) — drives its captions. */
@Serializable
data class TableCoverage(
    // Null means every competition.
    val competitions: List<String> = emptyList(),
    val fixtures: Int = 0,
    @SerialName("counted_by_competition") val countedByCompetition: Map<String, Int> = emptyMap(),
    @SerialName("matches_vs_outside_table") val matchesVsOutsideTable: Int = 0,
    @SerialName("teams_outside_table") val teamsOutsideTable: Int = 0,
    @SerialName("shootout_points") val shootoutPoints: List<String> = emptyList(),
)

@Serializable
data class StandingRow(
    val team: String = "",
    @SerialName("team_id") val teamId: Int? = null,
    val played: Int = 0,
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    @SerialName("goals_for") val goalsFor: Int = 0,
    @SerialName("goals_against") val goalsAgainst: Int = 0,
    @SerialName("goal_difference") val goalDifference: Int = 0,
    val points: Int = 0,
    // Last-5 results, e.g. ["W","D","L","W","W"]
    val form: List<String> = emptyList(),
    @SerialName("position_change") val positionChange: Int = 0,
    // Per-match stats (SB-1623): MLS NEXT ranks by points per match. Null
    // when played == 0, and absent on older backends.
    @SerialName("points_per_match") val pointsPerMatch: Double? = null,
    @SerialName("gd_per_match") val gdPerMatch: Double? = null,
    @SerialName("gf_per_match") val gfPerMatch: Double? = null,
    @SerialName("ga_per_match") val gaPerMatch: Double? = null,
    // The club's crest, shown beside the team name (SB-1651).
    @SerialName("logo_url") val logoUrl: String? = null,
)

@Serializable
data class LeaderboardEntry(
    val rank: Int = 0,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
    @SerialName("first_name") val firstName: String? = null,
    @SerialName("last_name") val lastName: String? = null,
    @SerialName("team_name") val teamName: String? = null,
    val goals: Int = 0,
    @SerialName("games_played") val gamesPlayed: Int = 0,
    @SerialName("goals_per_game") val goalsPerGame: Double = 0.0,
) {
    val playerLabel: String
        get() = listOfNotNull(firstName, lastName).joinToString(" ")
            .ifBlank { jerseyNumber?.let { "#$it" } ?: "Unknown" }
}

@Serializable
data class SeasonDto(
    val id: Int,
    val name: String? = null,
    // Authoritative current-season flag (admin-set, exactly one true).
    @SerialName("is_current") val isCurrent: Boolean = false,
    @SerialName("start_date") val startDate: String? = null,
    // Where the Matches tab lands when a past season is picked (SB-1680).
    @SerialName("end_date") val endDate: String? = null,
)

@Serializable
data class LeagueDto(
    val id: Int,
    val name: String = "",
    @SerialName("parent_league_id") val parentLeagueId: Int? = null,
    @SerialName("match_type_id") val matchTypeId: Int? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("display_order") val displayOrder: Int? = null,
)

@Serializable
data class DivisionDto(
    val id: Int,
    val name: String = "",
    @SerialName("league_id") val leagueId: Int? = null,
)

/**
 * A competition (SB-1107). `/api/match-types` returns these in
 * `display_order` — League before Flex, not alphabetically — and flags the
 * ones that qualify for MLS NEXT Cup, which is what the combined
 * "League + Flex" chip is built from.
 */
@Serializable
data class MatchTypeDto(
    val id: Int,
    val name: String = "",
    @SerialName("display_order") val displayOrder: Int? = null,
    @SerialName("counts_for_qualification") val countsForQualification: Boolean = false,
    // `/api/match-types/available` only (SB-1596). Null means an API that
    // predates the column: offer the competition rather than hide it.
    @SerialName("has_standings") val hasStandings: Boolean? = null,
    // Matches filed to the division's own conferences: how the API says
    // which competition a division opens on (League for Homegrown).
    @SerialName("in_division") val inDivision: Int = 0,
)

/**
 * Match of the Week (SB-1108). `motw` is null for a week nobody picked,
 * which is the ordinary state of the feature — the endpoint answers 200 with
 * a null rather than 404 precisely so this is not an error path.
 *
 * Per-slot picks (SB-1641) add `picks` — every slot's pick for the week — and
 * the slot fields on each pick. A server predating them sends neither, so all
 * of it defaults rather than failing the decode.
 */
@Serializable
data class MotwResponse(
    @SerialName("week_start") val weekStart: String? = null,
    val motw: Motw? = null,
    val picks: List<Motw> = emptyList(),
)

@Serializable
data class Motw(
    @SerialName("week_start") val weekStart: String? = null,
    /** Which pick in the series this is; the first one is Week 1. */
    @SerialName("pick_number") val pickNumber: Int? = null,
    /** The editorial line, when an admin wrote one. */
    val blurb: String? = null,
    val match: MatchSummary,
    /** `main` or `pathway`; null from a server predating per-slot picks. */
    val pool: String? = null,
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    /** The slot's age group name, e.g. "U16". */
    @SerialName("age_group") val ageGroup: String? = null,
)

// ── Tournament Match of the Day — GET /api/tournaments/{id}/motd (SB-1950) ──
// One pick per (tournament, day, age group, stage); backend dao/motd_dao.py.

@Serializable
data class TournamentMotdResponse(
    val picks: List<TournamentMotd> = emptyList(),
)

@Serializable
data class TournamentMotd(
    @SerialName("match_date") val matchDate: String? = null,
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    /** "U16". */
    @SerialName("age_group") val ageGroup: String? = null,
    /** Stage key (e.g. `ad_cup`); '' for a match with no round. */
    val stage: String? = null,
    /** "AD Cup"; null when the pick's stage is not its match's own. */
    @SerialName("stage_label") val stageLabel: String? = null,
    val blurb: String? = null,
    /** `{text, kind}` objects; kept raw so a bare string never fails the parse. Null = never written. */
    val reasons: List<JsonElement>? = null,
    val match: MatchSummary,
)

// ── Conference vs conference — GET /api/tournaments/{id}/conference-standings (SB-1981, web SB-1971) ──
// Backend: dao/conference_standings.py. Each row is a conference, treated
// like a team, from finished matches between two different conferences.

@Serializable
data class ConferenceStandings(
    val league: String = "",
    /** "Homegrown", "Academy", "Pro Player Pathway". */
    val label: String = "",
    /** Sorted by ppg on the server. */
    val conferences: List<ConferenceStandingRow> = emptyList(),
    val coverage: ConferenceCoverage? = null,
    /** The conference the asked-for team plays for; null without an age group. */
    @SerialName("team_conference_id") val teamConferenceId: Int? = null,
    /**
     * The tournament scores a level match's shootout, winner 2 / loser 1
     * (MLS NEXT Fest, SB-2122): the table shows PKW / PKL (SB-2125).
     */
    @SerialName("shootout_points") val shootoutPoints: Boolean = false,
)

@Serializable
data class ConferenceStandingRow(
    val id: Int,
    val name: String = "",
    val mp: Int = 0,
    val w: Int = 0,
    val d: Int = 0,
    val l: Int = 0,
    val gf: Int = 0,
    val ga: Int = 0,
    val gd: Int = 0,
    val pts: Int = 0,
    /** Shootouts won / lost; each is also counted in [d] (SB-2122). */
    val sw: Int = 0,
    val sl: Int = 0,
    /** Null with no counted match: no rate, not a rate of zero. */
    val ppg: Double? = null,
)

/** The table's denominator: what is counted and why the rest is not. */
@Serializable
data class ConferenceCoverage(
    val counted: Int = 0,
    val total: Int = 0,
    @SerialName("same_conference") val sameConference: Int = 0,
    @SerialName("other_league") val otherLeague: Int = 0,
    val unplaced: Int = 0,
    val qualifier: Int = 0,
    @SerialName("to_play") val toPlay: Int = 0,
)

// ── Post-match editing (SB-281) ─────────────────────────────────────────────
// match_minute is REQUIRED (1..130) on the post-match endpoints, unlike live.

@Serializable
data class PostMatchGoalRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("assist_player_id") val assistPlayerId: Int? = null,
    @SerialName("match_minute") val matchMinute: Int,
    @SerialName("extra_time") val extraTime: Int? = null,
)

@Serializable
data class PostMatchSubRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_in_id") val playerInId: Int,
    @SerialName("player_out_id") val playerOutId: Int,
    @SerialName("match_minute") val matchMinute: Int,
    @SerialName("extra_time") val extraTime: Int? = null,
)

@Serializable
data class PostMatchCardRequest(
    @SerialName("team_id") val teamId: Int,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("card_type") val cardType: String,
    @SerialName("match_minute") val matchMinute: Int,
    @SerialName("extra_time") val extraTime: Int? = null,
)

@Serializable
data class PlayerStatEntry(
    @SerialName("player_id") val playerId: Int,
    val started: Boolean,
    val played: Boolean,
    @SerialName("minutes_played") val minutesPlayed: Int,
    @SerialName("yellow_cards") val yellowCards: Int = 0,
    @SerialName("red_cards") val redCards: Int = 0,
)

@Serializable
data class BatchPlayerStatsUpdate(val players: List<PlayerStatEntry>)

/** PATCH /api/admin/goals/{event_id} — only non-null fields are applied. */
@Serializable
data class GoalEventUpdateRequest(
    @SerialName("match_minute") val matchMinute: Int? = null,
    @SerialName("extra_time") val extraTime: Int? = null,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("player_name") val playerName: String? = null,
    @SerialName("assist_player_id") val assistPlayerId: Int? = null,
)

// ── Tournaments (SB-324, read-only) ─────────────────────────────────────────

@Serializable
data class TournamentSummary(
    val id: Int,
    val name: String = "",
    @SerialName("season_id") val seasonId: Int? = null,
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val location: String? = null,
    val description: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("age_groups") val ageGroups: List<AgeGroupDto> = emptyList(),
    @SerialName("match_count") val matchCount: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
    /** Up to five admin lines, newline-separated; one is shown per launch (SB-1982). */
    val announcement: String? = null,
)

@Serializable
data class TournamentDetail(
    val id: Int,
    val name: String = "",
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    val location: String? = null,
    val description: String? = null,
    @SerialName("age_groups") val ageGroups: List<AgeGroupDto> = emptyList(),
    val matches: List<TournamentMatch> = emptyList(),
)

@Serializable
data class TournamentMatch(
    val id: Int,
    @SerialName("match_date") val matchDate: String? = null,
    @SerialName("scheduled_kickoff") val scheduledKickoff: String? = null,
    @SerialName("match_status") val matchStatus: String? = null,
    @SerialName("home_score") val homeScore: Int? = null,
    @SerialName("away_score") val awayScore: Int? = null,
    @SerialName("home_penalty_score") val homePenaltyScore: Int? = null,
    @SerialName("away_penalty_score") val awayPenaltyScore: Int? = null,
    @SerialName("tournament_group") val tournamentGroup: String? = null,
    @SerialName("tournament_round") val tournamentRound: String? = null,
    @SerialName("tournament_round_order") val tournamentRoundOrder: Int? = null,
    @SerialName("age_group") val ageGroup: AgeGroupDto? = null,
    @SerialName("home_team") val homeTeam: TeamRef? = null,
    @SerialName("away_team") val awayTeam: TeamRef? = null,
    // Club crests, lifted off each team by the backend (`_flatten_clubs`).
    @SerialName("home_team_club") val homeTeamClub: TeamClub? = null,
    @SerialName("away_team_club") val awayTeamClub: TeamClub? = null,
    /** The pitch, from the feed (SB-1874); absent before the migration. */
    val location: String? = null,
    /** The stage the backend files this match under (SB-1873/1875). */
    @SerialName("stage_key") val stageKey: String? = null,
    @SerialName("stage_label") val stageLabel: String? = null,
    /** The group/pool/bracket inside that stage, when there is one. */
    @SerialName("stage_group") val stageGroup: String? = null,
    /**
     * Each side's Fest placement at this match's age group: "Homegrown",
     * "Academy" or null (neither, both, or unknown). Sent on a team's page
     * (`team_id`, SB-2054) and a club day (`club_id`); absent otherwise.
     * Not the `*_team_league_name` of a MatchSummary, which is the team row's
     * own league rather than its side here.
     */
    @SerialName("home_team_league") val homeTeamLeague: String? = null,
    @SerialName("away_team_league") val awayTeamLeague: String? = null,
)

/** `GET api/tournaments/{id}/brackets` (SB-2090). */
@Serializable
data class TournamentBrackets(val brackets: List<TournamentBracket> = emptyList())

/** One knockout bracket: an age group's `tournament_group`, e.g. "GA Cup Qualifier Bracket C". */
@Serializable
data class TournamentBracket(
    @SerialName("age_group_id") val ageGroupId: Int,
    /** The stored group: what the matches endpoint's `group=` takes. */
    val group: String,
    /** Its knockout rounds, earliest first. */
    val rounds: List<String> = emptyList(),
    @SerialName("first_round") val firstRound: String? = null,
    val matches: Int = 0,
    /** Every team on either side of its matches: opens the viewer's team's bracket. */
    @SerialName("team_ids") val teamIds: List<Int> = emptyList(),
)

@Serializable
data class TeamRef(val id: Int, val name: String = "")

// ── Large tournaments — MLS NEXT Fest (SB-1884) ─────────────────────────────
// `GET /api/tournaments/{id}/matches` + `/filters`. Contract:
// missing-table docs/features/TOURNAMENTS.md "Large tournaments" → Endpoints.
// Every count is nullable on purpose: null is "not counted", never zero.

@Serializable
data class TournamentMatchPage(
    val matches: List<TournamentMatch> = emptyList(),
    val total: Int = 0,
    val limit: Int = 0,
    val offset: Int = 0,
)

@Serializable
data class TournamentFilters(
    @SerialName("facets_available") val facetsAvailable: Boolean = false,
    @SerialName("age_groups") val ageGroups: List<FilterAgeGroup> = emptyList(),
    val groups: List<FilterGroup>? = null,
    val days: List<FilterDay>? = null,
    val conferences: List<FilterConference>? = null,
    val unplaced: FilterUnplaced? = null,
    val leagues: List<FilterLeague>? = null,
    val stages: List<FilterStage>? = null,
    @SerialName("unstaged_count") val unstagedCount: Int? = null,
    /** The venue's date (YYYY-MM-DD) — "today" means the venue's day. */
    val today: String? = null,
)

@Serializable
data class FilterAgeGroup(
    val id: Int,
    val name: String = "",
    val matches: Int? = null,
    @SerialName("matches_on_date") val matchesOnDate: Int? = null,
)

@Serializable
data class FilterGroup(
    val key: String,
    val division: String? = null,
    val label: String? = null,
    val stage: String? = null,
    val round: String? = null,
    val matches: Int? = null,
)

@Serializable
data class FilterDay(val date: String, val count: Int? = null)

@Serializable
data class FilterConference(
    val id: Int,
    val name: String = "",
    val league: String? = null,
    @SerialName("team_count") val teamCount: Int? = null,
)

@Serializable
data class FilterUnplaced(val count: Int? = null, val total: Int? = null)

@Serializable
data class FilterLeague(
    val league: String,
    @SerialName("match_count") val matchCount: Int? = null,
    @SerialName("team_count") val teamCount: Int? = null,
)

@Serializable
data class FilterStage(val key: String, val label: String? = null, val count: Int? = null)

/** One hit of `GET /api/tournaments/{id}/teams?q=` (SB-1886). */
@Serializable
data class TournamentTeam(
    @SerialName("team_id") val teamId: Int,
    val name: String = "",
    @SerialName("club_id") val clubId: Int? = null,
    @SerialName("club_name") val clubName: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("age_groups") val ageGroups: List<AgeGroupDto> = emptyList(),
    /** Null when in no conference or both — or unknown, when `league_known` is false. */
    val league: String? = null,
    @SerialName("league_known") val leagueKnown: Boolean = true,
)

@Serializable
data class PlayerStatsResponse(
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
    @SerialName("display_name") val displayName: String? = null,
    val stats: PlayerSeasonStats = PlayerSeasonStats(),
    // False when the login has no linked roster player (managers, fans).
    val linked: Boolean = false,
)

@Serializable
data class PlayerSeasonStats(
    @SerialName("games_played") val gamesPlayed: Int = 0,
    @SerialName("games_started") val gamesStarted: Int = 0,
    @SerialName("total_minutes") val totalMinutes: Int = 0,
    @SerialName("total_goals") val totalGoals: Int = 0,
)

@Serializable
data class ApkUrlResponse(
    @SerialName("download_url") val downloadUrl: String,
    // Null until the backend/release pipeline both carry SB-322/SB-328.
    @SerialName("version_code") val versionCode: Int? = null,
    @SerialName("min_version_code") val minVersionCode: Int? = null,
)

@Serializable
data class AgeGroupDto(val id: Int, val name: String = "")

@Serializable
data class ClockRequest(
    val action: String,
    @SerialName("half_duration") val halfDuration: Int? = null,
    @SerialName("occurred_at") val occurredAt: String? = null,
    // Kicks each before sudden death, on start_shootout only (SB-2128).
    @SerialName("best_of") val bestOf: Int? = null,
)

/** One kick of a penalty shootout (SB-2128). The kicker is optional. */
@Serializable
data class PenaltyKickRequest(
    @SerialName("team_id") val teamId: Int,
    val scored: Boolean,
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("client_event_id") val clientEventId: String,
)

/** Partial match update (SB-678). Only non-null fields are applied. */
@Serializable
data class MatchPatchRequest(
    @SerialName("half_duration") val halfDuration: Int? = null,
    // "postponed" from the live screen (SB-2119). Omitted when null, so a
    // half-length correction never touches the status.
    @SerialName("match_status") val matchStatus: String? = null,
)

// ── Push: devices, follows, preferences (SB-1464) ────────────────────────────

/** Registers this install's Firebase Installation ID; the server upserts on fid. */
@Serializable
data class FcmDeviceRequest(
    val fid: String,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("device_label") val deviceLabel: String? = null,
)

/** The fid is write-only — never echoed — so `id` is what logout deletes by. */
@Serializable
data class FcmDeviceResponse(
    val id: String,
    @SerialName("device_label") val deviceLabel: String? = null,
    @SerialName("app_version") val appVersion: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
)

@Serializable
data class FcmDevicesResponse(val devices: List<FcmDeviceResponse> = emptyList())

@Serializable
data class TeamFollowRequest(
    @SerialName("team_id") val teamId: Int,
    // Null follows every age group of the team; a value follows that squad
    // only (SB-1608, SB-1645).
    @SerialName("age_group_id") val ageGroupId: Int? = null,
)

@Serializable
data class TeamFollowResult(
    @SerialName("team_id") val teamId: Int,
    val following: Boolean = true,
)

@Serializable
data class TeamFollowsResponse(val follows: List<TeamFollow> = emptyList())

@Serializable
data class TeamFollow(
    @SerialName("team_id") val teamId: Int,
    // Null is a whole-team follow (every age group); a value is one squad (SB-1645).
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    @SerialName("age_group") val ageGroup: AgeGroupDto? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val team: FollowTeam? = null,
)

@Serializable
data class FollowTeam(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("age_group_id") val ageGroupId: Int? = null,
    val club: NamedRef? = null,
    val division: FollowDivision? = null,
)

@Serializable
data class NamedRef(val id: Int? = null, val name: String? = null)

@Serializable
data class FollowDivision(
    val id: Int? = null,
    val name: String? = null,
    // PostgREST embeds the league as an object, but an embed's cardinality is
    // the server's call — tolerate a list, or nothing at all.
    val leagues: JsonElement? = null,
) {
    val leagueName: String?
        get() {
            val el = leagues ?: return null
            val obj = when (el) {
                is JsonObject -> el
                is JsonArray -> el.firstOrNull() as? JsonObject
                else -> null
            } ?: return null
            return (obj["name"] as? JsonPrimitive)
                ?.takeIf { it.isString }?.content
        }
}

/** GET returns the full map; PUT takes a partial one and returns the merge. */
@Serializable
data class NotificationPrefs(val preferences: Map<String, Boolean> = emptyMap())

@Serializable
data class TestNotificationResponse(
    val sent: Int = 0,
    val failed: Int = 0,
    val expired: Int = 0,
    val subscriptions: Int = 0,
    @SerialName("apns_devices") val apnsDevices: Int = 0,
    @SerialName("fcm_devices") val fcmDevices: Int = 0,
)

// ── Scouting — GET /api/matches/{id}/matchup (SB-1897, web SB-1782) ─────────
// Backend: mt_tools/matchup.py MatchupResult + team_dossier.py TeamDossierResult.
// Every stat is nullable: absent renders "—", never 0.

@Serializable
data class Matchup(
    val home: MatchupSide? = null,
    val away: MatchupSide? = null,
)

@Serializable
data class MatchupSide(
    val dossier: TeamDossier? = null,
    /** Null: the stat boards could not be read; empty: none placed the team. */
    val badges: List<ScoutingBadge>? = null,
    @SerialName("badges_note") val badgesNote: String? = null,
)

@Serializable
data class TeamDossier(
    val team: DossierTeam? = null,
    @SerialName("age_group") val ageGroup: AgeGroupDto? = null,
    val context: DossierContext? = null,
    val conferences: List<ConferenceLine>? = null,
    /** Null means no counted League/Flex result (flag `no_results`). */
    val totals: DossierTotals? = null,
    @SerialName("key_wins") val keyWins: List<KeyWin>? = null,
    /** Newest first, as the API sends it. */
    val form: List<FormEntry>? = null,
    val flags: List<String> = emptyList(),
    val error: ToolError? = null,
)

@Serializable
data class DossierTeam(
    val id: Int,
    val name: String = "",
    @SerialName("club_name") val clubName: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("pro_academy") val proAcademy: Boolean = false,
)

@Serializable
data class DossierContext(
    @SerialName("season_age_group") val seasonAgeGroup: AgeGroupDto? = null,
)

@Serializable
data class DossierTotals(val played: Int = 0)

@Serializable
data class DivisionRef(val id: Int, val name: String = "", val league: String? = null)

@Serializable
data class ConferenceLine(
    val kind: String = "league",
    val competition: String? = null,
    val division: DivisionRef,
    val league: String? = null,
    val position: Int? = null,
    @SerialName("table_size") val tableSize: Int? = null,
    val wins: Int? = null,
    val draws: Int? = null,
    val losses: Int? = null,
    @SerialName("gf_per_game") val gfPerGame: Double? = null,
    @SerialName("ga_per_game") val gaPerGame: Double? = null,
    @SerialName("no_results") val noResults: Boolean = false,
    /** Points per game in this table; the MOTD stats panel shows it (SB-1950). */
    val ppg: Double? = null,
)

@Serializable
data class KeyWin(
    @SerialName("match_id") val matchId: Int,
    val opponent: TeamRef,
    @SerialName("opponent_conference") val opponentConference: String? = null,
    @SerialName("opponent_position") val opponentPosition: Int? = null,
    @SerialName("opponent_table_size") val opponentTableSize: Int? = null,
    val score: String = "",
)

@Serializable
data class FormEntry(
    @SerialName("match_id") val matchId: Int,
    val date: String? = null,
    val opponent: TeamRef? = null,
    val score: String? = null,
    val result: String = "",
    val forfeit: Boolean = false,
)

@Serializable
data class ScoutingBadge(
    @SerialName("fact_id") val factId: String,
    val title: String = "",
    val league: String = "",
    @SerialName("age_group") val ageGroup: String = "",
    val rank: Int,
    val of: Int,
)

@Serializable
data class ToolError(val kind: String? = null, val message: String? = null)

// ── Ranking — GET /api/leaderboards (SB-1902, web SB-1785) ──────────────────
// Backend: mt_tools/leaderboards.py LeaderboardsResult. A stat board, not a
// ranking: conferences only meet at tournaments.

@Serializable
data class LeaderboardsResult(
    val league: String = "",
    @SerialName("age_group") val ageGroup: AgeGroupDto? = null,
    val season: SeasonRefDto? = null,
    val boards: List<StatBoard>? = null,
    val unranked: List<LeaderRow>? = null,
    @SerialName("unranked_count") val unrankedCount: Int = 0,
    val coverage: LeaderboardsCoverage? = null,
    /** Set when the age group has nothing played: boards come back empty. */
    val reason: String? = null,
)

@Serializable
data class SeasonRefDto(val id: Int, val name: String = "")

@Serializable
data class StatBoard(
    val key: String,
    val title: String = "",
    /** "per_game" values print with two decimals. */
    val variant: String? = null,
    val rows: List<LeaderRow> = emptyList(),
)

@Serializable
data class LeaderTeam(
    val id: Int,
    val name: String = "",
    @SerialName("club_name") val clubName: String? = null,
)

@Serializable
data class LeaderRow(
    /** Null in `unranked`: under the minimum matches. */
    val rank: Int? = null,
    val team: LeaderTeam,
    @SerialName("club_id") val clubId: Int? = null,
    @SerialName("club_logo_url") val clubLogoUrl: String? = null,
    val conference: String? = null,
    @SerialName("no_conference") val noConference: Boolean = false,
    val gp: Int? = null,
    val w: Int? = null,
    val d: Int? = null,
    val l: Int? = null,
    val value: Double? = null,
    @SerialName("pro_games") val proGames: Int? = null,
)

@Serializable
data class LeaderboardsCoverage(
    val teams: Int = 0,
    val conferences: Int = 0,
    @SerialName("min_gp") val minGp: Int = 6,
    val note: String = "",
)

/**
 * Warnings about a live-scored match (SB-2210, backend SB-2204). [stage] is
 * "kickoff", "full_time", or null when no checks apply now. Each warning also
 * carries a `code`; it is left out so nothing here can depend on it: a check
 * added on the backend must show without an app update.
 */
@Serializable
data class MatchChecks(
    val stage: String? = null,
    val warnings: List<MatchWarning> = emptyList(),
)

@Serializable
data class MatchWarning(
    @SerialName("team_id") val teamId: Int? = null,
    @SerialName("team_name") val teamName: String = "",
    val message: String,
    val players: List<MatchWarningPlayer> = emptyList(),
)

@Serializable
data class MatchWarningPlayer(
    @SerialName("player_id") val playerId: Int? = null,
    @SerialName("jersey_number") val jerseyNumber: Int? = null,
    val name: String? = null,
)
