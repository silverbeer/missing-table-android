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

/**
 * SB-2119: method, path and shape of the final-score Instagram post (backend
 * SB-2038) and of Mark postponed, which the web sends as a PATCH.
 */
class InstagramFinalApiTest {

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

    @Test
    fun `GET reads the draft`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"match_id":501,"caption":"IFA 2–1 NEFC","hashtags":["ifa","u15"],"mentions":[],
                   "mentions_enabled":false,"max_hashtags":30,"templates":["fest-post","stadium"],"posted":false}"""
            )
        )
        val draft = api.instagramFinal(501)
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("GET", r.method)
        assertEquals("/api/matches/501/live/instagram-final", r.path)
        assertEquals("IFA 2–1 NEFC", draft.caption)
        assertEquals(listOf("ifa", "u15"), draft.hashtags)
        assertEquals(listOf("fest-post", "stadium"), draft.templates)
        assertEquals(30, draft.maxHashtags)
        assertFalse(draft.posted)
    }

    @Test
    fun `GET tolerates a sparse draft`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"caption":null}"""))
        val draft = api.instagramFinal(501)
        assertNull(draft.caption)
        assertTrue(draft.hashtags.isEmpty())
        assertEquals(30, draft.maxHashtags)
    }

    @Test
    fun `POST sends the approved hashtags`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"posted":true,"media_id":"m1"}"""))
        val result = api.postInstagramFinal(501, InstagramFinalRequest(listOf("ifa", "MLSNext")))
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("POST", r.method)
        assertEquals("/api/matches/501/live/instagram-final", r.path)
        assertEquals("""{"hashtags":["ifa","MLSNext"]}""", r.body.readUtf8())
        assertTrue(result.posted)
        assertEquals("m1", result.mediaId)
    }

    @Test
    fun `the live state carries instagram_final`() {
        val state = json.decodeFromString<LiveMatchState>(
            """{"match_id":501,"instagram_final":{"available":true,"posted":true}}"""
        )
        assertEquals(InstagramFinalState(available = true, posted = true), state.instagramFinal)
    }

    @Test
    fun `an older backend's live state has none`() {
        assertNull(json.decodeFromString<LiveMatchState>("""{"match_id":501}""").instagramFinal)
    }

    @Test
    fun `Mark postponed PATCHes only the status`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        api.patchMatch(501, MatchPatchRequest(matchStatus = "postponed"))
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("PATCH", r.method)
        assertEquals("/api/matches/501", r.path)
        assertEquals("""{"match_status":"postponed"}""", r.body.readUtf8())
    }

    @Test
    fun `a half-length correction never sends a status`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        api.patchMatch(501, MatchPatchRequest(halfDuration = 40))
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("""{"half_duration":40}""", r.body.readUtf8())
    }
}
