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

/** SB-2083: method, path and shape of the Match of the Day Story calls. */
class InstagramMotdApiTest {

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
    fun `GET reads available and posted_at`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"available":true,"posted_at":null}"""))
        val info = api.instagramMotdStory(501)
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("GET", r.method)
        assertEquals("/api/matches/501/instagram-motd-story", r.path)
        assertTrue(info.available)
        assertNull(info.postedAt)
    }

    @Test
    fun `GET keeps a blank posted_at as posted`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"available":true,"posted_at":""}"""))
        assertEquals("", api.instagramMotdStory(501).postedAt)
    }

    @Test
    fun `GET defaults to not available`() = runBlocking {
        server.enqueue(MockResponse().setBody("{}"))
        assertFalse(api.instagramMotdStory(501).available)
    }

    @Test
    fun `POST has no body and reads longer than the client's timeout`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("""{"media_id":"m1","posted_at":"2026-12-05T14:41:00Z"}""")
                .setBodyDelay(2, TimeUnit.SECONDS),
        )
        val result = api.postInstagramMotdStory(501)
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("POST", r.method)
        assertEquals("/api/matches/501/instagram-motd-story", r.path)
        assertNull(r.getHeader(ReadTimeout.HEADER))
        assertEquals("m1", result.mediaId)
        assertEquals("2026-12-05T14:41:00Z", result.postedAt)
    }
}
