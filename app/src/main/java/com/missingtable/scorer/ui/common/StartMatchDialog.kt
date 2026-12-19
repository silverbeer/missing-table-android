package com.missingtable.scorer.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.domain.HalfDuration
import com.missingtable.scorer.ui.live.InstagramStoriesSwitch
import com.missingtable.scorer.ui.live.MatchChecker
import com.missingtable.scorer.ui.live.MatchChecksCard
import kotlinx.coroutines.launch

/**
 * Half-length picker shown when a match starts (SB-645), shared by every
 * screen that can start one (SB-676).
 *
 * It lived only on LiveScreen at first, while the Lineup screen kept its own
 * START MATCH that sent no duration at all — so the path a scorer actually
 * takes (set the lineup, then start) always got the server's 45 default. One
 * dialog, used everywhere, is what stops that recurring.
 *
 * @param ageGroupName drives the pre-selected default; null falls back to 45.
 * @param onConfirm receives the chosen minutes per half.
 * @param stories the match's "Post Instagram Stories" switch (SB-2095),
 *   shown only to a scorer the server lets post. It sits here because
 *   kickoff is the last moment it can be turned on and still post the
 *   kickoff Story, and the usual path to kickoff (Lineup, then START
 *   MATCH) never passes the Live screen's switch.
 * @param checker warns about the lineups (SB-2210). It never holds the match
 *   up: Start match works while it runs, when it warns and when it fails.
 */
@Composable
fun StartMatchDialog(
    ageGroupName: String?,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    // Reused to CORRECT the length mid-match (SB-678), where the wording and
    // the starting value differ but the picker is identical.
    title: String = "Start match",
    confirmLabel: String = "Start match",
    initial: Int? = null,
    stories: InstagramStoriesSwitch? = null,
    checker: MatchChecker? = null,
) {
    val scope = rememberCoroutineScope()
    val checks = checker?.state?.collectAsState()?.value ?: MatchChecker.State.Idle
    LaunchedEffect(checker) { checker?.check(MatchChecker.Stage.KICKOFF) }
    val warned = (checks as? MatchChecker.State.Checked)?.warnings?.isNotEmpty() == true
    var storiesError by remember { mutableStateOf<String?>(null) }
    val default = initial ?: HalfDuration.defaultFor(ageGroupName)
    var typed by remember { mutableStateOf(default.toString()) }
    val parsed = typed.toIntOrNull()
    val valid = HalfDuration.isValid(parsed)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MatchChecksCard(
                    checks,
                    onRetry = { scope.launch { checker?.check(MatchChecker.Stage.KICKOFF) } },
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                Text(
                    "Half length" + (ageGroupName?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HalfDuration.PRESETS.forEach { preset ->
                        FilterChip(
                            selected = parsed == preset,
                            onClick = { typed = preset.toString() },
                            label = { Text("$preset · ${HalfDuration.presetLabel(preset)}") },
                        )
                    }
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it.filter(Char::isDigit).take(2) },
                    label = { Text("Minutes per half") },
                    singleLine = true,
                    isError = typed.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
                Text(
                    if (valid) "= ${parsed!! * 2} min total" else "Must be ${HalfDuration.MIN}–${HalfDuration.MAX}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (valid) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (stories != null) {
                    val state by stories.state.collectAsState()
                    val busy by stories.busy.collectAsState()
                    if (InstagramStoriesSwitch.visible(state)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Post Instagram Stories", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    InstagramStoriesSwitch.HELP,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state?.enabled == true,
                                enabled = !busy,
                                onCheckedChange = { on ->
                                    scope.launch { storiesError = stories.set(on)?.message }
                                },
                            )
                        }
                        storiesError?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onConfirm(parsed ?: default) },
            ) { Text(if (warned) "Start anyway" else confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
