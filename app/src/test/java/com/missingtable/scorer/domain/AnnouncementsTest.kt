package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.TournamentSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-1982: the android port of web useTournamentAnnouncements.spec.js. */
class AnnouncementsTest {

    @Test fun `lines drop blanks and trim`() {
        assertEquals(listOf("One", "Two"), Announcements.lines("  One \n\n Two\n  "))
        assertTrue(Announcements.lines(null).isEmpty())
    }

    @Test fun `pick is one line by the launch seed, null when none`() {
        val text = "A\nB\nC"
        assertEquals("A", Announcements.pick(text, seed = 0.0))
        assertEquals("B", Announcements.pick(text, seed = 0.5))
        assertEquals("C", Announcements.pick(text, seed = 0.9999))
        assertEquals("Solo", Announcements.pick("Solo", seed = 0.7))
        assertNull(Announcements.pick(" \n ", seed = 0.2))
        assertNull(Announcements.pick(null, seed = 0.2))
    }

    @Test fun `hash matches the web's djb2 base 36`() {
        // Same values as web hashText(): djb2 over UTF-16 code units, unsigned, base 36.
        assertEquals("45h", Announcements.hash(""))
        assertEquals("3772q3", Announcements.hash("abc"))
        // Long enough to overflow Int: the wrap must match JS `| 0`.
        assertEquals("1w7wyxf", Announcements.hash("Every MLS NEXT Fest match scored live\nScores in 60s"))
    }

    @Test fun `key hashes the whole text so editing any line is news`() {
        val t = TournamentSummary(id = 9, announcement = "A\nB")
        val edited = t.copy(announcement = "A\nB2")
        assertTrue(Announcements.key(t)!!.startsWith("9:"))
        assertTrue(Announcements.key(t) != Announcements.key(edited))
        assertEquals(Announcements.key(t), Announcements.key(t.copy(announcement = " A \n\nB ")))
        assertNull(Announcements.key(t.copy(announcement = null)))
    }

    @Test fun `only active tournaments count, and seen silences the dot`() {
        val list = listOf(
            TournamentSummary(id = 1, announcement = "Live"),
            TournamentSummary(id = 2, announcement = "Old", isActive = false),
            TournamentSummary(id = 3),
        )
        val current = Announcements.currentKeys(list)
        assertEquals(1, current.size)
        assertTrue(Announcements.hasUnseen(current, emptySet()))
        val seen = Announcements.markSeen(emptyList(), current)
        assertFalse(Announcements.hasUnseen(current, seen.toSet()))
    }

    @Test fun `markSeen keeps newest last and caps the list`() {
        val old = (1..Announcements.MAX_SEEN).map { "$it:x" }
        val out = Announcements.markSeen(old, listOf("1:x", "new:y"))
        assertEquals(Announcements.MAX_SEEN, out.size)
        assertEquals(listOf("1:x", "new:y"), out.takeLast(2))
        assertFalse("2:x" in out)
    }
}
