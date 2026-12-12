package com.missingtable.scorer.ui.live

import com.missingtable.scorer.data.api.InstagramFinalDraft
import com.missingtable.scorer.data.api.InstagramFinalResult
import com.missingtable.scorer.domain.InstagramFinal
import java.io.IOException
import java.net.SocketTimeoutException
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

/** SB-2119: the final-score post's preview sheet, as the web's InstagramFinalSheet behaves. */
class InstagramFinalPosterTest {

    private val draft = InstagramFinalDraft(
        matchId = 501,
        caption = "IFA 2–1 NEFC",
        hashtags = listOf("ifa", "u15"),
        templates = listOf("fest-post", "stadium"),
    )

    private class Fake(
        var draft: () -> InstagramFinalDraft,
        var result: () -> InstagramFinalResult = { InstagramFinalResult(posted = true, mediaId = "m1") },
    ) {
        val posts = mutableListOf<List<String>>()
    }

    private fun poster(f: Fake) = InstagramFinalPoster(
        get = { f.draft() },
        publish = { tags -> f.posts += tags; f.result() },
    )

    private fun http(code: Int, body: String) =
        HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    @Test
    fun `opening loads the draft and offers its hashtags to edit`() = runBlocking {
        val p = poster(Fake({ draft }))
        p.open()
        val ui = p.ui.value
        assertTrue(ui.open)
        assertFalse(ui.loading)
        assertEquals(draft, ui.draft)
        assertEquals("#ifa #u15", ui.hashtagText)
        assertEquals("IFA 2–1 NEFC\n\n#ifa #u15", ui.caption)
    }

    @Test
    fun `a draft that already posted opens on posted`() = runBlocking {
        val p = poster(Fake({ draft.copy(posted = true) }))
        p.open()
        assertTrue(p.ui.value.posted)
        assertFalse(p.ui.value.canPost(cardReady = true))
    }

    @Test
    fun `a failed load says so`() = runBlocking {
        val p = poster(Fake({ throw http(403, """{"detail":"Instagram posting is not available for this account"}""") }))
        p.open()
        assertNull(p.ui.value.draft)
        assertEquals("Instagram posting is not available for this account", p.ui.value.error)
    }

    @Test
    fun `a dropped connection while loading`() = runBlocking {
        val p = poster(Fake({ throw IOException("offline") }))
        p.open()
        assertEquals(InstagramFinal.LOAD_FAILED, p.ui.value.error)
    }

    @Test
    fun `nothing posts until the card is drawn`() = runBlocking {
        val f = Fake({ draft })
        val p = poster(f)
        p.open()
        assertFalse(p.post(cardReady = false))
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `posts the hashtags as edited`() = runBlocking {
        val f = Fake({ draft })
        val p = poster(f)
        p.open()
        p.edit("#ifa, MLSNext ifa")
        assertEquals("IFA 2–1 NEFC\n\n#ifa #MLSNext", p.ui.value.caption)
        assertTrue(p.post(cardReady = true))
        assertEquals(listOf(listOf("ifa", "MLSNext")), f.posts)
        assertTrue(p.ui.value.posted)
        assertFalse(p.ui.value.posting)
    }

    @Test
    fun `a bad hashtag blocks Post and drops the tags from the caption`() = runBlocking {
        val f = Fake({ draft })
        val p = poster(f)
        p.open()
        p.edit("#ifa #u-15")
        assertEquals("#u-15: letters, digits and _ only.", p.ui.value.hashtags.error)
        assertEquals("IFA 2–1 NEFC", p.ui.value.caption)
        assertFalse(p.post(cardReady = true))
        assertTrue(f.posts.isEmpty())
    }

    @Test
    fun `already posted elsewhere shows the server's words`() = runBlocking {
        val f = Fake({ draft }, result = { throw http(409, """{"detail":"This match is already on Instagram."}""") })
        val p = poster(f)
        p.open()
        assertFalse(p.post(cardReady = true))
        assertEquals("This match is already on Instagram.", p.ui.value.error)
        assertFalse(p.ui.value.posted)
    }

    @Test
    fun `a timeout may still have posted`() = runBlocking {
        val p = poster(Fake({ draft }, result = { throw SocketTimeoutException() }))
        p.open()
        p.post(cardReady = true)
        assertEquals(InstagramFinal.TIMED_OUT, p.ui.value.error)
    }

    @Test
    fun `offline posts nothing`() = runBlocking {
        val p = poster(Fake({ draft }, result = { throw IOException("offline") }))
        p.open()
        p.post(cardReady = true)
        assertEquals(InstagramFinal.OFFLINE, p.ui.value.error)
    }

    @Test
    fun `no edits after it posted`() = runBlocking {
        val p = poster(Fake({ draft }))
        p.open()
        p.post(cardReady = true)
        p.edit("#other")
        assertEquals("#ifa #u15", p.ui.value.hashtagText)
    }

    @Test
    fun `close hides the sheet`() = runBlocking {
        val p = poster(Fake({ draft }))
        p.open()
        p.close()
        assertFalse(p.ui.value.open)
    }

    // ── The card ─────────────────────────────────────────────────────────────

    @Test
    fun `the first template that draws is the card`() = runBlocking {
        val tried = mutableListOf<String>()
        val card = InstagramFinalPoster.drawCard(listOf("fest-post", "stadium")) { t ->
            tried += t
            if (t == "fest-post") throw http(422, """{"detail":"template-unavailable"}""")
            byteArrayOf(1, 2)
        }
        assertEquals(listOf("fest-post", "stadium"), tried)
        assertEquals("stadium", (card as InstagramFinalPoster.Card.Drawn).template)
    }

    @Test
    fun `every template refused is no card`() = runBlocking {
        val card = InstagramFinalPoster.drawCard(listOf("fest-post")) { throw http(422, "{}") }
        assertEquals(InstagramFinalPoster.Card.None, card)
    }

    @Test
    fun `a renderer failure stops at once`() = runBlocking {
        val tried = mutableListOf<String>()
        val card = InstagramFinalPoster.drawCard(listOf("fest-post", "stadium")) { t ->
            tried += t
            throw http(503, "{}")
        }
        assertEquals(listOf("fest-post"), tried)
        assertEquals(InstagramFinalPoster.Card.Failed, card)
    }

    @Test
    fun `no templates is a failure, not a blank card`() = runBlocking {
        assertEquals(InstagramFinalPoster.Card.Failed, InstagramFinalPoster.drawCard(emptyList()) { byteArrayOf() })
    }
}
