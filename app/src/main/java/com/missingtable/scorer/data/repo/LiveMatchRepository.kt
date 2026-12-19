package com.missingtable.scorer.data.repo

import android.content.Context
import com.missingtable.scorer.data.api.CardRequest
import com.missingtable.scorer.data.api.ClockRequest
import com.missingtable.scorer.data.api.GoalRequest
import com.missingtable.scorer.data.api.LineupSaveRequest
import com.missingtable.scorer.data.api.MessageRequest
import com.missingtable.scorer.data.api.PenaltyKickRequest
import com.missingtable.scorer.data.api.PositionChangeRequest
import com.missingtable.scorer.data.api.SubstitutionRequest
import com.missingtable.scorer.data.db.PendingAction
import com.missingtable.scorer.data.db.PendingActionDao
import com.missingtable.scorer.data.sync.SyncEngine
import com.missingtable.scorer.data.sync.SyncWorker
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/**
 * Enqueue-only write path for live scoring. Every mutation lands in Room
 * first (so it survives offline and process death) and the SyncEngine ships
 * it FIFO. Minute/extra_time must already be baked into the request DTOs by
 * the caller — they are captured at tap time, not at sync time.
 */
class LiveMatchRepository(
    private val dao: PendingActionDao,
    private val engine: SyncEngine,
    private val json: Json,
    private val appContext: Context,
) {

    fun pendingForMatch(matchId: Int): Flow<List<PendingAction>> = dao.observeForMatch(matchId)

    fun pendingCount(): Flow<Int> = dao.observeCount()

    fun pendingAll(): Flow<List<PendingAction>> = dao.observeAll()

    suspend fun enqueueGoal(matchId: Int, req: GoalRequest) = enqueue(
        matchId, PendingAction.ActionType.GOAL, json.encodeToString(req), req.clientEventId
    )

    suspend fun enqueueCard(matchId: Int, req: CardRequest) = enqueue(
        matchId, PendingAction.ActionType.CARD, json.encodeToString(req), req.clientEventId
    )

    suspend fun enqueueSubstitution(matchId: Int, req: SubstitutionRequest) = enqueue(
        matchId, PendingAction.ActionType.SUB, json.encodeToString(req), req.clientEventId
    )

    suspend fun enqueuePositionChange(matchId: Int, req: PositionChangeRequest) = enqueue(
        matchId, PendingAction.ActionType.POSITION, json.encodeToString(req), req.clientEventId
    )

    // Chat rides the same queue as scoring (SB-1294): a comment typed at a
    // pitch with no signal still lands, in order, once the phone reconnects.
    suspend fun enqueueMessage(matchId: Int, req: MessageRequest) = enqueue(
        matchId, PendingAction.ActionType.MESSAGE, json.encodeToString(req), req.clientEventId
    )

    // A shootout kick (SB-2128): queued like a goal, so one taken with no
    // signal still lands, in order, once the phone reconnects.
    suspend fun enqueuePenaltyKick(matchId: Int, req: PenaltyKickRequest) = enqueue(
        matchId, PendingAction.ActionType.PENALTY, json.encodeToString(req), req.clientEventId
    )

    // Clock actions carry no client_event_id (they're naturally idempotent
    // server-side); the row still needs a unique key for the queue.
    suspend fun enqueueClock(matchId: Int, req: ClockRequest) = enqueue(
        matchId, PendingAction.ActionType.CLOCK, json.encodeToString(req), UUID.randomUUID().toString()
    )

    suspend fun enqueueDeleteEvent(matchId: Int, serverEventId: Int) = enqueue(
        matchId, PendingAction.ActionType.DELETE_EVENT, "{}", UUID.randomUUID().toString(),
        serverEventId = serverEventId,
    )

    suspend fun enqueueReopen(matchId: Int) = enqueue(
        matchId, PendingAction.ActionType.REOPEN, "{}", UUID.randomUUID().toString()
    )

    /**
     * Queue a whole-lineup save, replacing the not-yet-sent save for the same
     * team in place (SB-1504). Autosave calls this on every edit; without the
     * replace, a lineup built tap by tap would queue a dozen overwrites. A
     * FAILED save is replaced too, so a fresh edit unblocks a queue a bad save
     * paused.
     */
    suspend fun enqueueLineupSave(matchId: Int, teamId: Int, req: LineupSaveRequest) {
        val payload = json.encodeToString(req)
        if (dao.updateQueuedLineupSave(matchId, teamId, payload) > 0) {
            engine.kick()
            SyncWorker.schedule(appContext)
            return
        }
        enqueue(
            matchId, PendingAction.ActionType.LINEUP_SAVE, payload,
            UUID.randomUUID().toString(), teamId = teamId,
        )
    }

    /** The lineup most recently queued for [teamId], or null when none is waiting. */
    suspend fun pendingLineup(matchId: Int, teamId: Int): LineupSaveRequest? =
        dao.latestLineupSave(matchId, teamId)?.let {
            runCatching { json.decodeFromString<LineupSaveRequest>(it.payloadJson) }.getOrNull()
        }

    /**
     * Delete a not-yet-synced action locally — never touches the API.
     * Returns false if the action is already in flight (or already synced),
     * in which case the caller should delete the server event instead.
     */
    suspend fun deletePendingRow(id: Long): Boolean = dao.deleteIfNotInFlight(id) > 0

    /** Wait for this match's queue to reach the server; see [SyncEngine.awaitSent]. */
    suspend fun awaitSent(matchId: Int): Boolean = engine.awaitSent(matchId)

    suspend fun retryFailed(id: Long) = engine.retryFailed(id)

    suspend fun discardFailed(id: Long) = engine.discardFailed(id)

    private suspend fun enqueue(
        matchId: Int,
        type: PendingAction.ActionType,
        payloadJson: String,
        clientEventId: String,
        teamId: Int? = null,
        serverEventId: Int? = null,
    ) {
        dao.insert(
            PendingAction(
                clientEventId = clientEventId,
                matchId = matchId,
                actionType = type,
                payloadJson = payloadJson,
                teamId = teamId,
                serverEventId = serverEventId,
                createdAt = System.currentTimeMillis(),
            )
        )
        engine.kick()
        SyncWorker.schedule(appContext)
    }
}
