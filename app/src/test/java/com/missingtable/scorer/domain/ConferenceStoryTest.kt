package com.missingtable.scorer.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** SB-2104: the choices behind the conference Story posts. */
class ConferenceStoryTest {

    @Test fun `results lead once offered, else the schedule`() {
        assertEquals(ConferenceStory.RESULTS, ConferenceStory.initialMode(listOf("schedule", "results")))
        assertEquals(ConferenceStory.SCHEDULE, ConferenceStory.initialMode(listOf("schedule")))
        assertEquals(ConferenceStory.SCHEDULE, ConferenceStory.initialMode(emptyList()))
    }

    @Test fun `the admin's words map to the card's modes`() {
        assertEquals("preview", ConferenceStory.cardMode(ConferenceStory.SCHEDULE))
        assertEquals("result", ConferenceStory.cardMode(ConferenceStory.RESULTS))
    }

    @Test fun `the page's conference leads when it is in the table`() {
        assertEquals(11, ConferenceStory.initialConference(listOf(4, 11), 11))
        assertEquals(4, ConferenceStory.initialConference(listOf(4, 11), 99))
        assertEquals(4, ConferenceStory.initialConference(listOf(4, 11), null))
    }

    @Test fun `file names come from the subject`() {
        assertEquals(
            "u15-showcase-northeast-hg-sat-dec-5-schedule.png",
            ConferenceStory.fileName("U15 · Showcase · Northeast HG · Sat Dec 5", "schedule"),
        )
        assertEquals("conference-table.png", ConferenceStory.fileName(null, "table"))
    }

    @Test fun `the confirm names the moment`() {
        assertEquals(
            "Post the results to the MissingTable Instagram Story?",
            ConferenceStory.dayConfirm(ConferenceStory.RESULTS),
        )
    }
}
