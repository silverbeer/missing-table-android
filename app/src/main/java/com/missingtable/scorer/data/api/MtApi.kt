package com.missingtable.scorer.data.api

import kotlinx.serialization.json.JsonObject
import retrofit2.http.Body
// JsonObject stays for the live-action posts, whose bodies we never read.
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.PUT
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface MtApi {

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginRequest): AuthResponse

    @POST("api/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): AuthResponse

    @GET("api/auth/me")
    suspend fun me(): MeResponse

    /**
     * Save one view's remembered filters to the account (SB-1717). The body
     * carries only the fields that changed; the server merges them key by key.
     */
    @PUT("api/auth/filter-memory/{view}")
    suspend fun putFilterMemory(@Path("view") view: String, @Body body: JsonObject)

    @GET("api/matches")
    suspend fun matches(
        @Query("season_id") seasonId: Int? = null,
        @Query("start_date") startDate: String? = null,
        @Query("end_date") endDate: String? = null,
    ): List<MatchSummary>

    /** One match, with whether this viewer may manage it (SB-1454/SB-1455). */
    @GET("api/matches/{id}")
    suspend fun match(@Path("id") matchId: Int): MatchSummary

    /**
     * Correct the half length after kickoff (SB-678). start_first_half is
     * idempotent, so the clock endpoint cannot revise it — this is the only
     * route. Online-only: unlike scoring actions it is not queued, because a
     * correction is not time-critical the way a goal is. Also marks a match
     * postponed from the live screen (SB-2119), online-only for the same
     * reason: the web does it through this route too.
     */
    @PATCH("api/matches/{id}")
    suspend fun patchMatch(@Path("id") matchId: Int, @Body body: MatchPatchRequest)

    /** Recent form, common opponents and head-to-head for a fixture (SB-1456). */
    @GET("api/matches/preview/{homeTeamId}/{awayTeamId}")
    suspend fun matchPreview(
        @Path("homeTeamId") homeTeamId: Int,
        @Path("awayTeamId") awayTeamId: Int,
        @Query("season_id") seasonId: Int? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("recent_count") recentCount: Int = 5,
        @Query("match_type_id") matchTypeId: Int? = null,
    ): MatchPreviewResponse

    /**
     * Both team dossiers for a tournament match (SB-1897, web SB-1782). 400 for
     * a match it will not scout (another season); 503 when MT could not read it.
     */
    @GET("api/matches/{id}/matchup")
    suspend fun matchup(@Path("id") matchId: Int): Matchup

    @GET("api/matches/{id}/live")
    suspend fun liveState(@Path("id") matchId: Int): LiveMatchState

    @GET("api/table")
    suspend fun table(
        @Query("season_id") seasonId: Int? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("division_id") divisionId: Int? = null,
        @Query("match_type") matchType: String? = null,
    ): TableResponse

    /** Cross-conference team stat boards for a league and age (SB-1902, web SB-1785). */
    @GET("api/leaderboards")
    suspend fun teamLeaderboards(
        @Query("age_group") ageGroup: String,
        @Query("league") league: String = "Homegrown",
        @Query("limit") limit: Int = 20,
    ): LeaderboardsResult

    /**
     * The MT Power Rating (SB-1903). [view] null lets the API pick: national
     * when the run can be compared nationally. [listing] "pro_academy" is the
     * pro academies' own list, at U16, U17 and U19 only.
     */
    @GET("api/rankings")
    suspend fun powerRating(
        @Query("age_group") ageGroup: String,
        @Query("league") league: String = "Homegrown",
        @Query("view") view: String? = null,
        @Query("listing") listing: String? = null,
    ): PowerRatingResult

    /** One team in the latest run: why it is rated where it is. */
    @GET("api/rankings/teams/{teamId}")
    suspend fun powerRatingTeam(
        @Path("teamId") teamId: Int,
        @Query("age_group") ageGroup: String,
        @Query("league") league: String = "Homegrown",
    ): PowerRatingTeam

    @GET("api/leaderboards/goals")
    suspend fun goalsLeaderboard(
        @Query("season_id") seasonId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
        // Repeated once per type: League + Flex sends both and the server
        // totals them (SB-1594). Null or empty means every competition.
        @Query("match_type_id") matchTypeIds: List<Int>? = null,
        @Query("limit") limit: Int = 50,
    ): List<LeaderboardEntry>

    @GET("api/current-season")
    suspend fun currentSeason(): SeasonDto

    @GET("api/seasons")
    suspend fun seasons(): List<SeasonDto>

    @GET("api/leagues")
    suspend fun leagues(): List<LeagueDto>

    @GET("api/divisions")
    suspend fun divisions(): List<DivisionDto>

    @GET("api/age-groups")
    suspend fun ageGroups(): List<AgeGroupDto>

    @GET("api/match-types")
    suspend fun matchTypes(): List<MatchTypeDto>

    /**
     * The competitions this season and age group actually play (SB-1119).
     *
     * Leaders filters server-side, so its rows arrive already narrowed and it
     * cannot build chips from what is present the way Matches does. This is
     * how it still avoids offering a chip that can only return nothing — U13
     * plays no Flex, and the client must learn that from the data rather than
     * from hardcoded age-group ids that rot.
     */
    @GET("api/match-types/available")
    suspend fun availableMatchTypes(
        @Query("season_id") seasonId: Int? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
        // A division and its child leagues: Homegrown is League + Flex (SB-1596).
        @Query("league_id") leagueId: Int? = null,
    ): List<MatchTypeDto>

    /**
     * A division's conferences that have fixtures for this season and age
     * group, for one competition (SB-1596): Homegrown + Flex is the Flex
     * conferences. No match_type keeps the division's own.
     */
    @GET("api/divisions/available")
    suspend fun availableDivisions(
        @Query("league_id") leagueId: Int,
        @Query("season_id") seasonId: Int? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("match_type") matchType: String? = null,
    ): List<DivisionDto>

    /**
     * The featured match for a week (SB-1108). `week_start` is any date in the
     * week of interest — the server snaps it to that week's Monday — so the
     * Matches tab passes the Monday it is already showing.
     *
     * One pick per slot — (week, pool, age group) — since SB-1641. Naming an
     * age group asks for that slot's pick; `pool` defaults to `main` on the
     * server. With neither, `motw` is the week's first pick, as before.
     */
    @GET("api/motw")
    suspend fun motw(
        @Query("week_start") weekStart: String? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("pool") pool: String? = null,
    ): MotwResponse

    @GET("api/android/apk-url")
    suspend fun apkUrl(): ApkUrlResponse

    @GET("api/me/player-stats")
    suspend fun myPlayerStats(@Query("season_id") seasonId: Int): PlayerStatsResponse

    @GET("api/tournaments")
    suspend fun tournaments(@Query("season_id") seasonId: Int? = null): List<TournamentSummary>

    @GET("api/tournaments/{id}")
    suspend fun tournament(@Path("id") tournamentId: Int): TournamentDetail

    /** One page of a large tournament's matches, day → kickoff → id (SB-1884). */
    @GET("api/tournaments/{id}/matches")
    suspend fun tournamentMatches(
        @Path("id") tournamentId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("on_date") onDate: String? = null,
        @Query("group") group: String? = null,
        @Query("round") round: String? = null,
        @Query("conference_id") conferenceId: Int? = null,
        @Query("league") league: String? = null,
        @Query("team_id") teamId: Int? = null,
        /** One club's matches, either side, every age (SB-1983, web SB-1953). */
        @Query("club_id") clubId: Int? = null,
        @Query("stage") stage: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
    ): TournamentMatchPage

    /**
     * Whether this viewer may post a club's day ([clubId] + [date]) or a team
     * ([teamId] + [ageGroupId]) to Instagram Stories, and what would post
     * (SB-2023, backend SB-2019). 404 on an older backend.
     */
    @GET("api/tournaments/{id}/instagram-day")
    suspend fun instagramDay(
        @Path("id") tournamentId: Int,
        @Query("club_id") clubId: Int? = null,
        @Query("date") date: String? = null,
        @Query("team_id") teamId: Int? = null,
        @Query("age_group_id") ageGroupId: Int? = null,
    ): InstagramDayInfo

    /**
     * Post that day to Instagram Stories. Online only, never queued. The
     * server draws and posts every card, which takes 10–30 s, so this call
     * reads for longer than the rest. Errors carry a plain `detail`: 403,
     * 404, 409 (posted in the last 10 min), 429, 502, 503.
     */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/tournaments/{id}/instagram-day")
    suspend fun postInstagramDay(
        @Path("id") tournamentId: Int,
        @Body body: InstagramDayRequest,
    ): InstagramDayResult

    /**
     * Match of the Day picks (SB-1950): with [date], that day's picks; without,
     * every pick in the tournament. No pick is `picks: []`, not a 404.
     */
    /**
     * One of the web's Instagram share cards for this match, drawn on the
     * server, as a PNG (SB-2008/SB-2009). 422 with a reason when the card
     * isn't offered for the match; 503 when the renderer is down.
     */
    @GET("api/matches/{id}/share-card")
    suspend fun shareCard(
        @Path("id") matchId: Int,
        @Query("template") template: String,
        @Query("side") side: String? = null,
        /** preview or result; null: the card's own, by match status. */
        @Query("mode") mode: String? = null,
    ): okhttp3.ResponseBody

    /**
     * Whether this viewer may post this match's Match of the Day card to the
     * @getmissingtable Story, and when it last did (SB-2083, backend SB-2082).
     * `available` is false for non-admins and for a match that is not a MOTD.
     */
    @GET("api/matches/{id}/instagram-motd-story")
    suspend fun instagramMotdStory(@Path("id") matchId: Int): InstagramMotdInfo

    /**
     * Post the Match of the Day card to the Story. Online only, never
     * queued; the server draws and posts it, so this reads for longer.
     * Errors carry a plain `detail`: 403, 404, 409 (already posted), 429,
     * 502, 503.
     */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/matches/{id}/instagram-motd-story")
    suspend fun postInstagramMotdStory(@Path("id") matchId: Int): InstagramMotdResult

    /**
     * Whether this viewer may post this Fest match's Story card in [mode]
     * (preview or result) to the @getmissingtable Story, and when that mode
     * last posted (SB-2100, backend SB-2099). `available` is false for
     * non-admins, a non-Fest or test match, and a result with no score.
     */
    @GET("api/matches/{id}/instagram-story")
    suspend fun instagramMatchStory(
        @Path("id") matchId: Int,
        @Query("mode") mode: String,
    ): InstagramMotdInfo

    /**
     * Post a Fest match's Story card in a mode. Online only, never queued.
     * Errors carry a plain `detail`: 403, 404, 409 (same mode within ten
     * minutes), 429, 502, 503.
     */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/matches/{id}/instagram-story")
    suspend fun postInstagramMatchStory(
        @Path("id") matchId: Int,
        @Body body: InstagramMatchStoryRequest,
    ): InstagramMotdResult

    /**
     * Whether this viewer may post a Fest conference's day to the Story, in
     * [mode] (schedule or results), and what (SB-2104, backend SB-2102).
     */
    @GET("api/tournaments/{id}/instagram-conference-day")
    suspend fun instagramConferenceDay(
        @Path("id") tournamentId: Int,
        @Query("age_group_id") ageGroupId: Int,
        @Query("stage") stage: String,
        @Query("conference_id") conferenceId: Int,
        @Query("date") date: String,
        @Query("mode") mode: String,
    ): InstagramConferenceDayInfo

    /** Post a conference's day. Online only, never queued. */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/tournaments/{id}/instagram-conference-day")
    suspend fun postInstagramConferenceDay(
        @Path("id") tournamentId: Int,
        @Body body: InstagramConferenceDayRequest,
    ): InstagramMotdResult

    /**
     * Whether this viewer may post a conference's cross-conference table to
     * the Story, at one age group or all ages (SB-2104, backend SB-2103).
     */
    @GET("api/tournaments/{id}/instagram-conference-table")
    suspend fun instagramConferenceTable(
        @Path("id") tournamentId: Int,
        @Query("conference_id") conferenceId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
    ): InstagramConferenceTableInfo

    /** Post a conference table. Online only, never queued. */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/tournaments/{id}/instagram-conference-table")
    suspend fun postInstagramConferenceTable(
        @Path("id") tournamentId: Int,
        @Body body: InstagramConferenceTableRequest,
    ): InstagramMotdResult

    /**
     * A tournament's knockout brackets (SB-2090, web SB-1986): one per age
     * group and `tournament_group` with matches on knockout rounds. Load one
     * bracket's matches with [tournamentMatches] (`age_group_id` + `group`).
     * `brackets: []` means none.
     */
    @GET("api/tournaments/{id}/brackets")
    suspend fun tournamentBrackets(@Path("id") tournamentId: Int): TournamentBrackets

    /**
     * Whether this viewer may post this bracket's card to the Story, and when
     * it last did (SB-2089, backend SB-2088). `available` is false for
     * non-admins and for a bracket with no matches.
     */
    @GET("api/tournaments/{id}/instagram-bracket")
    suspend fun instagramBracket(
        @Path("id") tournamentId: Int,
        @Query("age_group_id") ageGroupId: Int,
        @Query("group") group: String,
    ): InstagramBracketInfo

    /**
     * Post the bracket's card (`bracket-story`) to the Story. Online only,
     * never queued. Errors carry a plain `detail`: 403, 404, 409 (posted in
     * the last ten minutes), 429, 502, 503.
     */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/tournaments/{id}/instagram-bracket")
    suspend fun postInstagramBracket(
        @Path("id") tournamentId: Int,
        @Body body: InstagramBracketRequest,
    ): InstagramMotdResult

    @GET("api/tournaments/{id}/motd")
    suspend fun tournamentMotd(
        @Path("id") tournamentId: Int,
        @Query("date") date: String? = null,
    ): TournamentMotdResponse

    /**
     * Conference vs conference (SB-1981, web SB-1971). [league] is
     * `homegrown`, `academy` or `ppp`; anything else is a 400.
     */
    @GET("api/tournaments/{id}/conference-standings")
    suspend fun conferenceStandings(
        @Path("id") tournamentId: Int,
        @Query("league") league: String,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("team_id") teamId: Int? = null,
    ): ConferenceStandings

    /** What a large tournament's matches can be filtered by (SB-1884). */
    @GET("api/tournaments/{id}/filters")
    suspend fun tournamentFilters(
        @Path("id") tournamentId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
        @Query("on_date") onDate: String? = null,
    ): TournamentFilters

    /** Teams in a tournament whose team or club name contains [q] (SB-1886). */
    @GET("api/tournaments/{id}/teams")
    suspend fun tournamentTeams(
        @Path("id") tournamentId: Int,
        @Query("q") q: String,
        @Query("limit") limit: Int? = null,
    ): List<TournamentTeam>

    @GET("api/teams/{teamId}/roster")
    suspend fun roster(
        @Path("teamId") teamId: Int,
        @Query("season_id") seasonId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
    ): RosterResponse

    @POST("api/teams/{teamId}/roster/bulk")
    suspend fun bulkCreateRoster(
        @Path("teamId") teamId: Int,
        @Body body: BulkRosterRequest,
    ): BulkRosterResponse

    /** Raw form; call [getLineup], which maps the backend's `null` body to null. */
    @GET("api/matches/{id}/lineup/{teamId}")
    suspend fun getLineupResponse(
        @Path("id") matchId: Int,
        @Path("teamId") teamId: Int,
    ): retrofit2.Response<LineupResponse>

    @retrofit2.http.PUT("api/matches/{id}/lineup/{teamId}")
    suspend fun putLineup(
        @Path("id") matchId: Int,
        @Path("teamId") teamId: Int,
        @Body body: LineupSaveRequest,
    ): LineupResponse

    /** Who [teamId] had sent off in its previous match (SB-2117); empty when nobody. */
    @GET("api/matches/{id}/suspension-risk/{teamId}")
    suspend fun suspensionRisk(
        @Path("id") matchId: Int,
        @Path("teamId") teamId: Int,
    ): SuspensionRisk

    /** Warnings for the scorer before kick-off and at full time (SB-2210). */
    @GET("api/matches/{id}/checks")
    suspend fun matchChecks(@Path("id") matchId: Int): MatchChecks

    @POST("api/matches/{id}/live/goal")
    suspend fun postGoal(@Path("id") matchId: Int, @Body body: GoalRequest): JsonObject

    @POST("api/matches/{id}/live/card")
    suspend fun postCard(@Path("id") matchId: Int, @Body body: CardRequest): JsonObject

    @POST("api/matches/{id}/live/substitution")
    suspend fun postSubstitution(@Path("id") matchId: Int, @Body body: SubstitutionRequest): JsonObject

    @POST("api/matches/{id}/live/position")
    suspend fun postPositionChange(@Path("id") matchId: Int, @Body body: PositionChangeRequest): JsonObject

    @POST("api/matches/{id}/live/message")
    suspend fun postMessage(@Path("id") matchId: Int, @Body body: MessageRequest): JsonObject

    @POST("api/matches/{id}/live/clock")
    suspend fun postClock(@Path("id") matchId: Int, @Body body: ClockRequest): JsonObject

    @POST("api/matches/{id}/live/penalty")
    suspend fun postPenaltyKick(@Path("id") matchId: Int, @Body body: PenaltyKickRequest): JsonObject

    /**
     * Turn Live Instagram Stories on or off for one match (SB-2022). Online
     * only, never queued: a Story for a moment that has passed is no use.
     * 403 when the caller may not post, 404 no match, 503 unavailable.
     */
    @retrofit2.http.PUT("api/matches/{id}/live/instagram-stories")
    suspend fun setInstagramStories(
        @Path("id") matchId: Int,
        @Body body: InstagramStoriesRequest,
    ): InstagramStoriesState

    /**
     * The final-score Instagram post's preview (SB-2119, backend SB-2038):
     * caption, suggested hashtags, card templates. 403 when the caller may
     * not post, 404 no match.
     */
    @GET("api/matches/{id}/live/instagram-final")
    suspend fun instagramFinal(@Path("id") matchId: Int): InstagramFinalDraft

    /**
     * Publish the final-score card with the hashtags the scorer approved.
     * Online only, never queued; the server draws and posts it, so this reads
     * for longer. Errors carry a plain `detail`: 403, 409 (already posted),
     * 422 (bad hashtag), 429, 502, 503.
     */
    @retrofit2.http.Headers("${ReadTimeout.HEADER}: 60")
    @POST("api/matches/{id}/live/instagram-final")
    suspend fun postInstagramFinal(
        @Path("id") matchId: Int,
        @Body body: InstagramFinalRequest,
    ): InstagramFinalResult

    @POST("api/matches/{id}/live/reopen")
    suspend fun reopenMatch(@Path("id") matchId: Int): JsonObject

    @DELETE("api/matches/{id}/live/events/{eventId}")
    suspend fun deleteEvent(@Path("id") matchId: Int, @Path("eventId") eventId: Int): JsonObject

    // ── Post-match editing (SB-281) — completed matches only ─────────────────

    @GET("api/matches/{id}/live/events")
    suspend fun matchEvents(
        @Path("id") matchId: Int,
        @Query("limit") limit: Int = 100,
    ): List<MatchEvent>

    @POST("api/matches/{id}/post-match/goal")
    suspend fun postMatchGoal(@Path("id") matchId: Int, @Body body: PostMatchGoalRequest): JsonObject

    @DELETE("api/matches/{id}/post-match/goal/{eventId}")
    suspend fun deletePostMatchGoal(@Path("id") matchId: Int, @Path("eventId") eventId: Int): JsonObject

    @POST("api/matches/{id}/post-match/substitution")
    suspend fun postMatchSubstitution(@Path("id") matchId: Int, @Body body: PostMatchSubRequest): JsonObject

    @DELETE("api/matches/{id}/post-match/substitution/{eventId}")
    suspend fun deletePostMatchSubstitution(@Path("id") matchId: Int, @Path("eventId") eventId: Int): JsonObject

    @POST("api/matches/{id}/post-match/card")
    suspend fun postMatchCard(@Path("id") matchId: Int, @Body body: PostMatchCardRequest): JsonObject

    @DELETE("api/matches/{id}/post-match/card/{eventId}")
    suspend fun deletePostMatchCard(@Path("id") matchId: Int, @Path("eventId") eventId: Int): JsonObject

    @retrofit2.http.PUT("api/matches/{id}/post-match/stats/{teamId}")
    suspend fun putPostMatchStats(
        @Path("id") matchId: Int,
        @Path("teamId") teamId: Int,
        @Body body: BatchPlayerStatsUpdate,
    ): JsonObject

    // ── Push: devices, follows, preferences (SB-1464) ────────────────────────

    @POST("api/users/me/fcm-devices")
    suspend fun registerFcmDevice(@Body body: FcmDeviceRequest): FcmDeviceResponse

    @GET("api/users/me/fcm-devices")
    suspend fun fcmDevices(): FcmDevicesResponse

    @DELETE("api/users/me/fcm-devices/{id}")
    suspend fun deleteFcmDevice(@Path("id") deviceId: String): retrofit2.Response<Unit>

    @POST("api/users/me/team-follows")
    suspend fun followTeam(@Body body: TeamFollowRequest): TeamFollowResult

    /**
     * Idempotent: 204 whether or not the follow existed. Without [ageGroupId]
     * every follow of the team goes; with it, only that squad's (SB-1645).
     */
    @DELETE("api/users/me/team-follows/{teamId}")
    suspend fun unfollowTeam(
        @Path("teamId") teamId: Int,
        @Query("age_group_id") ageGroupId: Int? = null,
    ): retrofit2.Response<Unit>

    @GET("api/users/me/team-follows")
    suspend fun teamFollows(): TeamFollowsResponse

    @GET("api/users/me/notification-preferences")
    suspend fun notificationPrefs(): NotificationPrefs

    /** Partial update; unknown keys are a 422. Returns the merged map. */
    @retrofit2.http.PUT("api/users/me/notification-preferences")
    suspend fun putNotificationPrefs(@Body body: NotificationPrefs): NotificationPrefs

    /** 429 when rate-limited, 503 when no push channel is configured server-side. */
    @POST("api/users/me/notifications/test")
    suspend fun testNotification(): TestNotificationResponse

    // Despite the /admin/ path this is gated by match-management permission,
    // so team managers can correct scorer/assister/minute.
    @PATCH("api/admin/goals/{eventId}")
    suspend fun patchGoalEvent(@Path("eventId") eventId: Int, @Body body: GoalEventUpdateRequest): JsonObject
}

/**
 * The team's saved lineup, or null when none has been saved yet: the backend
 * answers 200 with a `null` body then (SB-1511). Retrofit won't return null
 * from a suspend call, so this goes through [retrofit2.Response]. Non-2xx
 * still throws [retrofit2.HttpException], so a real failure stays a failure.
 */
suspend fun MtApi.getLineup(matchId: Int, teamId: Int): LineupResponse? {
    val r = getLineupResponse(matchId, teamId)
    if (!r.isSuccessful) throw retrofit2.HttpException(r)
    return r.body()
}
