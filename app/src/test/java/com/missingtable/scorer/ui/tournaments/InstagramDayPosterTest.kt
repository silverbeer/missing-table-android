package com.missingtable.scorer.ui.tournaments

import com.missingtable.scorer.data.api.InstagramDayInfo
import com.missingtable.scorer.data.api.InstagramDayPosted
import com.missingtable.scorer.data.api.InstagramDayResult
import com.missingtable.scorer.data.api.InstagramDayStory
import com.missingtable.scorer.data.db.PendingAction
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.domain.InstagramDay.Subject
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

/** SB-2023: "Post to Instagram" for a club's or team's Fest day. */
class InstagramDayPosterTest {

    private val zone = ZoneId.of("America/New_York")
    private val at = Instant.parse("2026-12-05T14:41:00Z") // 9:41 in New York

    private val club = Subject.Club(clubId = 5, date = "2026-12-05")
    private val team = Subject.Team(teamId = 12, ageGroupId = 3)

    private val clubInfo = InstagramDayInfo(
        available = true,
        stories = listOf(InstagramDayStory("club-day-story", "Club day")),
    )

    private class Fake(
        var info: () -> InstagramDayInfo,
        var result: () -> InstagramDayResult = { InstagramDayResult(listOf(InstagramDayPosted("club-day-story", "m1"))) },
    ) {
        val gets = mutableListOf<Subject>()
        val posts = mutableListOf<Subject>()
    }

    private fun poster(f: Fake) = InstagramDayPoster(
        get = { f.gets += it; f.info() },
        post = { f.posts += it; f.result() },
        zone = zone,
        now = { at },
    )

    private fun http(code: Int, body: String) =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    // ── Shown only when the server offers it ─────────────────────────────────

    @Test
    fun `shown when available`() = runBlocking {
        val p = poster(Fake({ clubInfo }))
        p.load(club)
        assertEquals(clubInfo, p.ui.value.info)
    }

    @Test
    fun `hidden when not available`() = runBlocking {
        val p = poster(Fake({ InstagramDayInfo(available = false) }))
        p.load(club)
        assertNull(p.ui.value.info)
    }

    @Test
    fun `hidden on 404 from an older backend`() = runBlocking {
        val p = poster(Fake({ throw http(404, """{"detail": "Not Found"}""") }))
        p.load(club)
        assertNull(p.ui.value.info)
    }

    @Test
    fun `hidden on any other error`() = runBlocking {
        val p = poster(Fake({ throw IOException("offline") }))
        p.load(club)
        assertNull(p.ui.value.info)
    }

    @Test
    fun `re-asks when the subject changes, and hides until it answers`() = runBlocking {
        val f = Fake({ clubInfo })
        val p = poster(f)
        p.load(club)
        f.info = { InstagramDayInfo(available = false) }
        p.load(club.copy(date = "2026-12-06"))
        assertEquals(listOf(club, club.copy(date = "2026-12-06")), f.gets)
        assertNull(p.ui.value.info)
    }

    // ── Confirm before posting ───────────────────────────────────────────────

    @Test
    fun `nothing posts until confirmed`() = runBlocking {
        val f = Fake({ clubInfo })
        val p = poster(f)
        p.load(club)
        p.confirm()
        assertTrue(f.posts.isEmpty())
        p.ask()
        assertTrue(p.ui.value.confirming)
        assertTrue(f.posts.isEmpty())
        p.cancel()
        p.confirm()
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `confirm posts the subject once`() = runBlocking {
        val f = Fake({ clubInfo })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.confirm()
        assertEquals(listOf<Subject>(team), f.posts)
        assertFalse(p.ui.value.confirming)
        assertFalse(p.ui.value.posting)
    }

    // ── What it says afterwards ──────────────────────────────────────────────

    private suspend fun posted(f: Fake): InstagramDayPoster.Ui {
        val p = poster(f)
        p.load(club)
        p.ask()
        p.confirm()
        return p.ui.value
    }

    @Test
    fun `success says when`() = runBlocking {
        val ui = posted(Fake({ clubInfo }))
        assertEquals("Posted at 9:41", ui.message)
        assertEquals("Last posted 9:41", InstagramDay.lastPosted(ui.info?.lastPostedAt, zone))
    }

    @Test
    fun `incomplete says how many posted`() = runBlocking {
        val two = InstagramDayResult(
            listOf(InstagramDayPosted("a", "1"), InstagramDayPosted("b", "2")),
            incomplete = true,
        )
        assertEquals("Posted 2 Stories; the rest did not post.", posted(Fake({ clubInfo }, { two })).message)
        val one = InstagramDayResult(listOf(InstagramDayPosted("a", "1")), incomplete = true)
        assertEquals("Posted 1 Story; the rest did not post.", posted(Fake({ clubInfo }, { one })).message)
    }

    @Test
    fun `an error shows the server's detail as-is`() = runBlocking {
        listOf(403, 404, 409, 429, 502, 503).forEach { code ->
            val detail = "Detail for $code"
            val ui = posted(Fake({ clubInfo }, { throw http(code, """{"detail": "$detail"}""") }))
            assertEquals(detail, ui.message)
            assertFalse(ui.posting)
        }
    }

    @Test
    fun `an error with no detail gets a short generic line`() = runBlocking {
        val ui = posted(Fake({ clubInfo }, { throw http(500, "oops") }))
        assertEquals("Couldn't post to Instagram. Try again.", ui.message)
    }

    @Test
    fun `offline fails once and is not retried`() = runBlocking {
        val f = Fake({ clubInfo }, { throw IOException("offline") })
        val ui = posted(f)
        assertEquals(InstagramDay.OFFLINE, ui.message)
        assertEquals(1, f.posts.size)
    }

    @Test
    fun `a timeout warns it may have posted`() = runBlocking {
        val ui = posted(Fake({ clubInfo }, { throw SocketTimeoutException() }))
        assertEquals(InstagramDay.TIMED_OUT, ui.message)
    }

    @Test
    fun `the offline queue has no action type for it`() {
        val names = PendingAction.ActionType.entries.map { it.name.lowercase() }
        assertTrue(names.none { "instagram" in it || "day" in it })
    }

    // ── Club vs team ─────────────────────────────────────────────────────────

    @Test
    fun `club body is club and date, team body is team and age group`() {
        val c = InstagramDay.request(club)
        assertEquals(5, c.clubId)
        assertEquals("2026-12-05", c.date)
        assertNull(c.teamId)
        assertNull(c.ageGroupId)
        val t = InstagramDay.request(team)
        assertEquals(12, t.teamId)
        assertEquals(3, t.ageGroupId)
        assertNull(t.clubId)
        assertNull(t.date)
    }
}
