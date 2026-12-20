package com.missingtable.scorer.ui.live

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramFinalDraft
import com.missingtable.scorer.data.api.InstagramFinalRequest
import com.missingtable.scorer.data.api.InstagramFinalResult
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.InstagramFinal
import com.missingtable.scorer.domain.ShareCards
import com.missingtable.scorer.ui.common.PrimaryButton
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import retrofit2.HttpException

/**
 * The final-score Instagram post from the live screen (SB-2119; web SB-2038).
 * Online only: [post] goes straight to the server, never through the offline
 * SyncEngine, and a failure is shown, not retried.
 *
 * Nothing posts on its own. [open] loads the preview, the scorer edits the
 * hashtags, and only [post] publishes. Closing leaves it for later.
 */
class InstagramFinalPoster(
    private val get: suspend () -> InstagramFinalDraft,
    private val publish: suspend (List<String>) -> InstagramFinalResult,
) {
    data class Ui(
        val open: Boolean = false,
        val loading: Boolean = false,
        val draft: InstagramFinalDraft? = null,
        val hashtagText: String = "",
        val posting: Boolean = false,
        val posted: Boolean = false,
        val error: String? = null,
    ) {
        val hashtags: InstagramFinal.Hashtags
            get() = InstagramFinal.parseHashtags(hashtagText, draft?.maxHashtags ?: 30)

        /** What will post: the caption with the hashtags as they parse now. */
        val caption: String
            get() = InstagramFinal.caption(draft, hashtags.let { if (it.error != null) emptyList() else it.tags })

        /** Post needs the card drawn: what is posted is what was seen. */
        fun canPost(cardReady: Boolean): Boolean =
            draft != null && cardReady && !posting && !posted && hashtags.error == null
    }

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui

    /** Open the sheet and load what would post. */
    suspend fun open() {
        if (_ui.value.posting) return
        _ui.value = Ui(open = true, loading = true)
        val result = try {
            Result.success(get())
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            Result.failure<InstagramFinalDraft>(
                IllegalStateException(InstagramFinal.failure(e.code(), ShareCards.reason(e.response()?.errorBody()?.string())))
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(InstagramFinal.LOAD_FAILED))
        }
        if (!_ui.value.open) return
        _ui.update { u ->
            result.fold(
                onSuccess = { d ->
                    u.copy(loading = false, draft = d, posted = d.posted, hashtagText = InstagramFinal.hashtagText(d.hashtags))
                },
                onFailure = { u.copy(loading = false, error = it.message) },
            )
        }
    }

    fun edit(text: String) {
        _ui.update { if (it.posting || it.posted) it else it.copy(hashtagText = text) }
    }

    /** Close or swipe away. Not while posting: the result must be seen. */
    fun close() {
        _ui.update { if (it.posting) it else it.copy(open = false) }
    }

    /** Publish, with the hashtags as edited. True when it posted. */
    suspend fun post(cardReady: Boolean): Boolean {
        val start = _ui.value
        if (!start.canPost(cardReady)) return false
        val tags = start.hashtags.tags
        _ui.update { it.copy(posting = true, error = null) }
        val error: String? = try {
            publish(tags)
            null
        } catch (e: CancellationException) {
            _ui.update { it.copy(posting = false) }
            throw e
        } catch (e: HttpException) {
            InstagramFinal.failure(e.code(), ShareCards.reason(e.response()?.errorBody()?.string()))
        } catch (e: InterruptedIOException) {
            InstagramFinal.TIMED_OUT
        } catch (e: IOException) {
            InstagramFinal.OFFLINE
        } catch (e: Exception) {
            InstagramFinal.failure(null, null)
        }
        _ui.update { it.copy(posting = false, posted = error == null, error = error) }
        return error == null
    }

    /** The card as it will post: drawn, every template refused, or not now. */
    sealed interface Card {
        data class Drawn(val png: ByteArray, val template: String) : Card
        data object None : Card
        data object Failed : Card
    }

    companion object {
        /**
         * Draw the card the server will post: the same renderer, templates in
         * its order. A 422 is a template this match doesn't get (a non-Fest
         * match's fest-post), so the next one is tried.
         */
        suspend fun drawCard(templates: List<String>, draw: suspend (String) -> ByteArray): Card {
            var refused = false
            for (t in templates) {
                try {
                    return Card.Drawn(draw(t), t)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: HttpException) {
                    if (e.code() == 422) {
                        refused = true
                        continue
                    }
                    return Card.Failed
                } catch (e: Exception) {
                    return Card.Failed
                }
            }
            return if (refused) Card.None else Card.Failed
        }
    }
}

internal fun instagramFinalPoster(api: MtApi, matchId: Int) = InstagramFinalPoster(
    get = { api.instagramFinal(matchId) },
    publish = { tags -> api.postInstagramFinal(matchId, InstagramFinalRequest(tags)) },
)

/**
 * The preview sheet: the card exactly as it will post, the hashtags to edit,
 * the caption, and Post. [onPosted] runs once it went out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InstagramFinalSheet(
    api: MtApi,
    matchId: Int,
    poster: InstagramFinalPoster,
    onPosted: () -> Unit,
) {
    val ui by poster.ui.collectAsState()
    if (!ui.open) return
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Posting can't be swiped away: the outcome must be seen.
        confirmValueChange = { !poster.ui.value.posting },
    )

    // The card, drawn once per open draft; Try again redraws it.
    var attempt by remember { mutableIntStateOf(0) }
    var card by remember(ui.draft) { mutableStateOf<InstagramFinalPoster.Card?>(null) }
    val draft = ui.draft
    LaunchedEffect(draft, attempt) {
        if (draft == null || ui.posted) return@LaunchedEffect
        card = null
        card = InstagramFinalPoster.drawCard(draft.templates) { t ->
            api.shareCard(matchId, t, null, ShareCards.RESULT).use { it.bytes() }
        }
    }
    val drawn = card as? InstagramFinalPoster.Card.Drawn
    val bitmap = remember(drawn) { drawn?.png?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }

    ModalBottomSheet(onDismissRequest = poster::close, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Post to Instagram", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            when {
                ui.loading -> Text("Loading preview…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ui.posted -> {
                    Text(
                        InstagramFinal.POSTED,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        PrimaryButton("Done", onClick = poster::close)
                    }
                }
                draft != null -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            bitmap != null -> Image(
                                bitmap,
                                contentDescription = "The card that will post",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            card == null -> CircularProgressIndicator()
                            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("The card could not be drawn.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { attempt++ }) { Text("Try again") }
                            }
                        }
                    }

                    val parsed = ui.hashtags
                    OutlinedTextField(
                        value = ui.hashtagText,
                        onValueChange = poster::edit,
                        label = { Text("Hashtags") },
                        enabled = !ui.posting,
                        isError = parsed.error != null,
                        supportingText = {
                            Text(
                                parsed.error
                                    ?: "${parsed.tags.size} of ${draft.maxHashtags}. Separate with spaces or commas; the # is optional."
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                        ),
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text("Caption", style = MaterialTheme.typography.labelLarge)
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(ui.caption, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(10.dp))
                    }

                    ui.error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = poster::close, enabled = !ui.posting) { Text("Close") }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { scope.launch { if (poster.post(cardReady = bitmap != null)) onPosted() } },
                            enabled = ui.canPost(cardReady = bitmap != null),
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
                else -> ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
