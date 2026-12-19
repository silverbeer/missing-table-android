package com.missingtable.scorer.domain

/**
 * Who is on the pitch right now, by position (SB-1228).
 *
 * The saved lineup is the starting XI and is never rewritten mid-match;
 * substitutions and position changes are events. The current XI is the
 * starting XI with each change applied oldest-first: an incoming player takes
 * the slot of the player they replaced, and a player moving into an occupied
 * slot swaps with whoever is there (SB-1352). Rolling subs (off, then back on
 * later) fall out of the same rule. A sent-off player leaves his slot empty
 * for the rest of the match (SB-2117): the team plays a man down.
 *
 * Mirrored by frontend/src/utils/onPitch.js in missing-table; change one and
 * change the other. onPitch.spec.js and OnPitchTest.kt hold the same cases.
 */
object OnPitch {

    sealed interface Change

    data class Sub(val outId: Int?, val inId: Int?) : Change

    /** [playerId] moves to [position], swapping with its occupant (SB-1352). */
    data class Move(val playerId: Int?, val position: String?) : Change

    /**
     * [playerId] is sent off (SB-2117): a red, or a second yellow. His slot
     * stays empty, and he can't come back on or be replaced. Repeats (a 2nd
     * yellow and the red it brings) are one sending-off.
     */
    data class SentOff(val playerId: Int?) : Change

    /** The pitch after a replay: who is where, and which slots a sending-off emptied. */
    data class Pitch(val slots: Map<String, Int>, val vacated: Map<String, Int>)

    /**
     * Apply [changes] (oldest first) to [starting] (position code -> player
     * id). A change naming a player who isn't on the pitch (bad data, or one
     * recorded before the lineup was) is ignored rather than guessed at — as
     * is any sub naming a player already sent off.
     */
    fun current(starting: Map<String, Int>, changes: List<Change>): Map<String, Int> =
        replay(starting, changes).slots

    /**
     * [current], plus the slots left empty by a sending-off (position code ->
     * the player sent off from it). A teammate moving into the empty slot
     * moves the gap to where he came from. [gaps] are slots already empty at
     * the start (same shape as [Pitch.vacated]), for staging on a pitch that
     * is a player short.
     */
    fun replay(starting: Map<String, Int>, changes: List<Change>, gaps: Map<String, Int> = emptyMap()): Pitch {
        val slots = starting.toMutableMap()
        val vacated = gaps.toMutableMap()
        val gone = mutableSetOf<Int>()
        fun slotOf(id: Int) = slots.entries.firstOrNull { it.value == id }?.key
        changes.forEach { change ->
            when (change) {
                is Sub -> {
                    val out = change.outId ?: return@forEach
                    val inn = change.inId ?: return@forEach
                    if (out in gone || inn in gone) return@forEach
                    val position = slotOf(out) ?: return@forEach
                    slots[position] = inn
                }
                is Move -> {
                    val id = change.playerId ?: return@forEach
                    val to = change.position ?: return@forEach
                    val from = slotOf(id) ?: return@forEach
                    if (from == to) return@forEach
                    val other = slots[to]
                    slots[to] = id
                    if (other != null) {
                        slots[from] = other
                    } else {
                        slots.remove(from)
                        vacated.remove(to)?.let { vacated[from] = it }
                    }
                }
                is SentOff -> {
                    val id = change.playerId ?: return@forEach
                    if (!gone.add(id)) return@forEach
                    val position = slotOf(id) ?: return@forEach
                    slots.remove(position)
                    vacated[position] = id
                }
            }
        }
        return Pitch(slots, vacated)
    }

    /** Everyone [changes] sent off (SB-2117), on the pitch at the time or not. */
    fun sentOff(changes: List<Change>): Set<Int> =
        changes.mapNotNullTo(mutableSetOf()) { (it as? SentOff)?.playerId }

    /**
     * One team's match events (oldest first) as pitch changes (SB-2117): subs
     * and position changes as recorded, a red card or a player's second
     * yellow as [SentOff]. Cards for an unrostered player (no id) don't touch
     * the pitch. Other event types are skipped.
     */
    fun changesOf(events: List<Event>): List<Change> {
        val yellows = mutableMapOf<Int, Int>()
        return events.mapNotNull { e ->
            when (e.type) {
                "substitution" -> Sub(outId = e.playerOutId, inId = e.playerId)
                "position_change" -> Move(playerId = e.playerId, position = e.position)
                "red_card" -> e.playerId?.let { SentOff(it) }
                "yellow_card" -> e.playerId?.let { id ->
                    val n = (yellows[id] ?: 0) + 1
                    yellows[id] = n
                    if (n >= 2) SentOff(id) else null
                }
                else -> null
            }
        }
    }

    /** The parts of a match event [changesOf] reads. */
    data class Event(
        val type: String,
        val playerId: Int? = null,
        val playerOutId: Int? = null,
        val position: String? = null,
    )

    /**
     * Whether a yellow for [playerId] now would be his second, given his
     * team's [events] so far — i.e. whether it sends him off (SB-2117).
     */
    fun isSecondYellow(events: List<Event>, playerId: Int?): Boolean =
        playerId != null && events.count { it.type == "yellow_card" && it.playerId == playerId } == 1

    /**
     * Stage [inId] coming on at [position], on top of the changes already
     * staged in sub mode. If whoever is at [position] came on in a staged sub,
     * that sub is re-picked instead — and picking the player it replaced
     * cancels it.
     */
    fun stageSub(staged: List<Change>, pitch: Map<String, Int>, position: String, inId: Int): List<Change> {
        val here = current(pitch, staged)[position] ?: return staged
        val idx = stagedSubOf(staged, here)
        if (idx < 0) return staged + Sub(here, inId)
        val outId = (staged[idx] as Sub).outId
        return replaceIncoming(staged, idx, if (inId == outId) null else inId)
    }

    /** Drop the staged sub that brought on whoever is at [position]. */
    fun unstageSub(staged: List<Change>, pitch: Map<String, Int>, position: String): List<Change> {
        val here = current(pitch, staged)[position] ?: return staged
        val idx = stagedSubOf(staged, here)
        return if (idx < 0) staged else replaceIncoming(staged, idx, null)
    }

    /** The staged sub that brought [playerId] on, or null. */
    fun stagedSubFor(staged: List<Change>, playerId: Int): Sub? =
        stagedSubOf(staged, playerId).takeIf { it >= 0 }?.let { staged[it] as Sub }

    /** Stage the players at [a] and [b] swapping positions. */
    fun stageSwap(staged: List<Change>, pitch: Map<String, Int>, a: String, b: String): List<Change> {
        val id = current(pitch, staged)[a] ?: return staged
        return staged + Move(id, b)
    }

    /**
     * The player [inId] came on for stays on after all, at [to]; whoever is at
     * [to] goes off instead (SB-2202). Gabe on at RCB for Lucas, then Lucas to
     * RWB: Declan (RWB) is the one replaced. One sub and the moves around it,
     * so Lucas is never recorded as going off. Nothing changes when [to] is
     * empty (the team would gain a player) or when the replaced player is
     * already back on elsewhere.
     */
    fun keepOn(staged: List<Change>, pitch: Map<String, Int>, inId: Int, to: String): List<Change> {
        val shown = current(pitch, staged)
        val kept = stagedSubFor(staged, inId)?.outId ?: return staged
        val leaving = shown[to] ?: return staged
        if (leaving == inId || kept in shown.values) return staged
        return stageTarget(pitch, staged, shown + (to to kept))
    }

    /**
     * The staged changes that turn [pitch] into [target]: one sub per player
     * who ends up on and was not before, then the moves. Pairs already staged
     * are kept when they still hold.
     */
    private fun stageTarget(pitch: Map<String, Int>, staged: List<Change>, target: Map<String, Int>): List<Change> {
        val outs = (pitch.values - target.values.toSet()).toMutableSet()
        val ins = (target.values - pitch.values.toSet()).toMutableSet()
        val subs = mutableListOf<Sub>()
        fun pair(outId: Int, inId: Int) {
            subs += Sub(outId, inId)
            outs -= outId
            ins -= inId
        }
        staged.filterIsInstance<Sub>().forEach { (outId, inId) ->
            if (outId != null && inId != null && outId in outs && inId in ins) pair(outId, inId)
        }
        ins.toList().forEach { pair(outs.first(), it) }
        val afterSubs = current(pitch, subs)
        return subs + target.filter { (pos, id) -> afterSubs[pos] != id }.map { (pos, id) -> Move(id, pos) }
    }

    /**
     * What sub mode actually posts: the staged subs in order, then one move
     * per player who ends up somewhere other than the subs alone would put
     * them. Swapping two players and back again nets to nothing.
     *
     * Each move puts its player in their final slot and only ever displaces
     * someone not yet in theirs, so replaying them in any order lands on the
     * same XI as the staged sequence.
     */
    fun net(pitch: Map<String, Int>, staged: List<Change>): List<Change> {
        val subs = staged.filterIsInstance<Sub>()
        val afterSubs = current(pitch, subs).entries.associate { (pos, id) -> id to pos }
        val moves = current(pitch, staged)
            .filter { (pos, id) -> afterSubs[id] != pos }
            .map { (pos, id) -> Move(id, pos) }
        return subs + moves
    }

    /**
     * Who can be credited with the assist (SB-1432): the players on [pitch]
     * other than the scorer, in [roster] order. Only someone on the field can
     * have assisted, and eleven tiles beat twenty when the ball is still
     * rolling. With no lineup saved ([pitch] null) it is the whole roster
     * minus the scorer, as before.
     */
    fun <T> assistCandidates(roster: List<T>, id: (T) -> Int, pitch: Map<String, Int>?, scorerId: Int?): List<T> {
        val onPitch = pitch?.values?.toSet()
        return roster.filter { id(it) != scorerId && (onPitch == null || id(it) in onPitch) }
    }

    private fun stagedSubOf(staged: List<Change>, playerId: Int): Int =
        staged.indexOfLast { it is Sub && it.inId == playerId }

    /**
     * Swap the incoming player of the staged sub at [idx] for [newIn] (null
     * drops the sub), carrying any later staged moves of that player across.
     */
    private fun replaceIncoming(staged: List<Change>, idx: Int, newIn: Int?): List<Change> {
        val sub = staged[idx] as Sub
        val heir = newIn ?: sub.outId
        return staged.mapIndexedNotNull { i, c ->
            when {
                i == idx -> newIn?.let { Sub(sub.outId, it) }
                i > idx && c is Move && c.playerId == sub.inId -> Move(heir, c.position)
                else -> c
            }
        }
    }
}
