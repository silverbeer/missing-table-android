package com.missingtable.scorer.ui.share

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.AppContainer
import com.missingtable.scorer.data.api.MatchSummary
import com.missingtable.scorer.domain.ShareCards
import com.missingtable.scorer.ui.common.PrimaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * Share to Instagram (SB-2009): pick one of the web's cards, see it, share
 * it. The card is drawn on the server (SB-2008) exactly as the web draws it;
 * this sheet only fetches the PNG and hands it to the share sheet.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShareCardSheet(container: AppContainer, match: MatchSummary, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val fest = ShareCards.isFest(match)

    // The Match of the Day card is offered only for the pick, as on the web.
    var motdPick by remember(match.id) { mutableStateOf(false) }
    LaunchedEffect(match.id) {
        val tid = match.tournamentId ?: return@LaunchedEffect
        if (!fest) return@LaunchedEffect
        runCatching { container.api.tournamentMotd(tid, match.matchDate.take(10)) }
            .onSuccess { motdPick = ShareCards.isMotdPick(it.picks, match.id) }
    }
    val offered = remember(match, motdPick) { ShareCards.offered(match, motdPick) }
    var chosen by remember(match.id) { mutableStateOf(false) }
    var template by remember(match.id) { mutableStateOf(ShareCards.initial(offered)) }
    // A pick that arrives late leads, unless the user already chose.
    LaunchedEffect(offered) { if (!chosen) template = ShareCards.initial(offered) }
    var side by remember(match.id) { mutableStateOf("home") }
    // The Fest Story card's face, preview or result (SB-2100).
    var mode by remember(match.id) { mutableStateOf(ShareCards.initialMode(match)) }
    val festStory = template == ShareCards.FEST

    val cards = remember(match.id) { mutableStateMapOf<String, ByteArray>() }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val key = template.value + (if (template.teamCard) ":$side" else "") + (if (festStory) ":$mode" else "")

    LaunchedEffect(key, attempt) {
        error = null
        if (cards.containsKey(key)) return@LaunchedEffect
        runCatching {
            withContext(Dispatchers.IO) {
                container.api.shareCard(
                    match.id,
                    template.value,
                    side.takeIf { template.teamCard },
                    mode.takeIf { festStory },
                ).use { it.bytes() }
            }
        }
            .onSuccess { cards[key] = it }
            .onFailure { e ->
                val http = e as? HttpException
                val reason = http?.response()?.errorBody()?.let { body -> runCatching { body.string() }.getOrNull() }
                error = ShareCards.failure(http?.code(), ShareCards.reason(reason))
            }
    }

    val png = cards[key]
    val bitmap = remember(png) { png?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            // Scrolls on a short phone: the MOTD post sits under Share (SB-2083).
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Share to Instagram", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                offered.forEach { t ->
                    FilterChip(
                        selected = t == template,
                        onClick = {
                            chosen = true
                            template = t
                        },
                        label = { Text(t.label) },
                    )
                }
            }
            if (template.teamCard) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("home" to match.homeTeamName, "away" to match.awayTeamName).forEachIndexed { i, (value, name) ->
                        SegmentedButton(
                            selected = side == value,
                            onClick = { side = value },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            label = { Text(name, maxLines = 1) },
                        )
                    }
                }
            }
            if (festStory && ShareCards.canPickMode(match)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(ShareCards.PREVIEW to "Preview", ShareCards.RESULT to "Result").forEachIndexed { i, (value, name) ->
                        SegmentedButton(
                            selected = mode == value,
                            onClick = { mode = value },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                            label = { Text(name) },
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(380.dp), contentAlignment = Alignment.Center) {
                when {
                    bitmap != null -> Image(
                        bitmap,
                        contentDescription = "${template.label} card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(380.dp),
                    )
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            error.orEmpty(),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { attempt++ }) { Text("Try again") }
                    }
                    // Drawn on demand: a first card can take a few seconds.
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(
                            "Drawing the card…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            PrimaryButton(
                "Share",
                onClick = { png?.let { ShareImage.share(context, it, ShareCards.fileName(match.id, template, side)) } },
                enabled = png != null,
                modifier = Modifier.fillMaxWidth(),
            )
            // SB-2083: admins post this card to the MissingTable Story.
            if (template == ShareCards.FEST_MOTD) {
                InstagramMotdPost(container.api, match.id)
            }
            // SB-2100: admins post any Fest match's Story card, in this mode.
            if (festStory) {
                InstagramMatchStoryPost(container.api, match.id, mode)
            }
        }
    }
}
