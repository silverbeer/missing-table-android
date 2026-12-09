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
import com.missingtable.scorer.data.api.InstagramBracketRequest
import com.missingtable.scorer.data.api.InstagramMatchStoryRequest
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
 * One card, posted by hand to the @getmissingtable Story: the Match of the
 * Day (SB-2083, once per match) or a bracket (SB-2089, again as results come
 * in). Online only: [post] goes straight to the server, never through the
 * offline SyncEngine, and a failure is shown, not retried.
 *
 * Nothing posts on the first tap: [ask] opens the inline confirm, [confirm]
 * posts. [once]: after posting it only says when; otherwise it offers to
 * post again.
 */
class StoryPoster<K>(
    private val get: suspend (K) -> Info,
    /** Posts; returns the server's `posted_at`, when it sent one. */
    private val post: suspend (K) -> String?,
    val once: Boolean,
    private val now: () -> Instant = Instant::now,
) {
    /** The server's answer. [postedAt] null: never posted; anything else, even blank, has. */
    data class Info(val available: Boolean, val postedAt: String? = null)

    data class Ui(
        /** Null (or not available) hides everything. */
        val info: Info? = null,
        val confirming: Boolean = false,
        val posting: Boolean = false,
        val error: String? = null,
    ) {
        val shown: Boolean get() = info?.available == true
        val posted: Boolean get() = info?.postedAt != null
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    private var key: Any? = NONE

    /** Ask the server whether this viewer may post [k]. Any error hides it. */
    suspend fun load(k: K) {
        if (k != key) {
            key = k
            _ui.value = Ui()
        }
        val info = fetch(k)
        if (k != key) return
        _ui.update { it.copy(info = info) }
    }

    /** First tap: ask before posting. */
    fun ask() {
        _ui.update {
            val open = it.shown && !it.posting && !(once && it.posted)
            if (open) it.copy(confirming = true, error = null) else it
        }
    }

    fun cancel() {
        _ui.update { if (it.posting) it else it.copy(confirming = false) }
    }

    /** Post, after the person confirmed. */
    suspend fun confirm() {
        @Suppress("UNCHECKED_CAST")
        val k = key.takeIf { it !== NONE } as K? ?: return
        val start = _ui.value
        if (!start.confirming || start.posting || (once && start.posted)) return
        _ui.update { it.copy(posting = true, error = null) }
        var refresh = false
        val error: String? = try {
            val postedAt = post(k)
            if (k != key) return
            val at = postedAt?.takeIf { it.isNotBlank() } ?: now().toString()
            _ui.update { it.copy(info = it.info?.copy(postedAt = at)) }
            null
        } catch (e: CancellationException) {
            _ui.update { it.copy(posting = false) }
            throw e
        } catch (e: HttpException) {
            // Posted already (maybe by another admin): fetch when, to show it.
            refresh = e.code() == 409
            InstagramMotd.failure(e.code(), ShareCards.reason(e.response()?.errorBody()?.string()))
        } catch (e: InterruptedIOException) {
            InstagramMotd.TIMED_OUT
        } catch (e: IOException) {
            InstagramMotd.OFFLINE
        } catch (e: Exception) {
            InstagramMotd.failure(null, null)
        }
        if (k != key) return
        _ui.update { it.copy(posting = false, confirming = false, error = error) }
        if (refresh) {
            val info = fetch(k) ?: return
            if (k == key) _ui.update { it.copy(info = info) }
        }
    }

    private suspend fun fetch(k: K): Info? = try {
        get(k)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        val NONE = Any()
    }
}

/** The Match of the Day's poster (SB-2083): once per match. */
internal fun motdPoster(api: MtApi) = StoryPoster<Int>(
    get = { id -> api.instagramMotdStory(id).let { StoryPoster.Info(it.available, it.postedAt) } },
    post = { id -> api.postInstagramMotdStory(id).postedAt },
    once = true,
)

/** A Fest match's Story card in one mode (SB-2100): posted again as the score moves. */
internal data class MatchStoryKey(val matchId: Int, val mode: String)

internal fun matchStoryPoster(api: MtApi) = StoryPoster<MatchStoryKey>(
    get = { k -> api.instagramMatchStory(k.matchId, k.mode).let { StoryPoster.Info(it.available, it.postedAt) } },
    post = { k -> api.postInstagramMatchStory(k.matchId, InstagramMatchStoryRequest(k.mode)).postedAt },
    once = false,
)

/** A bracket's poster (SB-2089): posted again as results come in. */
internal fun bracketPoster(api: MtApi, tournamentId: Int) = StoryPoster<InstagramBracketRequest>(
    get = { b ->
        api.instagramBracket(tournamentId, b.ageGroupId, b.group).let { StoryPoster.Info(it.available, it.lastPostedAt) }
    },
    post = { b -> api.postInstagramBracket(tournamentId, b).postedAt },
    once = false,
)

/**
 * Sits under Share while the Match of the Day card is chosen. Shown only to
 * a viewer the server lets post it. The card above is the preview: the
 * server draws the same template, with no photo (the app adds none).
 */
@Composable
internal fun InstagramMotdPost(api: MtApi, matchId: Int, modifier: Modifier = Modifier) {
    val poster = remember(api) { motdPoster(api) }
    LaunchedEffect(poster, matchId) { poster.load(matchId) }
    StoryPostControls(poster, InstagramMotd.CONFIRM, modifier)
}

/**
 * Sits under Share while the Fest Story card is chosen (SB-2100): any Fest
 * match, in the sheet's mode. Shown only to a viewer the server lets post
 * it; the card above is the preview.
 */
@Composable
internal fun InstagramMatchStoryPost(api: MtApi, matchId: Int, mode: String, modifier: Modifier = Modifier) {
    val poster = remember(api) { matchStoryPoster(api) }
    LaunchedEffect(poster, matchId, mode) { poster.load(MatchStoryKey(matchId, mode)) }
    val confirm = if (mode == ShareCards.RESULT) {
        "Post this result card to the MissingTable Instagram Story?"
    } else {
        "Post this preview card to the MissingTable Instagram Story?"
    }
    StoryPostControls(poster, confirm, modifier)
}

/** "Post to Instagram Story", its confirm, what happened, and when it last posted. */
@Composable
internal fun <K> StoryPostControls(
    poster: StoryPoster<K>,
    confirmText: String,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val scope = rememberCoroutineScope()
    val ui by poster.ui.collectAsState()
    if (!ui.shown) return

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InstagramMotd.postedLine(ui.info?.postedAt, zone)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        when {
            poster.once && ui.posted -> Unit
            ui.confirming -> {
                Text(
                    confirmText,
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
            ) { Text(if (ui.posted) "Post to Instagram Story again" else "Post to Instagram Story") }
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
