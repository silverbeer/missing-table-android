package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramDayInfo
import com.missingtable.scorer.data.api.InstagramDayResult
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.InstagramDay
import com.missingtable.scorer.domain.ShareCards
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
 * The Fest screen's "Post to Instagram" (SB-2023). Online only: [post] goes
 * straight to the server and never through the offline SyncEngine, and a
 * failure is shown, not retried. Separate from the live-scoring Stories
 * switch (SB-2022).
 */
class InstagramDayPoster(
    private val get: suspend (InstagramDay.Subject) -> InstagramDayInfo,
    private val post: suspend (InstagramDay.Subject) -> InstagramDayResult,
    private val zone: ZoneId,
    private val now: () -> Instant = Instant::now,
) {
    data class Ui(
        /** What would post; null hides the button. */
        val info: InstagramDayInfo? = null,
        val confirming: Boolean = false,
        val posting: Boolean = false,
        /** The last post's outcome, shown under the button. */
        val message: String? = null,
    )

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
        _ui.update { it.copy(info = info, confirming = it.confirming && info != null) }
    }

    /** Open the confirm sheet. Nothing posts until [confirm]. */
    fun ask() {
        _ui.update { if (it.info != null && !it.posting) it.copy(confirming = true) else it }
    }

    fun cancel() {
        _ui.update { it.copy(confirming = false) }
    }

    /** Post, after the person confirmed. */
    suspend fun confirm() {
        val s = subject ?: return
        val start = _ui.value
        if (!start.confirming || start.posting || start.info == null) return
        _ui.update { it.copy(confirming = false, posting = true, message = null) }
        val message = try {
            val result = post(s)
            if (s == subject && result.posted.isNotEmpty()) {
                _ui.update { u -> u.copy(info = u.info?.copy(lastPostedAt = now().toString())) }
            }
            InstagramDay.success(result, now(), zone)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            InstagramDay.failure(ShareCards.reason(e.response()?.errorBody()?.string()))
        } catch (e: InterruptedIOException) {
            InstagramDay.TIMED_OUT
        } catch (e: IOException) {
            InstagramDay.OFFLINE
        } catch (e: Exception) {
            InstagramDay.failure(null)
        } finally {
            _ui.update { it.copy(posting = false) }
        }
        if (s == subject) _ui.update { it.copy(message = message) }
    }
}

/**
 * "Post to Instagram" for [subject], shown only when the server says this
 * viewer may post it. Re-asks whenever the subject changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InstagramDayButton(
    api: MtApi,
    tournamentId: Int,
    subject: InstagramDay.Subject,
    zone: ZoneId,
    modifier: Modifier = Modifier,
) {
    val poster = remember(tournamentId, zone) {
        InstagramDayPoster(
            get = { s ->
                val r = InstagramDay.request(s)
                api.instagramDay(tournamentId, r.clubId, r.date, r.teamId, r.ageGroupId)
            },
            post = { s -> api.postInstagramDay(tournamentId, InstagramDay.request(s)) },
            zone = zone,
        )
    }
    val scope = rememberCoroutineScope()
    val ui by poster.ui.collectAsState()
    LaunchedEffect(poster, subject) { poster.load(subject) }

    val info = ui.info ?: return
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = poster::ask, enabled = !ui.posting) {
                if (ui.posting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Posting…")
                } else {
                    Text("Post to Instagram")
                }
            }
        }
        ui.message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )
        }
    }

    if (ui.confirming) {
        ModalBottomSheet(onDismissRequest = poster::cancel) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Post to Instagram", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(InstagramDay.CONFIRM_LEAD)
                info.stories.forEachIndexed { i, story -> Text("${i + 1}. ${story.label}") }
                InstagramDay.lastPosted(info.lastPostedAt, zone)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = poster::cancel) { Text("Cancel") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { scope.launch { poster.confirm() } }) { Text("Post") }
                }
            }
        }
    }
}
