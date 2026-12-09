package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramConferenceDayInfo
import com.missingtable.scorer.data.api.InstagramConferenceDayRequest
import com.missingtable.scorer.data.api.InstagramConferenceTableInfo
import com.missingtable.scorer.data.api.InstagramConferenceTableRequest
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.ConferenceStory
import com.missingtable.scorer.ui.share.StoryCardSheet
import com.missingtable.scorer.ui.share.StoryPoster
import kotlin.coroutines.cancellation.CancellationException

// ── A conference's Fest day: schedule, then results (SB-2104, web SB-2102) ──

/** The day's poster: posted again as results come in. Each answer lands in [seen], for the sheet. */
internal fun conferenceDayPoster(
    api: MtApi,
    tournamentId: Int,
    seen: MutableMap<InstagramConferenceDayRequest, InstagramConferenceDayInfo>,
) = StoryPoster<InstagramConferenceDayRequest>(
    get = { k ->
        api.instagramConferenceDay(tournamentId, k.ageGroupId, k.stage, k.conferenceId, k.date, k.mode)
            .also { seen[k] = it }
            .let { StoryPoster.Info(it.available, it.lastPostedAt) }
    },
    post = { k -> api.postInstagramConferenceDay(tournamentId, k).postedAt },
    once = false,
)

/**
 * "Post to Instagram" for one age group + stage + conference on one day.
 * Shown only when the server offers the schedule or the results (admins).
 */
@Composable
internal fun ConferenceDayButton(
    api: MtApi,
    tournamentId: Int,
    ageGroupId: Int,
    stage: String,
    conferenceId: Int,
    date: String,
    modifier: Modifier = Modifier,
) {
    fun keyOf(mode: String) = InstagramConferenceDayRequest(ageGroupId, stage, conferenceId, date, mode)
    val seen = remember(tournamentId) { mutableStateMapOf<InstagramConferenceDayRequest, InstagramConferenceDayInfo>() }
    val poster = remember(api, tournamentId) { conferenceDayPoster(api, tournamentId, seen) }
    var offered by remember(ageGroupId, stage, conferenceId, date) { mutableStateOf<List<String>>(emptyList()) }
    var mode by remember(ageGroupId, stage, conferenceId, date) { mutableStateOf(ConferenceStory.SCHEDULE) }
    var open by remember { mutableStateOf(false) }

    LaunchedEffect(tournamentId, ageGroupId, stage, conferenceId, date) {
        offered = ConferenceStory.MODES.filter { m ->
            try {
                api.instagramConferenceDay(tournamentId, ageGroupId, stage, conferenceId, date, m)
                    .also { seen[keyOf(m)] = it }.available
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false // No button is the safe answer.
            }
        }
        mode = ConferenceStory.initialMode(offered)
    }
    if (offered.isEmpty()) return

    OutlinedButton(onClick = { open = true }, modifier = modifier.heightIn(min = 48.dp)) {
        Text("Post to Instagram")
    }
    if (!open) return
    val key = keyOf(mode)
    LaunchedEffect(poster, key) { poster.load(key) }
    val info = seen[key]
    StoryCardSheet(
        api = api,
        title = "Post to Instagram Story",
        subject = info?.subject,
        anchor = info?.anchor?.takeIf { info.available },
        template = ConferenceStory.DAY_TEMPLATE,
        mode = ConferenceStory.cardMode(mode),
        fileName = ConferenceStory.fileName(info?.subject, mode),
        poster = poster,
        confirmText = ConferenceStory.dayConfirm(mode),
        onDismiss = { open = false },
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ConferenceStory.MODES.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { mode = m },
                    enabled = m in offered,
                    shape = SegmentedButtonDefaults.itemShape(i, ConferenceStory.MODES.size),
                    label = { Text(ConferenceStory.label(m)) },
                )
            }
        }
    }
}

// ── A conference's cross-conference table (SB-2104, web SB-2103) ───────────

/** A table's poster: posted again as results come in. Each answer lands in [seen]. */
internal fun conferenceTablePoster(
    api: MtApi,
    tournamentId: Int,
    seen: MutableMap<InstagramConferenceTableRequest, InstagramConferenceTableInfo>,
) = StoryPoster<InstagramConferenceTableRequest>(
    get = { k ->
        api.instagramConferenceTable(tournamentId, k.conferenceId, k.ageGroupId)
            .also { seen[k] = it }
            .let { StoryPoster.Info(it.available, it.lastPostedAt) }
    },
    post = { k -> api.postInstagramConferenceTable(tournamentId, k).postedAt },
    once = false,
)

/**
 * "Post to Instagram" under the conference table: the table as shown (one
 * age group, or all ages), with a chosen conference lit. [conferences] are
 * the table's rows as (id, name); [initialConferenceId] leads.
 */
@Composable
internal fun ConferenceTableButton(
    api: MtApi,
    tournamentId: Int,
    ageGroupId: Int?,
    conferences: List<Pair<Int, String>>,
    initialConferenceId: Int?,
    modifier: Modifier = Modifier,
) {
    if (conferences.isEmpty()) return
    val seen = remember(tournamentId) { mutableStateMapOf<InstagramConferenceTableRequest, InstagramConferenceTableInfo>() }
    val poster = remember(api, tournamentId) { conferenceTablePoster(api, tournamentId, seen) }
    val ids = conferences.map { it.first }
    var conferenceId by remember(ageGroupId, ids) {
        mutableStateOf(ConferenceStory.initialConference(ids, initialConferenceId))
    }
    var offered by remember(ageGroupId, ids) { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }

    val key = InstagramConferenceTableRequest(conferenceId, ageGroupId)
    LaunchedEffect(poster, key) {
        poster.load(key)
        if (seen[key]?.available == true) offered = true
    }
    if (!offered) return

    OutlinedButton(onClick = { open = true }, modifier = modifier.heightIn(min = 48.dp)) {
        Text("Post to Instagram")
    }
    if (!open) return
    val info = seen[key]
    StoryCardSheet(
        api = api,
        title = "Post to Instagram Story",
        subject = info?.subject,
        anchor = info?.anchor?.takeIf { info.available },
        template = info?.template,
        mode = null,
        fileName = ConferenceStory.fileName(info?.subject, "table"),
        poster = poster,
        confirmText = "Post this table to the MissingTable Instagram Story?",
        onDismiss = { open = false },
    ) {
        Text("Conference to highlight")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            conferences.forEach { (id, name) ->
                FilterChip(selected = id == conferenceId, onClick = { conferenceId = id }, label = { Text(name) })
            }
        }
    }
}
