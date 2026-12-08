package com.missingtable.scorer.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramMotdInfo
import com.missingtable.scorer.data.api.InstagramMotdResult
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.InstagramMotd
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
 * "Post to Instagram Story" for the Match of the Day card (SB-2083, web
 * SB-2082). Online only: [post] goes straight to the server, never through
 * the offline SyncEngine, and a failure is shown, not retried.
 *
 * Nothing posts on the first tap: [ask] opens the inline confirm, [confirm]
 * posts. Once per match; after that it says when it posted.
 */
class InstagramMotdPoster(
    private val get: suspend (Int) -> InstagramMotdInfo,
    private val post: suspend (Int) -> InstagramMotdResult,
    private val now: () -> Instant = Instant::now,
) {
    data class Ui(
        /** The server's answer; null (or not available) hides everything. */
        val info: InstagramMotdInfo? = null,
        val confirming: Boolean = false,
        val posting: Boolean = false,
        val error: String? = null,
    ) {
        val shown: Boolean get() = info?.available == true
        val posted: Boolean get() = info?.postedAt != null
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private var matchId: Int? = null

    /** Ask the server whether this viewer may post [id]. Any error hides it. */
    suspend fun load(id: Int) {
        if (id != matchId) {
            matchId = id
            _ui.value = Ui()
        }
        val info = fetch(id)
        if (id != matchId) return
        _ui.update { it.copy(info = info) }
    }

    /** First tap: ask before posting. */
    fun ask() {
        _ui.update { if (it.shown && !it.posted && !it.posting) it.copy(confirming = true, error = null) else it }
    }

    fun cancel() {
        _ui.update { if (it.posting) it else it.copy(confirming = false) }
    }

    /** Post, after the person confirmed. */
    suspend fun confirm() {
        val id = matchId ?: return
        val start = _ui.value
        if (!start.confirming || start.posting || start.posted) return
        _ui.update { it.copy(posting = true, error = null) }
        var refresh = false
        val error: String? = try {
            val result = post(id)
            if (id != matchId) return
            val at = result.postedAt?.takeIf { it.isNotBlank() } ?: now().toString()
            _ui.update { it.copy(info = it.info?.copy(postedAt = at)) }
            null
        } catch (e: CancellationException) {
            _ui.update { it.copy(posting = false) }
            throw e
        } catch (e: HttpException) {
            // Already posted (maybe by another admin): fetch when, to show it.
            refresh = e.code() == 409
            InstagramMotd.failure(e.code(), ShareCards.reason(e.response()?.errorBody()?.string()))
        } catch (e: InterruptedIOException) {
            InstagramMotd.TIMED_OUT
        } catch (e: IOException) {
            InstagramMotd.OFFLINE
        } catch (e: Exception) {
            InstagramMotd.failure(null, null)
        }
        if (id != matchId) return
        _ui.update { it.copy(posting = false, confirming = false, error = error) }
        if (refresh) {
            val info = fetch(id) ?: return
            if (id == matchId) _ui.update { it.copy(info = info) }
        }
    }

    private suspend fun fetch(id: Int): InstagramMotdInfo? = try {
        get(id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/**
 * Sits under Share while the Match of the Day card is chosen. Shown only to
 * a viewer the server lets post it. The card above is the preview: the
 * server draws the same template, with no photo (the app adds none).
 */
@Composable
internal fun InstagramMotdPost(
    api: MtApi,
    matchId: Int,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val poster = remember(api) {
        InstagramMotdPoster(get = api::instagramMotdStory, post = api::postInstagramMotdStory)
    }
    val scope = rememberCoroutineScope()
    val ui by poster.ui.collectAsState()
    LaunchedEffect(poster, matchId) { poster.load(matchId) }
    if (!ui.shown) return

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val postedLine = InstagramMotd.postedLine(ui.info?.postedAt, zone)
        when {
            postedLine != null -> Text(
                postedLine,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
            ui.confirming -> {
                Text(
                    InstagramMotd.CONFIRM,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = poster::cancel,
                        enabled = !ui.posting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("Cancel") }
                    Button(
                        onClick = { scope.launch { poster.confirm() } },
                        enabled = !ui.posting,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        if (ui.posting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Posting…")
                        } else {
                            Text("Post")
                        }
                    }
                }
            }
            else -> OutlinedButton(
                onClick = poster::ask,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Post to Instagram Story") }
        }
        ui.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
