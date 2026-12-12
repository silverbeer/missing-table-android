package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.InstagramFinalDraft
import com.missingtable.scorer.data.api.InstagramFinalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-2119: the final-score post's rules, as the web's instagramCaption.js has them. */
class InstagramFinalTest {

    // ── Hashtags ─────────────────────────────────────────────────────────────

    @Test
    fun `commas and spaces split, the hash is optional, duplicates keep the first spelling`() {
        val parsed = InstagramFinal.parseHashtags("#ifa, MLSNext ifa  ##U15")
        assertEquals(listOf("ifa", "MLSNext", "U15"), parsed.tags)
        assertNull(parsed.error)
    }

    @Test
    fun `blank text is no hashtags, not an error`() {
        assertEquals(InstagramFinal.Hashtags(emptyList()), InstagramFinal.parseHashtags("  "))
        assertEquals(InstagramFinal.Hashtags(emptyList()), InstagramFinal.parseHashtags(null))
    }

    @Test
    fun `a tag with punctuation is refused, naming it`() {
        val parsed = InstagramFinal.parseHashtags("#ok #not-ok #later")
        assertEquals("#not-ok: letters, digits and _ only.", parsed.error)
        assertEquals(listOf("ok"), parsed.tags)
    }

    @Test
    fun `more than the limit is refused`() {
        val parsed = InstagramFinal.parseHashtags("a b c", max = 2)
        assertEquals("At most 2 hashtags.", parsed.error)
    }

    @Test
    fun `the server's suggestion becomes editable text`() {
        assertEquals("#ifa #MLSNext", InstagramFinal.hashtagText(listOf("ifa", "MLSNext")))
        assertEquals("", InstagramFinal.hashtagText(emptyList()))
    }

    // ── Caption ──────────────────────────────────────────────────────────────

    private val draft = InstagramFinalDraft(caption = "IFA 2–1 NEFC\nmissingtable.com")

    @Test
    fun `caption alone when there is nothing to add`() {
        assertEquals("IFA 2–1 NEFC\nmissingtable.com", InstagramFinal.caption(draft, emptyList()))
    }

    @Test
    fun `hashtags after a blank line`() {
        assertEquals(
            "IFA 2–1 NEFC\nmissingtable.com\n\n#ifa #u15",
            InstagramFinal.caption(draft, listOf("ifa", "u15")),
        )
    }

    @Test
    fun `mentions, when on, come before the hashtags`() {
        assertEquals(
            "IFA 2–1 NEFC\nmissingtable.com\n\n@ifa_academy\n#ifa",
            InstagramFinal.caption(draft.copy(mentions = listOf("ifa_academy")), listOf("ifa")),
        )
    }

    @Test
    fun `no draft is an empty caption`() {
        assertEquals("", InstagramFinal.caption(null, emptyList()))
    }

    // ── When it is offered ───────────────────────────────────────────────────

    private val available = InstagramFinalState(available = true)

    @Test
    fun `offered once the match has ended`() {
        assertTrue(InstagramFinal.offered(available, "2026-12-12T15:00:00Z", "live"))
        assertTrue(InstagramFinal.offered(available, null, "completed"))
        assertTrue(InstagramFinal.offered(available, null, "forfeit"))
    }

    @Test
    fun `not before full time`() {
        assertFalse(InstagramFinal.offered(available, null, "live"))
        assertFalse(InstagramFinal.offered(available, null, "scheduled"))
    }

    @Test
    fun `not once it posted, and never to a scorer who may not post`() {
        assertFalse(InstagramFinal.offered(available.copy(posted = true), null, "completed"))
        assertFalse(InstagramFinal.offered(InstagramFinalState(available = false), null, "completed"))
        // An older backend sends nothing.
        assertFalse(InstagramFinal.offered(null, null, "completed"))
    }

    // ── Failures ─────────────────────────────────────────────────────────────

    @Test
    fun `the server's detail wins`() {
        assertEquals("This match is already on Instagram.", InstagramFinal.failure(409, "This match is already on Instagram."))
        assertEquals("Bad tag", InstagramFinal.failure(422, "Bad tag"))
    }

    @Test
    fun `a plain message without one`() {
        assertEquals("This match is already on Instagram.", InstagramFinal.failure(409, null))
        assertEquals("Instagram did not accept the post.", InstagramFinal.failure(502, " "))
        assertEquals("Instagram did not accept the post.", InstagramFinal.failure(null, null))
    }
}
