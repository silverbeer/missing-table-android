package com.missingtable.scorer.domain

/**
 * One team's unposted changes in sub or switch mode, and the taps half-made
 * on the way to them (SB-2202, SB-2209). The same flow as the web's
 * SubsPanel.vue; what it all means for the pitch is [OnPitch]'s job.
 */
data class SubStaging(
    /** Staged changes, in the order they were made. */
    val changes: List<OnPitch.Change> = emptyList(),
    /** What [changes] was before each step, for [undo]. */
    val history: List<List<OnPitch.Change>> = emptyList(),
    /** The substitute whose "goes off, or stays on at" question is open. */
    val askAbout: Int? = null,
    /** Switch mode: the slot tapped first. */
    val firstPick: String? = null,
) {

    /**
     * [inId] came on at [at] for [outId], who goes off unless kept on at one
     * of [codes].
     */
    data class Question(val inId: Int, val outId: Int, val at: String, val codes: List<String>)

    /** Stage [next] as one undoable step. */
    fun then(next: List<OnPitch.Change>): SubStaging =
        if (next == changes) this else copy(changes = next, history = history + listOf(changes))

    /** Take back the last step. */
    fun undo(): SubStaging =
        if (history.isEmpty()) this
        else copy(changes = history.last(), history = history.dropLast(1), firstPick = null)

    /** Forget half-made taps, keeping what is staged. */
    fun settled(): SubStaging = copy(askAbout = null, firstPick = null)

    /** [position] was tapped in sub mode: reopen the question about a sub made there. */
    fun opened(pitch: Map<String, Int>, position: String): SubStaging {
        val here = OnPitch.current(pitch, changes)[position] ?: return this
        return OnPitch.stagedSubFor(changes, here)?.let { copy(askAbout = it.inId) } ?: this
    }

    /** [inId] comes on at [position], which opens the question. */
    fun bringOn(pitch: Map<String, Int>, position: String, inId: Int): SubStaging =
        then(OnPitch.stageSub(changes, pitch, position, inId)).copy(askAbout = inId)

    /** The player [inId] replaced stays on at [position] instead of going off. */
    fun keepOn(pitch: Map<String, Int>, inId: Int, position: String): SubStaging =
        then(OnPitch.keepOn(changes, pitch, inId, position))

    /**
     * The open question, or null. Empty slots are not offered: nobody would
     * go off, and the team would be a player up.
     */
    fun question(pitch: Map<String, Int>): Question? {
        val inId = askAbout ?: return null
        val outId = OnPitch.stagedSubFor(changes, inId)?.outId ?: return null
        val shown = OnPitch.current(pitch, changes)
        val at = shown.entries.firstOrNull { it.value == inId }?.key ?: return null
        if (outId in shown.values) return null
        return Question(inId, outId, at, (shown.keys - at).toList())
    }

    /**
     * A tap in switch mode: two players trade positions, and tapping the same
     * one twice lets go of them. The second slot may be one a sending-off
     * emptied; the first never is.
     */
    fun tapSwitch(pitch: Map<String, Int>, position: String): SubStaging {
        val first = firstPick
        return when {
            first == null -> if (position in OnPitch.current(pitch, changes)) copy(firstPick = position) else this
            first == position -> copy(firstPick = null)
            else -> then(OnPitch.stageSwap(changes, pitch, first, position)).copy(firstPick = null)
        }
    }
}
