package com.missingtable.scorer.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.MatchWarning

/**
 * What [MatchChecker] found, by team, in the backend's own words (SB-2210).
 * A new check needs no app update, so nothing here looks at which one it is.
 * Nothing to say draws nothing.
 */
@Composable
fun MatchChecksCard(state: MatchChecker.State, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    when (state) {
        MatchChecker.State.Idle -> {}
        MatchChecker.State.Checking -> Text(
            "Checking the match…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
        is MatchChecker.State.Failed -> Panel(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(state.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text("Retry", color = WarningText) }
            }
        }
        is MatchChecker.State.Checked -> if (state.warnings.isNotEmpty()) {
            Panel(modifier) {
                state.warnings.groupBy { it.teamId to it.teamName }.forEach { (team, warnings) ->
                    Text(team.second, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    warnings.forEach { w ->
                        Text("• ${w.message}", style = MaterialTheme.typography.bodyMedium)
                        if (w.players.isNotEmpty()) {
                            Text(
                                w.playerList(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** "#32 Declan M, #14"; just the number for a player known only by it. */
internal fun MatchWarning.playerList(): String = players.joinToString(", ") { p ->
    val number = p.jerseyNumber?.let { "#$it" }
    val name = p.name?.takeIf { it.isNotBlank() && it != number && it != p.jerseyNumber?.toString() }
    listOfNotNull(number, name).joinToString(" ").ifEmpty { "Unnamed" }
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        color = WarningBackground,
        contentColor = WarningText,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

private val WarningBackground = Color(0xFFFFF3CD)
private val WarningText = Color(0xFF5C4300)
