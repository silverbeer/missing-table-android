package com.missingtable.scorer.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// Tall enough for a thumb at the touchline. A minimum, so large text still fits.
private val ActionHeight = 52.dp
private val MinTouch = 48.dp

/**
 * The main action on a screen or sheet. [colors] only where the colour means
 * something, [maxLines] only where a long name must not be cut short.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    maxLines: Int = 1,
) {
    Button(onClick, modifier.heightIn(min = ActionHeight), enabled = enabled, colors = colors) { Label(text, maxLines) }
}

/** Anything beside or below the main action. */
@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = ActionHeight), enabled = enabled) { Label(text) }
}

/**
 * The choice in a dialog that throws work away. Red text rather than a red
 * fill, so it never looks like the button to press.
 */
@Composable
fun DestructiveButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(
        onClick,
        modifier.heightIn(min = MinTouch),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Label(text) }
}

@Composable
private fun Label(text: String, maxLines: Int = 1) =
    Text(text, maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)

@LightDarkPreviews
@Composable
private fun PrimaryButtonPreview() = PreviewPage {
    PrimaryButton("SAVE", {}, Modifier.fillMaxWidth())
    PrimaryButton("SAVE", {}, Modifier.fillMaxWidth(), enabled = false)
}

@LightDarkPreviews
@Composable
private fun SecondaryButtonPreview() = PreviewPage {
    SecondaryButton("Undo last kick", {}, Modifier.fillMaxWidth())
    SecondaryButton("Undo last kick", {}, Modifier.fillMaxWidth(), enabled = false)
}

@LightDarkPreviews
@Composable
private fun DestructiveButtonPreview() = PreviewPage { DestructiveButton("Discard", {}) }
