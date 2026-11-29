package com.missingtable.scorer.ui.tournaments

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.missingtable.scorer.data.api.FilterConference
import com.missingtable.scorer.data.api.FilterGroup
import com.missingtable.scorer.data.api.TournamentFilters
import com.missingtable.scorer.domain.FestFilters
import com.missingtable.scorer.domain.FestFilters.Selection

/**
 * The Fest filter bar (SB-1885): the league toggle always shows; Group,
 * Stage and Conference fold behind a "Filters" button, with the active
 * choices as clearable chips — the web's phone layout (SB-1865, SB-1880).
 */
@Composable
fun FestFilterBar(
    filters: TournamentFilters,
    selection: Selection,
    /** The age's matches on the day, for "All"; null renders no number. */
    allCount: Int?,
    open: Boolean,
    onToggle: () -> Unit,
    onChange: (Selection) -> Unit,
) {
    val groups = filters.groups
    val conferences = filters.conferences
    val offeredGroups = FestFilters.offeredGroups(groups, conferences, selection)
    val leagues = filters.leagues.orEmpty()
    val stages = filters.stages.orEmpty()
    val leagueConfs = FestFilters.conferencesFor(conferences, selection.league)
    val hasPanel = !offeredGroups.isNullOrEmpty() || stages.isNotEmpty() || !leagueConfs.isNullOrEmpty() ||
        selection.group != null || selection.stage != null || selection.conferenceId != null

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // An empty `leagues` means nobody here is placed in a conference: no toggle.
            if (leagues.isNotEmpty()) {
                FilterChip(
                    selected = selection.league == null,
                    onClick = { onChange(FestFilters.withLeague(selection, null, groups, conferences)) },
                    label = { Text(allCount?.let { "All ($it)" } ?: "All") },
                )
                leagues.forEach { l ->
                    FilterChip(
                        selected = selection.league == l.league,
                        onClick = { onChange(FestFilters.withLeague(selection, l.league, groups, conferences)) },
                        label = { Text(FestFilters.leagueLabel(l)) },
                    )
                }
            }
            if (hasPanel) {
                val active = listOfNotNull(selection.group, selection.stage, selection.conferenceId).size
                TextButton(onClick = onToggle) {
                    Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(if (active > 0) " Filters ($active)" else " Filters")
                }
            }
        }

        if (!open) {
            ActiveChips(filters, selection, onChange)
        } else {
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!offeredGroups.isNullOrEmpty()) {
                    GroupSelect(offeredGroups, selection) { g -> onChange(FestFilters.withGroup(selection, g)) }
                }
                if (stages.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = selection.stage == null,
                            onClick = { onChange(FestFilters.withStage(selection, null, groups, conferences)) },
                            label = { Text("All stages") },
                        )
                        stages.forEach { st ->
                            FilterChip(
                                selected = selection.stage == st.key,
                                onClick = { onChange(FestFilters.withStage(selection, st.key, groups, conferences)) },
                                label = { Text(FestFilters.stageLabel(st)) },
                            )
                        }
                    }
                }
                FestFilters.unstagedNote(filters.unstagedCount)?.let { Note(it) }
                if (!leagueConfs.isNullOrEmpty()) {
                    ConferenceSelect(leagueConfs, conferences, selection.conferenceId) { id ->
                        onChange(FestFilters.withConference(selection, id, groups, conferences))
                    }
                    Note("Search matches for teams in your conference.")
                }
                FestFilters.unplacedNote(filters.unplaced, selection)?.let { Note(it) }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ActiveChips(filters: TournamentFilters, selection: Selection, onChange: (Selection) -> Unit) {
    val chips = buildList {
        selection.conferenceId?.let { id ->
            val c = filters.conferences?.firstOrNull { it.id == id }
            val label = c?.let { FestFilters.conferenceName(it, filters.conferences) } ?: "Conference"
            add(label to { onChange(selection.copy(conferenceId = null)) })
        }
        selection.stage?.let { key ->
            val label = filters.stages?.firstOrNull { it.key == key }?.label
                ?: com.missingtable.scorer.domain.FestSchedule.humanize(key)
            add(label to { onChange(FestFilters.withStage(selection, null, filters.groups, filters.conferences)) })
        }
        selection.group?.let { key ->
            add(key to { onChange(FestFilters.withGroup(selection, null)) })
        }
    }
    if (chips.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chips.forEach { (label, clear) ->
            InputChip(
                selected = true,
                onClick = clear,
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear $label", modifier = Modifier.size(16.dp)) },
            )
        }
    }
}

@Composable
private fun GroupSelect(groups: List<FilterGroup>, selection: Selection, onSelect: (FilterGroup?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val selected = FestFilters.findGroup(groups, selection.group, selection.groupStage ?: selection.stage)
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(selected?.let { FestFilters.groupLabel(it, selection.stage) } ?: "All groups", maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All groups") }, onClick = { open = false; onSelect(null) })
            groups.forEach { g ->
                val label = FestFilters.groupLabel(g, selection.stage)
                DropdownMenuItem(
                    text = { Text(g.matches?.let { "$label ($it)" } ?: label) },
                    onClick = { open = false; onSelect(g) },
                )
            }
        }
    }
}

@Composable
private fun ConferenceSelect(
    shown: List<FilterConference>,
    all: List<FilterConference>?,
    selectedId: Int?,
    onSelect: (Int?) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selected = all?.firstOrNull { it.id == selectedId }
    Box {
        OutlinedButton(onClick = { open = true }) {
            Text(selected?.let { FestFilters.conferenceName(it, all) } ?: "All conferences", maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All conferences") }, onClick = { open = false; onSelect(null) })
            var lastLeague: String? = null
            shown.forEach { c ->
                if (c.league != lastLeague) {
                    lastLeague = c.league
                    Text(
                        c.league ?: "Other",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                DropdownMenuItem(
                    text = { Text(c.teamCount?.let { n -> "${c.name} ($n)" } ?: c.name) },
                    onClick = { open = false; onSelect(c.id) },
                )
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
