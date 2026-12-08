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
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/** SB-2090: the brackets list, and one bracket's matches. */
class TournamentBracketsApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: MtApi
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(MtApi::class.java)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `lists brackets`() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"brackets":[{"age_group_id":3,"group":"GA Cup Qualifier Bracket C","rounds":["round_of_16","quarterfinal"],
                "first_round":"round_of_16","matches":12,"team_ids":[4,9]}]}""",
            ),
        )
        val b = api.tournamentBrackets(42).brackets.single()
        val r = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/api/tournaments/42/brackets", r.path)
        assertEquals(3, b.ageGroupId)
        assertEquals("GA Cup Qualifier Bracket C", b.group)
        assertEquals("round_of_16", b.firstRound)
        assertEquals(listOf(4, 9), b.teamIds)
    }

    @Test
    fun `one bracket's matches by age and group`() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"matches":[],"total":0}"""))
        api.tournamentMatches(42, ageGroupId = 3, group = "GA Cup Qualifier Bracket C", limit = 200)
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("3", url.queryParameter("age_group_id"))
        assertEquals("GA Cup Qualifier Bracket C", url.queryParameter("group"))
        assertEquals("200", url.queryParameter("limit"))
    }
}
