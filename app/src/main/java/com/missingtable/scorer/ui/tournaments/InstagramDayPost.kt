package com.missingtable.scorer.ui.tournaments

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramDayAnchor
import com.missingtable.scorer.data.api.InstagramDayInfo
import com.missingtable.scorer.data.api.InstagramDayResult
import com.missingtable.scorer.data.api.InstagramDayStory
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.data.api.TournamentMatch
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.domain.ShareCards
import com.missingtable.scorer.ui.common.PrimaryButton
import com.missingtable.scorer.ui.theme.StatusColors
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * The Fest screen's "Post to Instagram" (SB-2023, SB-2027). Online only:
 * [post] goes straight to the server and never through the offline
 * SyncEngine, and a failure is shown, not retried. Separate from the
 * live-scoring Stories switch (SB-2022).
 *
 * The sheet runs the whole post: preview, posting, then the outcome. It
 * stays open until the person closes it, so a post is never a silent one.
 */
class InstagramDayPoster(
    private val get: suspend (InstagramDay.Subject) -> InstagramDayInfo,
    /** Posts the chosen templates, in the GET's order (SB-2032). */
    private val post: suspend (InstagramDay.Subject, List<String>) -> InstagramDayResult,
    private val now: () -> Instant = Instant::now,
) {
    /** What happened to the last post. */
    sealed interface Outcome {
        /** Instagram took [posted] (labels, in order); [incomplete] when some did not. */
        data class Posted(val at: Instant, val posted: List<String>, val incomplete: Boolean) : Outcome

        /** Nothing posted, or no answer: [mayHavePosted] after a timeout. */
        data class Failed(val message: String, val mayHavePosted: Boolean = false) : Outcome
    }

    data class Ui(
        /** What would post; null hides the button. */
        val info: InstagramDayInfo? = null,
        val sheetOpen: Boolean = false,
        val posting: Boolean = false,
        val outcome: Outcome? = null,
        /** The templates ticked in the sheet: all of them each time it opens. */
        val checked: Set<String> = emptySet(),
    ) {
        /** The ticked Stories, in the server's order. */
        val chosen: List<InstagramDayStory>
            get() = info?.stories.orEmpty().filter { it.template in checked }

        /** A box per Story only when there is a choice to make. */
        val choosable: Boolean get() = (info?.stories?.size ?: 0) >= 2
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private var subject: InstagramDay.Subject? = null

    /** Ask the server what [s] would post. Any error hides the button. */
    suspend fun load(s: InstagramDay.Subject) {
        if (s != subject) {
            subject = s
            _ui.value = Ui()
        }
        val info = try {
            get(s).takeIf { it.available && it.stories.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        // The day, club, team or age changed while this was in flight.
        if (s != subject) return
        _ui.update { it.copy(info = info, sheetOpen = it.sheetOpen && info != null) }
    }

    /** Open the sheet on the preview. Nothing posts until [confirm]. */
    fun ask() {
        _ui.update {
            val info = it.info
            if (info != null && !it.posting) {
                it.copy(sheetOpen = true, outcome = null, checked = info.stories.map { s -> s.template }.toSet())
            } else {
                it
            }
        }
    }

    /** Tick or untick one Story. Not while posting or after the outcome. */
    fun toggle(template: String) {
        _ui.update {
            if (!it.sheetOpen || it.posting || it.outcome != null || !it.choosable) return@update it
            if (it.info?.stories?.none { s -> s.template == template } != false) return@update it
            it.copy(checked = if (template in it.checked) it.checked - template else it.checked + template)
        }
    }

    /** Cancel or Done. Not while posting: the result must be seen. */
    fun close() {
        _ui.update { if (it.posting) it else it.copy(sheetOpen = false, outcome = null) }
    }

    /** Post, after the person confirmed in the sheet. */
    suspend fun confirm() {
        val s = subject ?: return
        val start = _ui.value
        val info = start.info ?: return
        if (!start.sheetOpen || start.posting || start.outcome != null) return
        val templates = start.chosen.map { it.template }
        if (templates.isEmpty()) return
        _ui.update { it.copy(posting = true) }
        val outcome: Outcome = try {
            val result = post(s, templates)
            if (result.posted.isEmpty()) {
                Outcome.Failed(InstagramDay.failure(null))
            } else {
                Outcome.Posted(now(), labels(info.stories, result), result.incomplete)
            }
        } catch (e: CancellationException) {
            _ui.update { it.copy(posting = false) }
            throw e
        } catch (e: HttpException) {
            Outcome.Failed(InstagramDay.failure(ShareCards.reason(e.response()?.errorBody()?.string())))
        } catch (e: InterruptedIOException) {
            Outcome.Failed(InstagramDay.TIMED_OUT, mayHavePosted = true)
        } catch (e: IOException) {
            Outcome.Failed(InstagramDay.OFFLINE)
        } catch (e: Exception) {
            Outcome.Failed(InstagramDay.failure(null))
        }
        if (s != subject) {
            _ui.update { it.copy(posting = false) }
            return
        }
        _ui.update { u ->
            u.copy(
                posting = false,
                outcome = outcome,
                info = if (outcome is Outcome.Posted) u.info?.copy(lastPostedAt = outcome.at.toString()) else u.info,
            )
        }
    }

    private fun labels(stories: List<InstagramDayStory>, result: InstagramDayResult): List<String> =
        result.posted.map { p -> stories.firstOrNull { it.template == p.template }?.label ?: p.template }
}

/**
 * "Post to Instagram" for [subject], shown only when the server says this
 * viewer may post it. Re-asks whenever the subject changes. [matches] are
 * the rows on screen, for the preview's anchor when the server sends none.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InstagramDayButton(
    api: MtApi,
    tournamentId: Int,
    subject: InstagramDay.Subject,
    matches: List<TournamentMatch>,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val poster = remember(tournamentId) {
        InstagramDayPoster(
            get = { s ->
                val r = InstagramDay.request(s)
                api.instagramDay(tournamentId, r.clubId, r.date, r.teamId, r.ageGroupId)
            },
            post = { s, templates -> api.postInstagramDay(tournamentId, InstagramDay.request(s, templates)) },
        )
    }
    val scope = rememberCoroutineScope()
    val ui by poster.ui.collectAsState()
    LaunchedEffect(poster, subject) { poster.load(subject) }

    val info = ui.info ?: return
    OutlinedButton(onClick = poster::ask, enabled = !ui.posting, modifier = modifier) {
        if (ui.posting) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text("Posting…")
        } else {
            Text(InstagramDay.buttonLabel(info.lastPostedAt, zone))
        }
    }

    if (!ui.sheetOpen) return
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Posting can't be swiped away: the outcome must be seen.
        confirmValueChange = { !poster.ui.value.posting },
    )
    ModalBottomSheet(onDismissRequest = poster::close, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (val outcome = ui.outcome) {
                null -> PreviewAndPost(
                    api = api,
                    info = info,
                    ui = ui,
                    onToggle = poster::toggle,
                    anchor = InstagramDay.anchor(info, subject, matches),
                    posting = ui.posting,
                    zone = zone,
                    onCancel = poster::close,
                    onPost = { scope.launch { poster.confirm() } },
                )
                else -> OutcomeView(outcome, total = ui.chosen.size, zone = zone, onDone = poster::close)
            }
        }
    }
}

@Composable
private fun PreviewAndPost(
    api: MtApi,
    info: InstagramDayInfo,
    ui: InstagramDayPoster.Ui,
    onToggle: (String) -> Unit,
    anchor: InstagramDayAnchor?,
    posting: Boolean,
    zone: ZoneId,
    onCancel: () -> Unit,
    onPost: () -> Unit,
) {
    val n = info.stories.size
    val chosen = ui.chosen.size
    info.subject?.takeIf { it.isNotBlank() }?.let {
        Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    Text("Post to Instagram", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text("Posts publicly to ${InstagramDay.ACCOUNT} Stories.")
    InstagramDay.clock(info.lastPostedAt, zone)?.let {
        Text("Last posted $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    val pager = rememberPagerState(pageCount = { n })
    // Drawn cards by template, kept while the sheet is open.
    val cards = remember(anchor) { mutableStateMapOf<String, ByteArray>() }
    HorizontalPager(pager, modifier = Modifier.fillMaxWidth().height(420.dp)) { page ->
        val story = info.stories[page]
        StoryPreview(api, anchor, story, cards)
    }
    Text(
        "${pager.currentPage + 1} of $n · ${info.stories.getOrNull(pager.currentPage)?.label.orEmpty()}",
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )

    if (ui.choosable) {
        Column {
            info.stories.forEach { story ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().toggleable(
                        value = story.template in ui.checked,
                        enabled = !posting,
                        role = Role.Checkbox,
                        onValueChange = { onToggle(story.template) },
                    ),
                ) {
                    Checkbox(checked = story.template in ui.checked, onCheckedChange = null, enabled = !posting)
                    Spacer(Modifier.width(8.dp))
                    Text(story.label)
                }
            }
        }
    }

    if (posting) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(
            InstagramDay.postingLabel(chosen) + " This takes up to 30 seconds.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onCancel, enabled = !posting) { Text("Cancel") }
        Spacer(Modifier.width(8.dp))
        PrimaryButton(
            if (chosen > 0) InstagramDay.postLabel(chosen) else "Choose a Story to post",
            onClick = onPost,
            enabled = !posting && chosen > 0,
        )
    }
}

/** One Story as the server will draw it: the same share-card call it posts from. */
@Composable
private fun StoryPreview(
    api: MtApi,
    anchor: InstagramDayAnchor?,
    story: InstagramDayStory,
    cards: MutableMap<String, ByteArray>,
) {
    var attempt by remember(story.template) { mutableIntStateOf(0) }
    var error by remember(story.template, anchor) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    LaunchedEffect(anchor, story.template, attempt) {
        if (anchor == null || cards.containsKey(story.template)) return@LaunchedEffect
        error = null
        try {
            cards[story.template] = api.shareCard(anchor.matchId, story.template, anchor.side).use { it.bytes() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = "Couldn't draw this preview."
        }
    }
    val png = cards[story.template]
    val bitmap = remember(png) { png?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
        when {
            bitmap != null -> Image(
                bitmap,
                contentDescription = "${story.label} Story",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(420.dp),
            )
            anchor == null -> Text(
                "No preview for ${story.label}.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { attempt++ }) { Text("Try again") }
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Text(
                    "Drawing ${story.label}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun OutcomeView(
    outcome: InstagramDayPoster.Outcome,
    total: Int,
    zone: ZoneId,
    onDone: () -> Unit,
) {
    val uri = LocalUriHandler.current
    val (icon, tint, title) = when (outcome) {
        is InstagramDayPoster.Outcome.Posted -> if (outcome.incomplete) {
            Triple(Icons.Filled.WarningAmber, MaterialTheme.colorScheme.error, InstagramDay.incompleteTitle(outcome.posted.size))
        } else {
            Triple(Icons.Filled.CheckCircle, StatusColors.online, InstagramDay.postedTitle(outcome.at, zone))
        }
        is InstagramDayPoster.Outcome.Failed -> Triple(
            if (outcome.mayHavePosted) Icons.Filled.WarningAmber else Icons.Filled.ErrorOutline,
            MaterialTheme.colorScheme.error,
            outcome.message,
        )
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(56.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (outcome is InstagramDayPoster.Outcome.Posted) {
        outcome.posted.forEach { label ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Posted", tint = StatusColors.online, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(label)
            }
        }
        if (outcome.incomplete) {
            Text(
                "${total - outcome.posted.size} did not post. Post again in 10 minutes to retry the day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val showView = outcome is InstagramDayPoster.Outcome.Posted ||
        (outcome as? InstagramDayPoster.Outcome.Failed)?.mayHavePosted == true
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
        if (showView) {
            TextButton(onClick = { runCatching { uri.openUri(InstagramDay.STORIES_URL) } }) { Text("View on Instagram") }
            Spacer(Modifier.width(8.dp))
        }
        PrimaryButton("Done", onClick = onDone)
    }
}
