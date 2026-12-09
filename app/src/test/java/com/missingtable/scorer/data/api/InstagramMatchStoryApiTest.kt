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

/** SB-2100: method, path and shape of the Fest match Story calls (backend SB-2099). */
class InstagramMatchStoryApiTest {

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
    fun `GET asks for one mode`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"available":true,"posted_at":"2026-12-09T15:00:00Z"}"""))
        val info = api.instagramMatchStory(501, "result")
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("GET", r.method)
        assertEquals("/api/matches/501/instagram-story?mode=result", r.path)
        assertTrue(info.available)
        assertEquals("2026-12-09T15:00:00Z", info.postedAt)
    }

    @Test
    fun `GET defaults to not available`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        val info = api.instagramMatchStory(501, "preview")
        assertFalse(info.available)
        assertNull(info.postedAt)
    }

    @Test
    fun `POST sends the mode`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"media_id":"m1","posted_at":"2026-12-09T15:00:00Z"}"""))
        val result = api.postInstagramMatchStory(501, InstagramMatchStoryRequest("preview"))
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("POST", r.method)
        assertEquals("/api/matches/501/instagram-story", r.path)
        assertEquals("""{"mode":"preview"}""", r.body.readUtf8())
        assertEquals("2026-12-09T15:00:00Z", result.postedAt)
    }

    @Test
    fun `the Fest Story card is drawn in the chosen mode`() = runBlocking {
        server.enqueue(MockResponse().setBody("png"))
        api.shareCard(501, "fest", null, "result").use { it.bytes() }
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/api/matches/501/share-card?template=fest&mode=result", r.path)
    }
}
