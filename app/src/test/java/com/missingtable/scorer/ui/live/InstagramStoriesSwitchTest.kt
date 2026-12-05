package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.InstagramStoriesRequest
import com.missingtable.scorer.data.api.InstagramStoriesState
import com.missingtable.scorer.data.api.LiveMatchState
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.data.db.PendingAction
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** SB-2022: the live screen's "Post Instagram Stories" switch. */
class InstagramStoriesSwitchTest {

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    private val off = InstagramStoriesState(available = true, enabled = false)
    private val on = InstagramStoriesState(available = true, enabled = true)

    private class FakePut(var result: () -> InstagramStoriesState) {
        val calls = mutableListOf<Boolean>()
        suspend fun invoke(enabled: Boolean): InstagramStoriesState {
            calls += enabled
            return result()
        }
    }

    private fun switch(put: FakePut, online: Boolean = true, initial: InstagramStoriesState? = off) =
        InstagramStoriesSwitch(put = put::invoke, online = { online }).also {
            it.fromLive(it.token(), initial)
        }

    // ── Visibility ──────────────────────────────────────────────────────────

    @Test
    fun `hidden when the field is missing from the live GET`() {
        val live = json.decodeFromString<LiveMatchState>("""{"match_id": 7}""")
        assertNull(live.instagramStories)
        assertFalse(InstagramStoriesSwitch.visible(live.instagramStories))
    }

    @Test
    fun `hidden when available is false`() {
        val live = json.decodeFromString<LiveMatchState>(
            """{"match_id": 7, "instagram_stories": {"available": false, "enabled": false}}"""
        )
        assertFalse(InstagramStoriesSwitch.visible(live.instagramStories))
    }

    @Test
    fun `shown when available, and reflects enabled`() {
        val live = json.decodeFromString<LiveMatchState>(
            """{"match_id": 7, "instagram_stories": {"available": true, "enabled": true}}"""
        )
        assertTrue(InstagramStoriesSwitch.visible(live.instagramStories))
        val s = switch(FakePut { on }, initial = live.instagramStories)
        assertEquals(true, s.state.value?.enabled)
    }

    // ── Flipping ────────────────────────────────────────────────────────────

    @Test
    fun `flip sends the PUT and takes the server's answer`() = runBlocking {
        val put = FakePut { on }
        val s = switch(put)
        assertNull(s.set(true))
        assertEquals(listOf(true), put.calls)
        assertEquals(on, s.state.value)
        assertFalse(s.busy.value)
    }

    @Test
    fun `flips back and reports failure when the PUT fails`() = runBlocking {
        val put = FakePut { throw IOException("boom") }
        val s = switch(put)
        assertEquals(InstagramStoriesSwitch.Failure.FAILED, s.set(true))
        assertEquals(off, s.state.value)
        assertFalse(s.busy.value)
    }

    @Test
    fun `offline flips back without calling the server and never retries`() = runBlocking {
        val put = FakePut { on }
        val s = switch(put, online = false)
        assertEquals(InstagramStoriesSwitch.Failure.OFFLINE, s.set(true))
        assertTrue(put.calls.isEmpty())
        assertEquals(off, s.state.value)
    }

    @Test
    fun `shows the new value while the PUT runs`() = runBlocking {
        val gate = CompletableDeferred<InstagramStoriesState>()
        val s = InstagramStoriesSwitch(put = { gate.await() }, online = { true })
        s.fromLive(s.token(), off)
        val call = async { s.set(true) }
        yield()
        assertEquals(true, s.state.value?.enabled)
        assertTrue(s.busy.value)
        gate.complete(on)
        assertNull(call.await())
        assertFalse(s.busy.value)
    }

    @Test
    fun `not available does not call the server`() = runBlocking {
        val put = FakePut { on }
        val s = switch(put, initial = InstagramStoriesState(available = false))
        assertEquals(InstagramStoriesSwitch.Failure.UNAVAILABLE, s.set(true))
        assertTrue(put.calls.isEmpty())
    }

    // ── Kept apart from the clock/goal state ────────────────────────────────

    @Test
    fun `a live GET started before a flip does not undo it`() = runBlocking {
        val s = switch(FakePut { on })
        val staleToken = s.token()
        s.set(true)
        s.fromLive(staleToken, off)
        assertEquals(on, s.state.value)
        // The next GET is fresh and applies.
        s.fromLive(s.token(), off)
        assertEquals(off, s.state.value)
    }

    // ── Not the offline queue ───────────────────────────────────────────────

    @Test
    fun `the offline queue has no action type for it`() {
        val names = PendingAction.ActionType.entries.map { it.name.lowercase() }
        assertTrue(names.none { "instagram" in it || "stor" in it })
    }

    @Test
    fun `PUT goes to the live instagram-stories path with enabled`() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val api = Retrofit.Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(MtApi::class.java)
            server.enqueue(MockResponse().setBody("""{"available": true, "enabled": true}"""))

            val resp = api.setInstagramStories(7, InstagramStoriesRequest(true))

            val req = server.takeRequest(5, TimeUnit.SECONDS)!!
            assertEquals("PUT", req.method)
            assertEquals("/api/matches/7/live/instagram-stories", req.path)
            val body = json.parseToJsonElement(req.body.readUtf8()).jsonObject
            assertEquals(setOf("enabled"), body.keys)
            assertTrue(body.getValue("enabled").jsonPrimitive.boolean)
            assertEquals(on, resp)
        } finally {
            server.shutdown()
        }
    }
}
