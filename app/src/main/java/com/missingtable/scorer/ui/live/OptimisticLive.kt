package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.CardRequest
import com.missingtable.scorer.data.api.ClockRequest
import com.missingtable.scorer.data.api.GoalRequest
import com.missingtable.scorer.data.api.LiveMatchState
import com.missingtable.scorer.data.api.MatchEvent
import com.missingtable.scorer.data.api.MessageRequest
import com.missingtable.scorer.data.api.PenaltyKickRequest
import com.missingtable.scorer.data.api.PositionChangeRequest
import com.missingtable.scorer.data.api.RosterPlayer
import com.missingtable.scorer.data.api.SubstitutionRequest
import com.missingtable.scorer.data.db.PendingAction
import com.missingtable.scorer.domain.OnPitch
import com.missingtable.scorer.domain.Shootout
import kotlinx.serialization.json.Json

/**
 * Folds the pending-action queue into the last known server state so the UI
 * renders what the match will look like once everything syncs. Pending events
 * are injected into recentEvents with negative ids (-row.id), which keeps the
 * existing timeline, delete plumbing, and on-pitch derivation working
 * unchanged — the UI can tell pending from server rows by the sign.
 */
object OptimisticLive {

    fun merge(
        server: LiveMatchState,
        pending: List<PendingAction>,
        json: Json,
        rosters: Map<Int, List<RosterPlayer>>,
        // Who queued chat messages: this device's user (SB-1294).
        me: Author = Author(),
    ): LiveMatchState {
        var s = server
        var events = server.recentEvents
        // Shootout kicks, oldest first (SB-2128): queued ones append.
        var kicks = server.shootoutKicks

        // Queue order = chronological; recentEvents is newest-first, so each
        // pending event is prepended as we walk oldest→newest.
        pending.forEach { p ->
            when (p.actionType) {
                PendingAction.ActionType.GOAL -> {
                    val req = json.decodeFromString<GoalRequest>(p.payloadJson)
                    s = when (req.teamId) {
                        s.homeTeamId -> s.copy(homeScore = (s.homeScore ?: 0) + 1)
                        s.awayTeamId -> s.copy(awayScore = (s.awayScore ?: 0) + 1)
                        else -> s
                    }
                    val who = name(rosters, req.teamId, req.playerId, req.playerName)
                    val assist = req.assistPlayerId?.let { name(rosters, req.teamId, it, null) }
                    events = listOf(
                        pendingEvent(
                            p, "goal", req.teamId,
                            playerId = req.playerId,
                            minute = req.matchMinute, extra = req.extraTime,
                            message = "Goal — $who" + (assist?.let { " (assist: $it)" } ?: ""),
                        )
                    ) + events
                }

                PendingAction.ActionType.CARD -> {
                    val req = json.decodeFromString<CardRequest>(p.payloadJson)
                    val who = name(rosters, req.teamId, req.playerId, req.playerName)
                    // A second yellow is a sending-off (SB-2117); the backend
                    // records the red with it, so show it as one now.
                    val secondYellow = req.cardType == "yellow_card" && OnPitch.isSecondYellow(
                        events.filter { it.teamId == req.teamId }.map { OnPitch.Event(it.eventType, it.playerId) },
                        req.playerId,
                    )
                    val label = when {
                        req.cardType == "red_card" -> "Red card"
                        secondYellow -> "Sent off (2nd yellow)"
                        else -> "Yellow card"
                    }
                    events = listOf(
                        pendingEvent(
                            p, req.cardType, req.teamId,
                            playerId = req.playerId,
                            minute = req.matchMinute, extra = req.extraTime,
                            message = "$label — $who",
                        )
                    ) + events
                }

                PendingAction.ActionType.SUB -> {
                    val req = json.decodeFromString<SubstitutionRequest>(p.payloadJson)
                    val on = name(rosters, req.teamId, req.playerInId, null)
                    val off = name(rosters, req.teamId, req.playerOutId, null)
                    events = listOf(
                        pendingEvent(
                            p, "substitution", req.teamId,
                            playerId = req.playerInId, playerOutId = req.playerOutId,
                            minute = req.matchMinute, extra = req.extraTime,
                            message = "Sub — $on on for $off",
                        )
                    ) + events
                }

                PendingAction.ActionType.POSITION -> {
                    val req = json.decodeFromString<PositionChangeRequest>(p.payloadJson)
                    val who = name(rosters, req.teamId, req.playerId, null)
                    events = listOf(
                        pendingEvent(
                            p, "position_change", req.teamId,
                            playerId = req.playerId, position = req.position,
                            minute = req.matchMinute, extra = req.extraTime,
                            message = "Position — $who → ${req.position}",
                        )
                    ) + events
                }

                PendingAction.ActionType.CLOCK -> {
                    val req = json.decodeFromString<ClockRequest>(p.payloadJson)
                    s = when (req.action) {
                        "start_first_half" -> s.copy(
                            kickoffTime = req.occurredAt ?: s.kickoffTime,
                            halfDuration = req.halfDuration ?: s.halfDuration,
                            matchStatus = "live",
                        )
                        "start_halftime" -> s.copy(halftimeStart = req.occurredAt)
                        // Back to the 1st half undoes a second half too (SB-1449).
                        "cancel_halftime" -> s.copy(halftimeStart = null, secondHalfStart = null)
                        "cancel_second_half" -> s.copy(secondHalfStart = null)
                        "start_second_half" -> s.copy(secondHalfStart = req.occurredAt)
                        // Pens (SB-2128): the running score starts at 0-0.
                        "start_shootout" -> s.copy(
                            shootoutStart = req.occurredAt ?: s.shootoutStart ?: PENDING_STAMP,
                            shootoutBestOf = req.bestOf ?: Shootout.DEFAULT_BEST_OF,
                            homePenaltyScore = 0,
                            awayPenaltyScore = 0,
                        )
                        "cancel_shootout" -> {
                            kicks = emptyList()
                            s.copy(
                                shootoutStart = null,
                                shootoutBestOf = null,
                                homePenaltyScore = null,
                                awayPenaltyScore = null,
                            )
                        }
                        "end_match" -> s.copy(matchEndTime = req.occurredAt)
                        else -> s
                    }
                }

                PendingAction.ActionType.DELETE_EVENT -> {
                    events = events.filterNot { it.id == p.serverEventId }
                    kicks = kicks.filterNot { it.id == p.serverEventId }
                }

                PendingAction.ActionType.PENALTY -> {
                    val req = json.decodeFromString<PenaltyKickRequest>(p.payloadJson)
                    val who = req.playerId?.let { name(rosters, req.teamId, it, null) }
                    val team = if (req.teamId == s.homeTeamId) s.homeTeamName else s.awayTeamName
                    val kick = pendingEvent(
                        p, Shootout.PENALTY_KICK, req.teamId,
                        playerId = req.playerId,
                        message = "Pen: ${who ?: team} " + if (req.scored) "scored ✅" else "missed ❌",
                    ).copy(penaltyScored = req.scored, playerName = who)
                    events = listOf(kick) + events
                    kicks = kicks + kick
                }

                PendingAction.ActionType.REOPEN ->
                    s = s.copy(matchEndTime = null, matchStatus = "live")

                PendingAction.ActionType.MESSAGE -> {
                    val req = json.decodeFromString<MessageRequest>(p.payloadJson)
                    events = listOf(
                        pendingEvent(p, "message", teamId = null, message = req.message)
                            .copy(createdBy = me.userId, createdByUsername = me.username)
                    ) + events
                }

                // Lineups are loaded separately; nothing to fold in here.
                PendingAction.ActionType.LINEUP_SAVE -> {}
            }
        }
        // Pending subs/moves extend the full pitch list too, oldest-first, and
        // queued deletes drop from it (SB-1370).
        val pitch = s.pitchEvents?.let { server ->
            val deleted = pending
                .filter { it.actionType == PendingAction.ActionType.DELETE_EVENT }
                .mapNotNull { it.serverEventId }
                .toSet()
            val queued = events.filter { isPending(it) && it.eventType in PITCH_TYPES }.reversed()
            server.filterNot { it.id in deleted } + queued
        }
        // The running shootout score, re-derived from the kicks as the server
        // does, so queued kicks move it at once.
        if (s.shootoutStart != null) {
            val rows = Shootout.rows(kicks, s.homeTeamId, s.awayTeamId)
            s = s.copy(homePenaltyScore = rows.homeScore, awayPenaltyScore = rows.awayScore)
        }
        return s.copy(recentEvents = events, pitchEvents = pitch, shootoutKicks = kicks)
    }

    /** A queued start_shootout with no time: still means "in a shootout". */
    private const val PENDING_STAMP = "pending"

    private val PITCH_TYPES = setOf("substitution", "position_change")

    data class Author(val userId: String? = null, val username: String? = null)

    /** Timeline rows with a negative id are pending (not yet on the server). */
    fun isPending(event: MatchEvent): Boolean = event.id < 0

    /** Recover the queue row id a pending timeline entry came from. */
    fun pendingRowId(event: MatchEvent): Long = -event.id.toLong()

    private fun pendingEvent(
        p: PendingAction,
        type: String,
        teamId: Int?,
        playerId: Int? = null,
        playerOutId: Int? = null,
        position: String? = null,
        minute: Int? = null,
        extra: Int? = null,
        message: String,
    ) = MatchEvent(
        id = -p.id.toInt(),
        matchId = p.matchId,
        eventType = type,
        teamId = teamId,
        playerId = playerId,
        playerOutId = playerOutId,
        position = position,
        matchMinute = minute,
        extraTime = extra,
        message = message,
    )

    private fun name(
        rosters: Map<Int, List<RosterPlayer>>,
        teamId: Int,
        playerId: Int?,
        freeText: String?,
    ): String =
        freeText
            ?: playerId?.let { id -> rosters[teamId]?.firstOrNull { it.id == id }?.label }
            ?: "?"
}

/**
 * [teamId]'s substitutions, position changes and sendings-off, oldest first —
 * what turns the starting XI into who is on the pitch now. Subs and moves
 * come from the full pitch list when the backend sends it; the capped recent
 * list (newest first, chat included) only as a fallback (SB-1370). Shared by
 * the live screen and the lineup screen's Now tab (SB-1504).
 *
 * A red card or a second yellow sends a player off (SB-2117). The pitch list
 * carries no cards, so they come from the recent list — queued ones
 * included, so a sending-off shows offline before it syncs.
 */
fun pitchChanges(state: LiveMatchState, teamId: Int): List<OnPitch.Change> =
    OnPitch.changesOf(pitchTimeline(state, teamId).map { it.toPitchEvent() })

/**
 * [teamId]'s pitch-relevant events, oldest first: the pitch list (or the
 * recent list when there is none) with the recent list's cards merged in.
 * Server rows run in id order, queued rows (negative ids) after them in
 * queue order.
 */
fun pitchTimeline(state: LiveMatchState, teamId: Int): List<MatchEvent> {
    val pitch = state.pitchEvents ?: return state.recentEvents.reversed().filter { it.teamId == teamId }
    val have = pitch.mapTo(mutableSetOf()) { it.id }
    val cards = state.recentEvents.filter { it.eventType in CARD_TYPES && it.id !in have }
    return (pitch + cards)
        .filter { it.teamId == teamId }
        .sortedWith(compareBy<MatchEvent>({ OptimisticLive.isPending(it) }, { kotlin.math.abs(it.id) }))
}

/** Players of [teamId] sent off so far (SB-2117), queued cards included. */
fun sentOffPlayers(state: LiveMatchState, teamId: Int): Set<Int> =
    OnPitch.sentOff(pitchChanges(state, teamId))

private val CARD_TYPES = setOf("yellow_card", "red_card")

private fun MatchEvent.toPitchEvent() = OnPitch.Event(
    type = eventType,
    playerId = playerId,
    playerOutId = playerOutId,
    position = position,
)
