package com.missingtable.scorer.data.api

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** SB-2104: method, path and shape of the conference Story calls (backend SB-2102, SB-2103). */
class InstagramConferenceApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: MtApi
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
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

    private fun taken() = server.takeRequest(5, TimeUnit.SECONDS)!!

    @Test
    fun `conference day GET asks for one choice and reads the anchor`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"available":true,"subject":"U15 · Showcase · Northeast HG · Sat Dec 5","last_posted_at":null,"anchor":{"match_id":701,"side":"away"}}"""
            )
        )
        val info = api.instagramConferenceDay(9, 3, "showcase", 11, "2026-12-05", "schedule")
        val r = taken()
        assertEquals("GET", r.method)
        assertEquals(
            "/api/tournaments/9/instagram-conference-day?age_group_id=3&stage=showcase&conference_id=11&date=2026-12-05&mode=schedule",
            r.path,
        )
        assertTrue(info.available)
        assertEquals(701, info.anchor?.matchId)
        assertEquals("away", info.anchor?.side)
        assertNull(info.lastPostedAt)
    }

    @Test
    fun `conference day POST sends the choice`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"media_id":"m1","posted_at":"2026-12-05T15:00:00Z"}"""))
        val out = api.postInstagramConferenceDay(9, InstagramConferenceDayRequest(3, "showcase", 11, "2026-12-05", "results"))
        val r = taken()
        assertEquals("POST", r.method)
        assertEquals("/api/tournaments/9/instagram-conference-day", r.path)
        assertEquals(
            """{"age_group_id":3,"stage":"showcase","conference_id":11,"date":"2026-12-05","mode":"results"}""",
            r.body.readUtf8(),
        )
        assertEquals("2026-12-05T15:00:00Z", out.postedAt)
    }

    @Test
    fun `conference table GET for all ages sends no age group`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"available":true,"subject":"Northeast HG · All ages","template":"fest-conference-all-story","last_posted_at":null,"anchor":{"match_id":701,"side":"home"}}"""
            )
        )
        val info = api.instagramConferenceTable(9, 11, null)
        assertEquals("/api/tournaments/9/instagram-conference-table?conference_id=11", taken().path)
        assertEquals("fest-conference-all-story", info.template)
    }

    @Test
    fun `conference table POST leaves out an absent age group`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"media_id":"m1","posted_at":"2026-12-05T15:00:00Z"}"""))
        api.postInstagramConferenceTable(9, InstagramConferenceTableRequest(11, null))
        assertEquals("""{"conference_id":11}""", taken().body.readUtf8())
        server.enqueue(MockResponse().setBody("{}"))
        api.postInstagramConferenceTable(9, InstagramConferenceTableRequest(11, 3))
        assertEquals("""{"conference_id":11,"age_group_id":3}""", taken().body.readUtf8())
    }

    @Test
    fun `unavailable defaults`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        val info = api.instagramConferenceDay(9, 3, "showcase", 11, "2026-12-05", "results")
        assertFalse(info.available)
        assertNull(info.anchor)
    }
}
