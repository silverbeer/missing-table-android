package com.missingtable.scorer.ui.share

import com.missingtable.scorer.data.api.InstagramMotdInfo
import com.missingtable.scorer.data.api.InstagramMotdResult
import com.missingtable.scorer.domain.InstagramMotd
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/** SB-2083: "Post to Instagram Story" for the Match of the Day card. */
class InstagramMotdPosterTest {

    private val zone = ZoneId.of("America/New_York")
    private val at = Instant.parse("2026-12-05T14:41:00Z") // 9:41 AM in New York

    private class Fake(
        var info: () -> InstagramMotdInfo = { InstagramMotdInfo(available = true) },
        var result: suspend () -> InstagramMotdResult = { InstagramMotdResult("m1", "2026-12-05T14:41:00+00:00") },
    ) {
        val gets = mutableListOf<Int>()
        val posts = mutableListOf<Int>()
    }

    private fun poster(f: Fake) = InstagramMotdPoster(
        get = { f.gets += it; f.info() },
        post = { f.posts += it; f.result() },
        now = { at },
    )

    private fun http(code: Int, body: String) =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    // ── Shown only when the server offers it ─────────────────────────────────

    @Test
    fun `shown when available`() = runBlocking {
        val p = poster(Fake())
        p.load(7)
        assertTrue(p.ui.value.shown)
        assertFalse(p.ui.value.posted)
    }

    @Test
    fun `hidden when not available`() = runBlocking {
        val p = poster(Fake({ InstagramMotdInfo(available = false) }))
        p.load(7)
        assertFalse(p.ui.value.shown)
    }

    @Test
    fun `hidden on any error`() = runBlocking {
        val p = poster(Fake({ throw http(404, """{"detail":"Not Found"}""") }))
        p.load(7)
        assertFalse(p.ui.value.shown)
        assertNull(p.ui.value.info)
    }

    @Test
    fun `already posted shows when, not the button`() = runBlocking {
        val p = poster(Fake({ InstagramMotdInfo(true, "2026-12-05T14:41:00Z") }))
        p.load(7)
        assertTrue(p.ui.value.posted)
        p.ask()
        assertFalse(p.ui.value.confirming)
    }

    @Test
    fun `another match starts over`() = runBlocking {
        val f = Fake()
        val p = poster(f)
        p.load(7)
        p.ask()
        f.info = { InstagramMotdInfo(available = false) }
        p.load(8)
        assertFalse(p.ui.value.shown)
        assertFalse(p.ui.value.confirming)
        assertEquals(listOf(7, 8), f.gets)
    }

    // ── Nothing posts on the first tap ───────────────────────────────────────

    @Test
    fun `first tap asks and posts nothing`() = runBlocking {
        val f = Fake()
        val p = poster(f)
        p.load(7)
        p.ask()
        assertTrue(p.ui.value.confirming)
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `confirm without asking posts nothing`() = runBlocking {
        val f = Fake()
        val p = poster(f)
        p.load(7)
        p.confirm()
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `cancel closes the ask`() = runBlocking {
        val f = Fake()
        val p = poster(f)
        p.load(7)
        p.ask()
        p.cancel()
        assertFalse(p.ui.value.confirming)
        p.confirm()
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `posting then posted at the server's time`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val f = Fake(result = { gate.await(); InstagramMotdResult("m1", "2026-12-05T15:02:00Z") })
        val p = poster(f)
        p.load(7)
        p.ask()
        val job = async { p.confirm() }
        yield()
        assertTrue(p.ui.value.posting)
        p.cancel() // not while posting
        assertTrue(p.ui.value.confirming)
        gate.complete(Unit)
        job.await()
        val ui = p.ui.value
        assertFalse(ui.posting)
        assertFalse(ui.confirming)
        assertTrue(ui.posted)
        assertEquals("Posted to the Story at 10:02 AM.", InstagramMotd.postedLine(ui.info?.postedAt, zone))
        assertEquals(listOf(7), f.posts)
    }

    @Test
    fun `posted without a time uses now`() = runBlocking {
        val p = poster(Fake(result = { InstagramMotdResult("m1", null) }))
        p.load(7)
        p.ask()
        p.confirm()
        assertEquals("Posted to the Story at 9:41 AM.", InstagramMotd.postedLine(p.ui.value.info?.postedAt, zone))
    }

    @Test
    fun `once posted it cannot be asked again`() = runBlocking {
        val f = Fake()
        val p = poster(f)
        p.load(7)
        p.ask()
        p.confirm()
        p.ask()
        p.confirm()
        assertEquals(listOf(7), f.posts)
    }

    // ── Errors: the server's detail, inline ──────────────────────────────────

    @Test
    fun `server detail is shown`() = runBlocking {
        val p = poster(Fake(result = { throw http(429, """{"detail":"Near the daily Instagram limit."}""") }))
        p.load(7)
        p.ask()
        p.confirm()
        val ui = p.ui.value
        assertEquals("Near the daily Instagram limit.", ui.error)
        assertFalse(ui.posting)
        assertFalse(ui.posted)
        // Asking again clears it.
        p.ask()
        assertNull(p.ui.value.error)
    }

    @Test
    fun `no detail falls back by status`() = runBlocking {
        val p = poster(Fake(result = { throw http(503, "") }))
        p.load(7)
        p.ask()
        p.confirm()
        assertEquals(InstagramMotd.failure(503, null), p.ui.value.error)
    }

    @Test
    fun `409 fetches when it posted`() = runBlocking {
        val f = Fake()
        f.result = {
            f.info = { InstagramMotdInfo(true, "2026-12-05T14:41:00Z") }
            throw http(409, """{"detail":"Already posted."}""")
        }
        val p = poster(f)
        p.load(7)
        p.ask()
        p.confirm()
        assertEquals("Already posted.", p.ui.value.error)
        assertTrue(p.ui.value.posted)
        assertEquals(listOf(7, 7), f.gets)
    }

    @Test
    fun `timeout may have posted`() = runBlocking {
        val p = poster(Fake(result = { throw SocketTimeoutException() }))
        p.load(7)
        p.ask()
        p.confirm()
        assertEquals(InstagramMotd.TIMED_OUT, p.ui.value.error)
    }

    @Test
    fun `offline posted nothing`() = runBlocking {
        val p = poster(Fake(result = { throw IOException() }))
        p.load(7)
        p.ask()
        p.confirm()
        assertEquals(InstagramMotd.OFFLINE, p.ui.value.error)
    }

    // ── Time ─────────────────────────────────────────────────────────────────

    @Test
    fun `posted line`() {
        assertNull(InstagramMotd.postedLine(null, zone))
        assertEquals("Posted to the Story at 9:41 AM.", InstagramMotd.postedLine("2026-12-05T14:41:00Z", zone))
        assertEquals("Posted to the Story at 9:41 AM.", InstagramMotd.postedLine("2026-12-05T14:41:00.123+00:00", zone))
        assertEquals("Posted to the Story at an earlier time.", InstagramMotd.postedLine("", zone))
        assertEquals("Posted to the Story at an earlier time.", InstagramMotd.postedLine("garbage", zone))
    }
}
