package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.MatchChecks
import com.missingtable.scorer.data.api.MatchWarning
import com.missingtable.scorer.data.api.MatchWarningPlayer
import com.missingtable.scorer.ui.live.MatchChecker.Stage
import com.missingtable.scorer.ui.live.MatchChecker.State
import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchCheckerTest {

    private val calls = mutableListOf<String>()
    private var online = true

    private fun checker(
        sync: suspend () -> Boolean = { true },
        timeoutMs: Long = 5_000,
        fetch: suspend () -> MatchChecks,
    ) = MatchChecker(
        fetch = { calls += "fetch"; fetch() },
        sync = { calls += "sync"; sync() },
        online = { online },
        timeoutMs = timeoutMs,
    )

    private val warning = MatchWarning(1, "IFA", "Only 10 of 11 players in the lineup.")

    @Test
    fun `sends what is queued before it asks, then shows the warnings as sent`() = runBlocking {
        val c = checker { MatchChecks("kickoff", listOf(warning)) }
        c.check(Stage.KICKOFF)
        assertEquals(listOf("sync", "fetch"), calls)
        assertEquals(State.Checked(listOf(warning)), c.state.value)
    }

    @Test
    fun `offline says so and calls nothing`() = runBlocking {
        online = false
        val c = checker { MatchChecks("kickoff") }
        c.check(Stage.KICKOFF)
        assertEquals(emptyList<String>(), calls)
        assertEquals(State.Failed(MatchChecker.OFFLINE), c.state.value)
    }

    @Test
    fun `unsent actions mean it could not check, not old data`() = runBlocking {
        val c = checker(sync = { false }) { MatchChecks("full_time") }
        c.check(Stage.FULL_TIME)
        assertFalse("fetch" in calls)
        assertEquals(State.Failed(MatchChecker.FAILED), c.state.value)
    }

    @Test
    fun `a failed call is never all clear`() = runBlocking {
        val c = checker { throw IOException("500") }
        c.check(Stage.KICKOFF)
        assertEquals(State.Failed(MatchChecker.FAILED), c.state.value)
    }

    @Test
    fun `a queue that never empties gives up`() = runBlocking {
        val c = checker(sync = { awaitCancellation() }, timeoutMs = 20) { MatchChecks("full_time") }
        c.check(Stage.FULL_TIME)
        assertEquals(State.Failed(MatchChecker.FAILED), c.state.value)
    }

    @Test
    fun `an answer about another stage is not an answer`() = runBlocking {
        val c = checker { MatchChecks(stage = null) }
        c.check(Stage.FULL_TIME)
        assertEquals(State.Failed(MatchChecker.FAILED), c.state.value)
    }

    @Test
    fun `a retry replaces the failure`() = runBlocking {
        var fail = true
        val c = checker { if (fail) throw IOException() else MatchChecks("kickoff") }
        c.check(Stage.KICKOFF)
        fail = false
        c.check(Stage.KICKOFF)
        assertEquals(State.Checked(emptyList()), c.state.value)
    }

    @Test
    fun `starting the match mid-check cancels it quietly`() = runBlocking {
        val c = checker(sync = { awaitCancellation() }) { MatchChecks("kickoff") }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { c.check(Stage.KICKOFF) }
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals(State.Checking, c.state.value)
    }

    @Test
    fun `a check this app has never heard of still decodes`() {
        val body = """{"stage":"full_time","warnings":[{"code":"brand_new","team_id":19,"team_name":"IFA",
            "message":"Something new.","players":[{"player_id":5,"jersey_number":32,"name":"Declan M"}],"extra":1}]}"""
        val w = Json { ignoreUnknownKeys = true }.decodeFromString<MatchChecks>(body).warnings.single()
        assertEquals("Something new.", w.message)
        assertEquals("#32 Declan M", w.playerList())
    }

    @Test
    fun `players known only by number or name are still named`() {
        val w = warning.copy(
            players = listOf(
                MatchWarningPlayer(1, 14, "#14"),
                MatchWarningPlayer(2, 15, "15"),
                MatchWarningPlayer(3, null, "Sam T"),
                MatchWarningPlayer(4, null, null),
            ),
        )
        assertEquals("#14, #15, Sam T, Unnamed", w.playerList())
    }
}
