package com.missingtable.scorer.data.api

import com.missingtable.scorer.domain.InstagramDay
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** SB-2023: method, path, query and body for the Fest day Instagram calls. */
class InstagramDayApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: MtApi
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        // The app's own client shape: a short read timeout, ReadTimeout on top.
        val client = OkHttpClient.Builder()
            .addInterceptor(ReadTimeout)
            .readTimeout(1, TimeUnit.SECONDS)
            .build()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MtApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun taken(): RecordedRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

    private suspend fun get(s: InstagramDay.Subject): InstagramDayInfo {
        val r = InstagramDay.request(s)
        return api.instagramDay(9, r.clubId, r.date, r.teamId, r.ageGroupId)
    }

    @Test
    fun `club GET asks by club and date`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"available": true, "stories": [{"template": "club-day-story", "label": "Club day"}], "last_posted_at": null}"""
            )
        )
        val info = get(InstagramDay.Subject.Club(5, "2026-12-05"))
        val req = taken()
        assertEquals("GET", req.method)
        assertEquals("/api/tournaments/9/instagram-day?club_id=5&date=2026-12-05", req.path)
        assertTrue(info.available)
        assertEquals(listOf("Club day"), info.stories.map { it.label })
        assertNull(info.lastPostedAt)
    }

    @Test
    fun `GET reads the anchor when the backend sends it`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"available": true, "stories": [{"template": "club-day-story", "label": "Club day"}], "last_posted_at": null, "anchor": {"match_id": 77, "side": "away"}}"""
            )
        )
        val info = get(InstagramDay.Subject.Club(5, "2026-12-05"))
        assertEquals(InstagramDayAnchor(77, "away"), info.anchor)
    }

    @Test
    fun `preview fetches the share card the server posts from`() = runBlocking {
        server.enqueue(MockResponse().setBody("png"))
        api.shareCard(77, "club-day-story", "away").use { it.bytes() }
        assertEquals("/api/matches/77/share-card?template=club-day-story&side=away", taken().path)
    }

    @Test
    fun `team GET asks by team and age group`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"available": false, "stories": [], "last_posted_at": null}"""))
        get(InstagramDay.Subject.Team(12, 3))
        assertEquals("/api/tournaments/9/instagram-day?team_id=12&age_group_id=3", taken().path)
    }

    @Test
    fun `club POST body is club_id and date only`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"posted": [{"template": "club-day-story", "media_id": "m1"}], "incomplete": false}"""))
        val result = api.postInstagramDay(9, InstagramDay.request(InstagramDay.Subject.Club(5, "2026-12-05")))
        val req = taken()
        assertEquals("POST", req.method)
        assertEquals("/api/tournaments/9/instagram-day", req.path)
        val body = json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals(setOf("club_id", "date"), body.keys)
        assertEquals(5, body.getValue("club_id").jsonPrimitive.int)
        assertEquals("2026-12-05", body.getValue("date").jsonPrimitive.content)
        assertEquals("m1", result.posted.single().mediaId)
    }

    @Test
    fun `team POST body is team_id and age_group_id only`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"posted": [], "incomplete": true}"""))
        api.postInstagramDay(9, InstagramDay.request(InstagramDay.Subject.Team(12, 3)))
        val body = json.parseToJsonElement(taken().body.readUtf8()).jsonObject
        assertEquals(setOf("team_id", "age_group_id"), body.keys)
    }

    @Test
    fun `GET reads the subject, and its absence`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"available": true, "stories": [], "subject": "IFA · Sat Dec 5"}"""))
        assertEquals("IFA · Sat Dec 5", get(InstagramDay.Subject.Club(5, "2026-12-05")).subject)
        server.enqueue(MockResponse().setBody("""{"available": true, "stories": [], "subject": null}"""))
        assertNull(get(InstagramDay.Subject.Club(5, "2026-12-05")).subject)
    }

    @Test
    fun `POST sends the chosen templates`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"posted": [{"template": "fest-schedule-story", "media_id": "m1"}]}"""))
        api.postInstagramDay(9, InstagramDay.request(InstagramDay.Subject.Team(12, 3), listOf("fest-schedule-story")))
        val body = json.parseToJsonElement(taken().body.readUtf8()).jsonObject
        assertEquals(setOf("team_id", "age_group_id", "templates"), body.keys)
        assertEquals("""["fest-schedule-story"]""", body.getValue("templates").toString())
    }

    @Test
    fun `POST waits past the client's usual read timeout, and the header stays home`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("""{"posted": [], "incomplete": false}""")
                .setHeadersDelay(2, TimeUnit.SECONDS)
        )
        api.postInstagramDay(9, InstagramDay.request(InstagramDay.Subject.Club(5, "2026-12-05")))
        assertNull(taken().getHeader(ReadTimeout.HEADER))
    }
}
