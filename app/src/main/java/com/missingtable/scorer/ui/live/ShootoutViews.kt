package com.missingtable.scorer.ui.live

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.LiveMatchState
import com.missingtable.scorer.data.api.RosterPlayer
import com.missingtable.scorer.domain.Shootout

// Scored green / missed red, the web's colours (SB-2127). Each also carries a
// ✓ / ✕ glyph, so the two never rely on colour alone.
private val ScoredColor = Color(0xFF22C55E)
private val MissedColor = Color(0xFFEF4444)

/**
 * The shootout, kick by kick (SB-2128). Everyone watching sees it: a row per
 * side with ✓ / ✕ per kick and empty circles for the kicks still to come.
 */
@Composable
fun ShootoutTally(state: LiveMatchState, modifier: Modifier = Modifier) {
    val rows = Shootout.rows(state.shootoutKicks, state.homeTeamId, state.awayTeamId)
    val bestOf = state.shootoutBestOf ?: Shootout.DEFAULT_BEST_OF
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "PENALTIES · ${Shootout.formatLabel(rows, bestOf)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${rows.homeScore}–${rows.awayScore}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            KickRow(state.homeTeamName, rows.home, bestOf)
            KickRow(state.awayTeamName, rows.away, bestOf)
        }
    }
}

@Composable
private fun KickRow(team: String, kicks: List<Shootout.Kick>, bestOf: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            team,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(110.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            kicks.forEachIndexed { i, k ->
                val what = if (k.scored) "scored" else "missed"
                Box(
                    Modifier
                        .size(24.dp)
                        .background(if (k.scored) ScoredColor else MissedColor, CircleShape)
                        .semantics { contentDescription = "Kick ${i + 1} ${k.playerName?.let { "$it " } ?: ""}$what" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (k.scored) "✓" else "✕",
                        color = if (k.scored) Color(0xFF052E16) else Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            repeat((bestOf - kicks.size).coerceAtLeast(0)) {
                Box(
                    Modifier
                        .size(24.dp)
                        .border(BorderStroke(2.dp, MaterialTheme.colorScheme.outline), CircleShape),
                )
            }
        }
    }
}

/**
 * The scorer's shootout controls (SB-2128): Scored / Missed per side, an
 * optional kicker (at the pitch nobody may know), and Undo last kick.
 */
@Composable
fun ShootoutControls(
    state: LiveMatchState,
    rosters: Map<Int, List<RosterPlayer>>,
    onKick: (teamId: Int, scored: Boolean, playerId: Int?) -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOfNotNull(
            state.homeTeamId?.let { it to state.homeTeamName },
            state.awayTeamId?.let { it to state.awayTeamName },
        ).forEach { (teamId, name) ->
            SideControls(teamId, name, rosters[teamId].orEmpty(), onKick)
        }
        if (state.shootoutKicks.isNotEmpty()) {
            OutlinedButton(
                onClick = onUndo,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) { Text("Undo last kick") }
        }
    }
}

@Composable
private fun SideControls(
    teamId: Int,
    name: String,
    roster: List<RosterPlayer>,
    onKick: (teamId: Int, scored: Boolean, playerId: Int?) -> Unit,
) {
    var kicker by remember(teamId) { mutableStateOf<RosterPlayer?>(null) }
    var picking by remember(teamId) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (roster.isNotEmpty()) {
                    Box {
                        TextButton(onClick = { picking = true }) {
                            Text(kicker?.let { "#${it.jerseyNumber ?: "?"} ${it.nameOnly ?: ""}".trim() } ?: "Kicker (optional)")
                        }
                        DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                            DropdownMenuItem(text = { Text("Not recorded") }, onClick = {
                                kicker = null
                                picking = false
                            })
                            roster.sortedBy { it.jerseyNumber ?: Int.MAX_VALUE }.forEach { p ->
                                DropdownMenuItem(text = { Text("#${p.jerseyNumber ?: "?"} ${p.label}") }, onClick = {
                                    kicker = p
                                    picking = false
                                })
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onKick(teamId, true, kicker?.id)
                        kicker = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ScoredColor, contentColor = Color(0xFF052E16)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("✓ Scored", fontWeight = FontWeight.Bold) }
                Button(
                    onClick = {
                        onKick(teamId, false, kicker?.id)
                        kicker = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MissedColor, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("✕ Missed", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

/**
 * END MATCH on a level match that may go to penalties (SB-2128): set best of
 * N, then Go to Pens or end it as a draw.
 */
@Composable
fun GoToPensDialog(
    homeScore: Int,
    awayScore: Int,
    onGoToPens: (bestOf: Int) -> Unit,
    onEndAsDraw: () -> Unit,
    onDismiss: () -> Unit,
) {
    var bestOf by remember { mutableIntStateOf(Shootout.DEFAULT_BEST_OF) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Level at full time") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Final score: $homeScore – $awayScore. Going to penalties? Or end it now as a draw.")
                Text("Kicks each before sudden death", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { bestOf-- },
                        enabled = bestOf > Shootout.MIN_BEST_OF,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(48.dp),
                    ) { Text("−") }
                    Text(
                        "Best of $bestOf",
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { bestOf++ },
                        enabled = bestOf < Shootout.MAX_BEST_OF,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(48.dp),
                    ) { Text("+") }
                }
            }
        },
        confirmButton = { Button(onClick = { onGoToPens(bestOf) }) { Text("Go to Pens") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(onClick = onEndAsDraw) { Text("End as a draw") }
            }
        },
    )
}
