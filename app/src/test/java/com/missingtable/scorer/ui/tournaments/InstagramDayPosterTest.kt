package com.missingtable.scorer.ui.tournaments

import com.missingtable.scorer.data.api.InstagramDayAnchor
import com.missingtable.scorer.data.api.InstagramDayInfo
import com.missingtable.scorer.data.api.InstagramDayPosted
import com.missingtable.scorer.data.api.InstagramDayResult
import com.missingtable.scorer.data.api.InstagramDayStory
import com.missingtable.scorer.data.api.AgeGroupDto
import com.missingtable.scorer.data.api.TeamClub
import com.missingtable.scorer.data.api.TeamRef
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.data.db.PendingAction
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.domain.InstagramDay.Subject
import com.missingtable.scorer.ui.tournaments.InstagramDayPoster.Outcome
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

/** SB-2023 / SB-2027: "Post to Instagram" for a club's or team's Fest day. */
class InstagramDayPosterTest {

    private val zone = ZoneId.of("America/New_York")
    private val at = Instant.parse("2026-12-05T14:41:00Z") // 9:41 in New York

    private val club = Subject.Club(clubId = 5, date = "2026-12-05")
    private val team = Subject.Team(teamId = 12, ageGroupId = 3)

    private val teamInfo = InstagramDayInfo(
        available = true,
        stories = listOf(
            InstagramDayStory("fest-schedule-story", "Team schedule"),
            InstagramDayStory("fest-conference-story", "Conference table"),
        ),
    )

    private class Fake(
        var info: () -> InstagramDayInfo,
        var result: () -> InstagramDayResult = {
            InstagramDayResult(
                listOf(InstagramDayPosted("fest-schedule-story", "m1"), InstagramDayPosted("fest-conference-story", "m2"))
            )
        },
    ) {
        val gets = mutableListOf<Subject>()
        val posts = mutableListOf<Subject>()
        val templates = mutableListOf<List<String>>()
    }

    private fun poster(f: Fake) = InstagramDayPoster(
        get = { f.gets += it; f.info() },
        post = { s, t -> f.posts += s; f.templates += t; f.result() },
        now = { at },
    )

    private fun http(code: Int, body: String) =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    // ── Shown only when the server offers it ─────────────────────────────────

    @Test
    fun `shown when available`() = runBlocking {
        val p = poster(Fake({ teamInfo }))
        p.load(team)
        assertEquals(teamInfo, p.ui.value.info)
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
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(club)
        f.info = { InstagramDayInfo(available = false) }
        p.load(club.copy(date = "2026-12-06"))
        assertEquals(listOf(club, club.copy(date = "2026-12-06")), f.gets)
        assertNull(p.ui.value.info)
    }

    // ── Confirm before posting ───────────────────────────────────────────────

    @Test
    fun `nothing posts until confirmed in the sheet`() = runBlocking {
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(team)
        p.confirm()
        assertTrue(f.posts.isEmpty())
        p.ask()
        assertTrue(p.ui.value.sheetOpen)
        assertTrue(f.posts.isEmpty())
        p.close()
        p.confirm()
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `the sheet stays open while posting and cannot be closed`() = runBlocking {
        val gate = CompletableDeferred<InstagramDayResult>()
        val p = InstagramDayPoster(get = { teamInfo }, post = { _, _ -> gate.await() }, now = { at })
        p.load(team)
        p.ask()
        val call = async { p.confirm() }
        yield()
        assertTrue(p.ui.value.posting)
        p.close()
        assertTrue(p.ui.value.sheetOpen)
        gate.complete(InstagramDayResult(listOf(InstagramDayPosted("fest-schedule-story", "m1"))))
        call.await()
        assertFalse(p.ui.value.posting)
        assertTrue(p.ui.value.sheetOpen)
    }

    @Test
    fun `one confirm posts once`() = runBlocking {
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.confirm()
        p.confirm()
        assertEquals(listOf<Subject>(team), f.posts)
    }

    // ── The outcome, shown in the sheet until Done ───────────────────────────

    private suspend fun posted(f: Fake): InstagramDayPoster.Ui {
        val p = poster(f)
        p.load(team)
        p.ask()
        p.confirm()
        return p.ui.value
    }

    @Test
    fun `success lists each Story posted and says when`() = runBlocking {
        val ui = posted(Fake({ teamInfo }))
        val outcome = ui.outcome as Outcome.Posted
        assertEquals(listOf("Team schedule", "Conference table"), outcome.posted)
        assertFalse(outcome.incomplete)
        assertEquals("Posted to @getmissingtable at 9:41", InstagramDay.postedTitle(outcome.at, zone))
        assertTrue(ui.sheetOpen)
        assertEquals("Posted 9:41 · Post again", InstagramDay.buttonLabel(ui.info?.lastPostedAt, zone))
    }

    @Test
    fun `Done closes the sheet and clears the outcome`() = runBlocking {
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.confirm()
        p.close()
        assertFalse(p.ui.value.sheetOpen)
        assertNull(p.ui.value.outcome)
    }

    @Test
    fun `incomplete names what posted`() = runBlocking {
        val one = InstagramDayResult(listOf(InstagramDayPosted("fest-schedule-story", "m1")), incomplete = true)
        val outcome = posted(Fake({ teamInfo }, { one })).outcome as Outcome.Posted
        assertTrue(outcome.incomplete)
        assertEquals(listOf("Team schedule"), outcome.posted)
        assertEquals("Posted 1 Story; the rest did not post.", InstagramDay.incompleteTitle(outcome.posted.size))
        assertEquals("Posted 2 Stories; the rest did not post.", InstagramDay.incompleteTitle(2))
    }

    @Test
    fun `an error shows the server's detail as-is`() = runBlocking {
        listOf(403, 404, 409, 429, 502, 503).forEach { code ->
            val detail = "Detail for $code"
            val ui = posted(Fake({ teamInfo }, { throw http(code, """{"detail": "$detail"}""") }))
            assertEquals(Outcome.Failed(detail), ui.outcome)
            assertFalse(ui.posting)
            assertNull(ui.info?.lastPostedAt)
        }
    }

    @Test
    fun `an error with no detail gets a short generic line`() = runBlocking {
        val ui = posted(Fake({ teamInfo }, { throw http(500, "oops") }))
        assertEquals(Outcome.Failed("Couldn't post to Instagram. Try again."), ui.outcome)
    }

    @Test
    fun `a 200 that posted nothing is not a success`() = runBlocking {
        val ui = posted(Fake({ teamInfo }, { InstagramDayResult(emptyList()) }))
        assertTrue(ui.outcome is Outcome.Failed)
    }

    @Test
    fun `offline fails once and is not retried`() = runBlocking {
        val f = Fake({ teamInfo }, { throw IOException("offline") })
        val ui = posted(f)
        assertEquals(Outcome.Failed(InstagramDay.OFFLINE), ui.outcome)
        assertEquals(1, f.posts.size)
    }

    @Test
    fun `a timeout warns it may have posted`() = runBlocking {
        val ui = posted(Fake({ teamInfo }, { throw SocketTimeoutException() }))
        assertEquals(Outcome.Failed(InstagramDay.TIMED_OUT, mayHavePosted = true), ui.outcome)
    }

    @Test
    fun `the offline queue has no action type for it`() {
        val names = PendingAction.ActionType.entries.map { it.name.lowercase() }
        assertTrue(names.none { "instagram" in it || "day" in it })
    }

    @Test
    fun `post button names the count and that it is public`() {
        assertEquals("Post 2 Stories publicly", InstagramDay.postLabel(2))
        assertEquals("Post 1 Story publicly", InstagramDay.postLabel(1))
        assertEquals("Post to Instagram", InstagramDay.buttonLabel(null, zone))
    }

    // ── Choosing which Stories (SB-2032) ─────────────────────────────────────

    @Test
    fun `every box is ticked each time the sheet opens`() = runBlocking {
        val p = poster(Fake({ teamInfo }))
        p.load(team)
        p.ask()
        assertEquals(setOf("fest-schedule-story", "fest-conference-story"), p.ui.value.checked)
        assertTrue(p.ui.value.choosable)
        p.toggle("fest-conference-story")
        p.close()
        p.ask()
        assertEquals(setOf("fest-schedule-story", "fest-conference-story"), p.ui.value.checked)
    }

    @Test
    fun `all ticked sends every template in the server's order`() = runBlocking {
        val f = Fake({ teamInfo })
        posted(f)
        assertEquals(listOf(listOf("fest-schedule-story", "fest-conference-story")), f.templates)
    }

    @Test
    fun `unticking the table sends only the schedule`() = runBlocking {
        val f = Fake({ teamInfo }, { InstagramDayResult(listOf(InstagramDayPosted("fest-schedule-story", "m1"))) })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.toggle("fest-conference-story")
        assertEquals(listOf("Team schedule"), p.ui.value.chosen.map { it.label })
        p.confirm()
        assertEquals(listOf(listOf("fest-schedule-story")), f.templates)
        assertEquals(listOf("Team schedule"), (p.ui.value.outcome as Outcome.Posted).posted)
    }

    @Test
    fun `order follows the server, not the order ticked`() = runBlocking {
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.toggle("fest-schedule-story")
        p.toggle("fest-schedule-story")
        p.confirm()
        assertEquals(listOf(listOf("fest-schedule-story", "fest-conference-story")), f.templates)
    }

    @Test
    fun `nothing ticked posts nothing`() = runBlocking {
        val f = Fake({ teamInfo })
        val p = poster(f)
        p.load(team)
        p.ask()
        p.toggle("fest-schedule-story")
        p.toggle("fest-conference-story")
        assertTrue(p.ui.value.chosen.isEmpty())
        p.confirm()
        assertTrue(f.posts.isEmpty())
        assertNull(p.ui.value.outcome)
        assertFalse(p.ui.value.posting)
    }

    @Test
    fun `one Story has no boxes and posts that Story`() = runBlocking {
        val one = InstagramDayInfo(available = true, stories = listOf(InstagramDayStory("club-day-story", "Club day")))
        val f = Fake({ one }, { InstagramDayResult(listOf(InstagramDayPosted("club-day-story", "m1"))) })
        val p = poster(f)
        p.load(club)
        p.ask()
        assertFalse(p.ui.value.choosable)
        p.toggle("club-day-story")
        assertEquals(listOf("Club day"), p.ui.value.chosen.map { it.label })
        p.confirm()
        assertEquals(listOf(listOf("club-day-story")), f.templates)
    }

    @Test
    fun `an unknown template can't be ticked`() = runBlocking {
        val p = poster(Fake({ teamInfo }))
        p.load(team)
        p.ask()
        p.toggle("nope")
        assertEquals(2, p.ui.value.checked.size)
    }

    @Test
    fun `boxes can't change while posting`() = runBlocking {
        val gate = CompletableDeferred<InstagramDayResult>()
        val p = InstagramDayPoster(get = { teamInfo }, post = { _, _ -> gate.await() }, now = { at })
        p.load(team)
        p.ask()
        val call = async { p.confirm() }
        yield()
        p.toggle("fest-conference-story")
        assertEquals(2, p.ui.value.checked.size)
        gate.complete(InstagramDayResult(listOf(InstagramDayPosted("fest-schedule-story", "m1"))))
        call.await()
    }

    @Test
    fun `a 400's detail shows as-is`() = runBlocking {
        val detail = "Unknown template: fest-x"
        val ui = posted(Fake({ teamInfo }, { throw http(400, """{"detail": "$detail"}""") }))
        assertEquals(Outcome.Failed(detail), ui.outcome)
    }

    @Test
    fun `subject is read from the server, null when it sends none`() = runBlocking {
        val p = poster(Fake({ teamInfo.copy(subject = "IFA U19 · HG") }))
        p.load(team)
        assertEquals("IFA U19 · HG", p.ui.value.info?.subject)
        val q = poster(Fake({ teamInfo }))
        q.load(team)
        assertNull(q.ui.value.info?.subject)
    }

    // ── Club vs team ─────────────────────────────────────────────────────────

    @Test
    fun `request carries templates only when given`() {
        assertNull(InstagramDay.request(team).templates)
        assertEquals(listOf("fest-schedule-story"), InstagramDay.request(team, listOf("fest-schedule-story")).templates)
    }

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

    // ── Preview anchor ───────────────────────────────────────────────────────

    private fun match(
        id: Int,
        home: Int,
        away: Int,
        homeClub: Int? = null,
        awayClub: Int? = null,
        age: Int = 3,
        date: String = "2026-12-05",
    ) = TournamentMatch(
        id = id,
        matchDate = date,
        ageGroup = AgeGroupDto(age),
        homeTeam = TeamRef(home),
        awayTeam = TeamRef(away),
        homeTeamClub = homeClub?.let { TeamClub(id = it) },
        awayTeamClub = awayClub?.let { TeamClub(id = it) },
    )

    @Test
    fun `the server's anchor wins over the rows on screen`() {
        val info = teamInfo.copy(anchor = InstagramDayAnchor(99, "away"))
        val rows = listOf(match(1, home = 12, away = 40))
        assertEquals(InstagramDayAnchor(99, "away"), InstagramDay.anchor(info, team, rows))
    }

    @Test
    fun `without one, a club's anchor is its first match that day, on its side`() {
        val rows = listOf(
            match(1, home = 20, away = 21, homeClub = 7, awayClub = 8, date = "2026-12-04"),
            match(2, home = 30, away = 31, homeClub = 8, awayClub = 5),
            match(3, home = 32, away = 33, homeClub = 5, awayClub = 8),
        )
        assertEquals(InstagramDayAnchor(2, "away"), InstagramDay.anchor(teamInfo, club, rows))
    }

    @Test
    fun `without one, a team's anchor is its first match at the age, on its side`() {
        val rows = listOf(
            match(1, home = 12, away = 40, age = 4),
            match(2, home = 41, away = 12, age = 3),
        )
        assertEquals(InstagramDayAnchor(2, "away"), InstagramDay.anchor(teamInfo, team, rows))
        assertEquals(InstagramDayAnchor(1, "home"), InstagramDay.anchor(teamInfo, team.copy(ageGroupId = null), rows))
    }

    @Test
    fun `no match on screen means no preview`() {
        assertNull(InstagramDay.anchor(teamInfo, club, emptyList()))
    }
}
