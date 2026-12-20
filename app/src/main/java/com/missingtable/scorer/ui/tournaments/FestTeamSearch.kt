package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.MtApi
import com.missingtable.scorer.data.api.TournamentTeam
import com.missingtable.scorer.domain.FestTeams
import com.missingtable.scorer.ui.common.MtCard
import com.missingtable.scorer.ui.common.TeamCrest
import kotlinx.coroutines.delay

/**
 * "Find a club or team" over `/api/tournaments/{id}/teams` (SB-1886).
 * Picking one hands the team back; the screen then shows its whole schedule.
 */
@Composable
fun FestTeamSearch(
    api: MtApi,
    tournamentId: Int,
    onPick: (TournamentTeam) -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<TournamentTeam>?>(null) }
    var failed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    LaunchedEffect(text) {
        val q = FestTeams.query(text)
        if (q == null) {
            results = null
            failed = false
            return@LaunchedEffect
        }
        delay(FestTeams.DEBOUNCE_MS) // typing restarts this effect, cancelling the wait
        runCatching { api.tournamentTeams(tournamentId, q, FestTeams.LIMIT) }
            .onSuccess { results = it; failed = false }
            .onFailure { failed = true }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            placeholder = { Text("Find a club or team") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close search") }
            },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        val list = results
        when {
            failed -> Hint("Couldn't search teams")
            list == null -> if (text.isNotBlank()) Hint("Type at least ${FestTeams.MIN_QUERY} letters")
            list.isEmpty() -> Hint("No teams match \"${text.trim()}\"")
            else -> MtCard(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(list, key = { it.teamId }) { t ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(t) }.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TeamCrest(t.logoUrl, t.name, size = 24.dp)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(t.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = FestTeams.subtitle(t)
                                if (sub.isNotEmpty()) {
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 6.dp),
    )
}
