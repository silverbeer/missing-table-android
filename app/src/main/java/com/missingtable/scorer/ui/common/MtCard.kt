package com.missingtable.scorer.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A plain card. The line round it matters in light mode, where a white card on
 * the near-white page has no edge. Amber and red panels keep Material's Card.
 */
@Composable
fun MtCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

@LightDarkPreviews
@Composable
private fun MtCardPreview() = PreviewPage {
    MtCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Harbour FC v Valley United", style = MaterialTheme.typography.titleMedium)
            Text("U15 · League", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
