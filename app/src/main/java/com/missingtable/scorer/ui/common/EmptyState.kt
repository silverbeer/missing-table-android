package com.missingtable.scorer.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Why there is nothing to show, in words. "No matches yet" and "couldn't load"
 * are different answers, and neither is a zero: never pass a count that was not
 * measured. [detail] says why, and a failed load passes [onRetry].
 */
@Composable
fun EmptyState(
    message: String,
    modifier: Modifier = Modifier.fillMaxSize(),
    detail: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (detail != null) {
            Text(
                detail,
                Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) TextButton(onClick = onRetry) { Text("Try again") }
    }
}

@LightDarkPreviews
@Composable
private fun EmptyStatePreview() = PreviewPage { EmptyState("This bracket has no matches yet.", Modifier) }

@LightDarkPreviews
@Composable
private fun EmptyStateRetryPreview() = PreviewPage {
    EmptyState("Could not load this bracket.", Modifier, onRetry = {})
}
