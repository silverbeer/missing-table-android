package com.missingtable.scorer.ui.share

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import com.missingtable.scorer.data.api.InstagramDayAnchor
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.domain.ShareCards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/**
 * One server-drawn Story card in a sheet (SB-2104): [header] (a mode or a
 * conference picker), the card drawn from [anchor] exactly as it posts,
 * Copy / Save / Share, and Post to Instagram Story through [poster]. The
 * preview redraws whenever the anchor, [template] or [mode] change.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <K> StoryCardSheet(
    api: MtApi,
    title: String,
    subject: String?,
    anchor: InstagramDayAnchor?,
    template: String?,
    mode: String?,
    fileName: String,
    poster: StoryPoster<K>,
    confirmText: String,
    onDismiss: () -> Unit,
    header: @Composable ColumnScope.() -> Unit = {},
) {
    val context = LocalContext.current
    val key = Triple(anchor, template, mode)
    var png by remember(key) { mutableStateOf<ByteArray?>(null) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(key, attempt) {
        error = null
        if (png != null || anchor == null || template == null) return@LaunchedEffect
        runCatching {
            withContext(Dispatchers.IO) {
                api.shareCard(anchor.matchId, template, anchor.side, mode).use { it.bytes() }
            }
        }
            .onSuccess { png = it }
            .onFailure { e ->
                val http = e as? HttpException
                val reason = http?.response()?.errorBody()?.let { b -> runCatching { b.string() }.getOrNull() }
                error = ShareCards.failure(http?.code(), ShareCards.reason(reason))
            }
    }
    val bitmap = remember(png) { png?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            header()
            subject?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) }
            Box(Modifier.fillMaxWidth().height(420.dp), contentAlignment = Alignment.Center) {
                when {
                    bitmap != null -> Image(
                        bitmap,
                        contentDescription = "${subject ?: title} card",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(420.dp),
                    )
                    anchor == null -> Text(
                        "Nothing to post for this choice.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error.orEmpty(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                onClick = { card?.let { ShareImage.share(context, it, fileName, title) } },
                enabled = card != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Share") }
            // Posting waits for the card: what posts is what was previewed.
            if (card != null) StoryPostControls(poster, confirmText)
        }
    }
}
