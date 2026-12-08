package com.missingtable.scorer.ui.share

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.InstagramBracketRequest
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.Bracket
import com.missingtable.scorer.domain.ShareCards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * Share a knockout bracket (SB-2089, web SB-2088): the bracket's Story card,
 * drawn on the server from any of its matches ([cardMatchId]), with Copy,
 * Save and Share for everyone and Post to Instagram Story for an admin. The
 * preview is the server's own drawing, so it is the card that posts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BracketShareSheet(
    api: MtApi,
    tournamentId: Int,
    bracket: InstagramBracketRequest,
    subject: String,
    cardMatchId: Int,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var png by remember(cardMatchId) { mutableStateOf<ByteArray?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(cardMatchId, attempt) {
        error = null
        if (png != null) return@LaunchedEffect
        runCatching {
            withContext(Dispatchers.IO) { api.shareCard(cardMatchId, Bracket.CARD_TEMPLATE).use { it.bytes() } }
        }
            .onSuccess { png = it }
            .onFailure { e ->
                val http = e as? HttpException
                val reason = http?.response()?.errorBody()?.let { b -> runCatching { b.string() }.getOrNull() }
                error = ShareCards.failure(http?.code(), ShareCards.reason(reason))
            }
    }
    val bitmap = remember(png) { png?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
    val fileName = remember(subject) { Bracket.fileName(subject) }

    val poster = remember(api, tournamentId) { bracketPoster(api, tournamentId) }
    LaunchedEffect(poster, bracket) { poster.load(bracket) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Share bracket", style = MaterialTheme.typography.titleMedium)
            Text(subject, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
                when {
                    bitmap != null -> Image(
                        bitmap,
                        contentDescription = "$subject bracket card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                    )
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error.orEmpty(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { attempt++ }) { Text("Try again") }
                    }
                    // Drawn on demand: a first card can take a few seconds.
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(
                            "Drawing the bracket…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
            val card = png
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        card ?: return@OutlinedButton
                        ShareImage.copy(context, card, fileName)
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    },
                    enabled = card != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Copy") }
                OutlinedButton(
                    onClick = {
                        card ?: return@OutlinedButton
                        val ok = ShareImage.save(context, card, fileName)
                        Toast.makeText(context, if (ok) "Saved to Photos" else "Couldn't save", Toast.LENGTH_SHORT).show()
                    },
                    enabled = card != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) { Text("Save") }
            }
            Button(
                onClick = { card?.let { ShareImage.share(context, it, fileName, "Share bracket") } },
                enabled = card != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Share") }
            StoryPostControls(poster, "Post this bracket to the MissingTable Instagram Story?")
        }
    }
}
