package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.InstagramStoriesState
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The live screen's "Post Instagram Stories" switch (SB-2022).
 *
 * Online only, on purpose: flipping it calls [put] straight away and never
 * goes near the offline SyncEngine queue, because a Story for a kickoff or a
 * goal that has already passed is no use. Offline or on any failure the
 * switch goes back to where it was.
 *
 * Its state lives apart from the clock and goal state. Only the live GET
 * carries `instagram_stories`, so only [fromLive] and a successful [set]
 * change it.
 */
class InstagramStoriesSwitch(
    private val put: suspend (enabled: Boolean) -> InstagramStoriesState,
    private val online: () -> Boolean,
) {
    private val _state = MutableStateFlow<InstagramStoriesState?>(null)
    val state: StateFlow<InstagramStoriesState?> = _state

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    // Bumped by every flip. A live GET that started before a flip may answer
    // after it with the old value; [fromLive] drops such answers.
    private var generation = 0

    /** Take before a live GET; hand back to [fromLive] with its answer. */
    fun token(): Int = generation

    /** The `instagram_stories` of a live GET started at [token]. */
    fun fromLive(token: Int, stories: InstagramStoriesState?) {
        if (token != generation || _busy.value) return
        _state.value = stories
    }

    /**
     * Turn Stories on or off. Returns the failure, or null on success. The
     * switch shows [enabled] while the call runs and goes back on failure.
     */
    suspend fun set(enabled: Boolean): Failure? {
        val before = _state.value ?: return Failure.UNAVAILABLE
        if (!before.available || _busy.value) return Failure.UNAVAILABLE
        if (!online()) return Failure.OFFLINE
        generation++
        _busy.value = true
        _state.value = before.copy(enabled = enabled)
        return try {
            _state.value = put(enabled)
            null
        } catch (e: CancellationException) {
            _state.value = before
            throw e
        } catch (e: Exception) {
            _state.value = before
            Failure.FAILED
        } finally {
            _busy.value = false
        }
    }

    enum class Failure(val message: String) {
        OFFLINE("Offline — Instagram Stories not changed"),
        FAILED("Couldn't change Instagram Stories"),
        UNAVAILABLE("Instagram Stories aren't available"),
    }

    companion object {
        const val HELP = "Kick-off, goals and half-time post to @getmissingtable. Fest matches only."

        /** Shown only to the account the server says may post. */
        fun visible(stories: InstagramStoriesState?): Boolean = stories?.available == true
    }
}
