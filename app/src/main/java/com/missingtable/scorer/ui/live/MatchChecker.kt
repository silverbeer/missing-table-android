package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.MatchChecks
import com.missingtable.scorer.data.api.MatchWarning
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Warnings about a live-scored match before kick-off and at full time
 * (SB-2210, web SB-2204). The backend holds every rule and the wording; this
 * only decides when its answer can be trusted.
 *
 * It never blocks the scorer, and it never passes silence off as a clean
 * bill: offline, unsent actions, a failed call or an answer about another
 * stage are all [State.Failed].
 *
 * @param sync sends what is still queued for the match, so the check doesn't
 *   warn about old data; false when some of it can't be sent.
 */
class MatchChecker(
    private val fetch: suspend () -> MatchChecks,
    private val sync: suspend () -> Boolean,
    private val online: () -> Boolean,
    private val timeoutMs: Long = 20_000,
) {
    enum class Stage(val key: String) { KICKOFF("kickoff"), FULL_TIME("full_time") }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class Failed(val message: String) : State
        data class Checked(val warnings: List<MatchWarning>) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    suspend fun check(stage: Stage) {
        if (!online()) {
            _state.value = State.Failed(OFFLINE)
            return
        }
        _state.value = State.Checking
        val answer = try {
            withTimeoutOrNull(timeoutMs) { if (sync()) fetch() else null }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        _state.value = if (answer?.stage == stage.key) State.Checked(answer.warnings) else State.Failed(FAILED)
    }

    companion object {
        const val OFFLINE = "Offline, so the app couldn't check this match for problems."
        const val FAILED = "The app couldn't check this match for problems."
    }
}
