package com.missingtable.scorer.domain

import com.missingtable.scorer.data.api.MatchSummary
import com.missingtable.scorer.data.api.TournamentMotd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SB-2009: which share cards a match gets, mirroring the web's share modal. */
class ShareCardsTest {

    private fun m(
        tournament: String? = null,
        round: String? = null,
        id: Int = 501,
        status: String? = null,
    ) = MatchSummary(
        id = id,
        matchStatus = status,
        matchDate = "2026-12-04",
        homeTeamId = 1,
        awayTeamId = 2,
        tournamentId = tournament?.let { 9 },
        tournamentName = tournament,
        tournamentRound = round,
    )

    private val fest = m("2026 MLS NEXT Fest", round = "group_stage")

    private fun values(list: List<ShareCards.Template>) = list.map { it.value }

    @Test fun `a Fest match gets only the Fest family`() {
        assertEquals(
            listOf("fest", "fest-post", "fest-schedule", "fest-schedule-story"),
            values(ShareCards.offered(fest)),
        )
    }

    @Test fun `the Match of the Day card only for the pick, and it leads`() {
        val offered = ShareCards.offered(fest, motdPick = true)
        assertEquals("fest-motd", offered.last().value)
        assertEquals(ShareCards.FEST_MOTD, ShareCards.initial(offered))
        assertEquals(ShareCards.FEST, ShareCards.initial(ShareCards.offered(fest)))
    }

    @Test fun `Fest is the web's test, any case`() {
        assertTrue(ShareCards.isFest(m("mls next FEST 2026")))
        assertFalse(ShareCards.isFest(m("GA Cup")))
        assertFalse(ShareCards.isFest(m(null)))
    }

    @Test fun `a knockout round gets the round cards, then Stadium`() {
        assertEquals(
            listOf("tournament-round", "team-path", "team-path-story", "stadium"),
            values(ShareCards.offered(m("GA Cup", round = "quarterfinal"))),
        )
        assertEquals(ShareCards.TOURNAMENT_ROUND, ShareCards.initial(ShareCards.offered(m("GA Cup", round = "final"))))
    }

    @Test fun `a league match gets Stadium`() {
        assertEquals(listOf("stadium"), values(ShareCards.offered(m())))
        assertEquals(listOf("stadium"), values(ShareCards.offered(m("GA Cup", round = " "))))
    }

    @Test fun `never offers a card that needs a photo or a blurb`() {
        val all = values(ShareCards.offered(fest, motdPick = true) + ShareCards.offered(m("GA Cup", round = "final")))
        listOf("fest-photo", "overlay", "split", "motw").forEach { assertFalse(it, it in all) }
    }

    @Test fun `is the pick when any pick is this match`() {
        val pick = TournamentMotd(match = m(id = 7))
        assertTrue(ShareCards.isMotdPick(listOf(TournamentMotd(match = m(id = 3)), pick), 7))
        assertFalse(ShareCards.isMotdPick(listOf(pick), 8))
        assertFalse(ShareCards.isMotdPick(emptyList(), 7))
    }

    @Test fun `team cards ask which side, match cards don't`() {
        assertTrue(ShareCards.FEST_SCHEDULE.teamCard)
        assertTrue(ShareCards.TEAM_PATH_STORY.teamCard)
        assertFalse(ShareCards.FEST_POST.teamCard)
    }

    @Test fun `file names carry the side only for team cards`() {
        assertEquals("mt-501-fest-post.png", ShareCards.fileName(501, ShareCards.FEST_POST, "away"))
        assertEquals("mt-501-fest-schedule-away.png", ShareCards.fileName(501, ShareCards.FEST_SCHEDULE, "away"))
    }

    @Test fun `the server's reason is read from a detail string only`() {
        assertEquals("team-card", ShareCards.reason("""{"detail":"team-card"}"""))
        assertNull(ShareCards.reason("""{"detail":[{"loc":["query","template"]}]}"""))
        assertNull(ShareCards.reason("<html>bad gateway</html>"))
        assertNull(ShareCards.reason(null))
    }

    @Test fun `failures say what happened`() {
        assertEquals("No matches found for this team yet.", ShareCards.failure(422, "team-card"))
        assertEquals("This card isn't offered for this match.", ShareCards.failure(422, "template-unavailable"))
        assertEquals("This card can't be drawn for this match.", ShareCards.failure(422, "match"))
        assertEquals("The card took too long to draw. Try again.", ShareCards.failure(504, null))
        assertEquals("Share cards are unavailable right now. Try again in a minute.", ShareCards.failure(503, null))
        assertEquals("Couldn't load the card. Check your connection and try again.", ShareCards.failure(null, null))
    }

    // ── The Fest Story card's mode (SB-2100) ────────────────────────────────

    @Test fun `a completed match opens on the result and can switch`() {
        val done = m("2026 MLS NEXT Fest", status = "completed")
        assertTrue(ShareCards.canPickMode(done))
        assertEquals(ShareCards.RESULT, ShareCards.initialMode(done))
    }

    @Test fun `a scheduled match is preview only`() {
        val later = m("2026 MLS NEXT Fest", status = "scheduled")
        assertFalse(ShareCards.canPickMode(later))
        assertEquals(ShareCards.PREVIEW, ShareCards.initialMode(later))
        // No status is not completed.
        assertEquals(ShareCards.PREVIEW, ShareCards.initialMode(fest))
    }
}
